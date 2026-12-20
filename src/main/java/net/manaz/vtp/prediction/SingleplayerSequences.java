package net.manaz.vtp.prediction;

import net.manaz.vtp.VillagerTradingPredictor;
import net.manaz.vtp.mixin.accessor.*;
import net.manaz.vtp.render.VillagerTracker;
import net.manaz.vtp.rng.*;
import net.manaz.vtp.trade.ObservedOffer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import java.util.*;

/** Server-thread reads, immutable messages, client-thread publication. Never calls getOffers/fork/next on live RNG. */
public final class SingleplayerSequences {
    public record Seed(long lo, long hi) {
        public SimulatedRandomSource copy() { return new SimulatedRandomSource(lo, hi); }
    }
    /** What the server knows about the tracked villager. */
    private record Tracked(VillagerData data, List<ObservedOffer> offers, Map<ResourceKey<TradeSet>, Seed> seeds, boolean tradeLocked) {}
    /** {@code tracked} is null without a loaded villager, {@code browsed} without a picked profession. */
    private record Snapshot(Tracked tracked, Map<ResourceKey<TradeSet>, Seed> browsed, Object registry, Set<TagKey<Structure>> structures) {}
    private static Map<ResourceKey<TradeSet>, Seed> seeds = Map.of();
    private static Set<TagKey<Structure>> structures = Set.of();
    private static UUID selected;
    private static Object registry;
    private static long epoch, receivedAt;
    private static boolean inFlight;
    private static int ticks;
    /** A profession picked in the settings screen, and the one the last answer was about. */
    private static Holder<VillagerProfession> wanted, browsed;
    private static Map<ResourceKey<TradeSet>, Seed> browsedSeeds = Map.of();
    private static long browsedAt;
    private SingleplayerSequences() {}

    public static void clear() {
        epoch++; inFlight = false; selected = null; seeds = Map.of(); registry = null; receivedAt = 0;
        wanted = null; browsed = null; browsedSeeds = Map.of();
    }
    /** Also reads the sequences of this profession, whether or not a villager has it. Null stops that. */
    public static void browse(Holder<VillagerProfession> profession) {
        if (Objects.equals(wanted, profession)) return;
        wanted = profession; ticks = 4; // Ask on the next tick.
    }
    /** True once the server has answered for the profession being browsed. */
    public static boolean browsed() {
        return wanted != null && wanted.equals(browsed) && System.nanoTime() - browsedAt < 2_000_000_000L;
    }
    public static boolean ready(UUID uuid) {
        return uuid != null && uuid.equals(selected) && System.nanoTime() - receivedAt < 2_000_000_000L;
    }
    public static Optional<Seed> get(ResourceKey<TradeSet> key) {
        Seed seed = ready(VillagerTracker.getLastVillagerUuid()) ? seeds.get(key) : null;
        return Optional.ofNullable(seed == null && browsed() ? browsedSeeds.get(key) : seed);
    }
    /** Structures an explorer map can lead to in this world, or empty while the server has not answered yet. */
    public static Optional<Set<TagKey<Structure>>> structures() {
        return ready(VillagerTracker.getLastVillagerUuid()) || browsed() ? Optional.of(structures) : Optional.empty();
    }
    /** Server thread. A data pack reload changes tags in place, so nothing read from them before still counts. */
    public static void onDataReload(Minecraft client) {
        structureSource = new java.lang.ref.WeakReference<>(null);
        client.execute(PredictionEngine::clearCache);
    }
    /** Weak, because a generator's state holds on to the world it belongs to. */
    private static java.lang.ref.WeakReference<Object> structureSource = new java.lang.ref.WeakReference<>(null);
    private static Set<TagKey<Structure>> structuresHere = Set.of();
    /**
     * Server thread. Vanilla searches 100 regions in every direction, which finds anything the world can generate at all,
     * so this only asks whether it can. Searching for real would stall the server and mark the structure as known.
     */
    public static Set<TagKey<Structure>> possibleStructures(ServerLevel level) {
        var state = level.getChunkSource().getGeneratorState();
        if (state == structureSource.get()) return structuresHere;
        Set<TagKey<Structure>> found = new HashSet<>();
        if (level.getServer().getWorldGenSettings().options().generateStructures()) {
            var biomes = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
            level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getTags().forEach(tag -> {
                if (tag.stream().anyMatch(structure -> !state.getPlacementsForStructure(structure).isEmpty()
                        && structure.value().biomes().stream().anyMatch(biomes::contains))) found.add(tag.key());
            });
        }
        structureSource = new java.lang.ref.WeakReference<>(state);
        return structuresHere = Set.copyOf(found);
    }
    /** Server thread. Where each of the profession's sequences stands; those never used yet are at their start. */
    private static Map<ResourceKey<TradeSet>, Seed> read(MinecraftServer server, Holder<VillagerProfession> profession) {
        Map<ResourceKey<TradeSet>, net.minecraft.resources.Identifier> keys = new HashMap<>();
        for (int tier = 1; tier <= 5; tier++) {
            var key = profession.value().getTrades(tier);
            if (key != null) server.registryAccess().lookupOrThrow(Registries.TRADE_SET)
                    .getOptional(key).flatMap(TradeSet::randomSequence).ifPresent(id -> keys.put(key, id));
        }
        Map<net.minecraft.resources.Identifier, Seed> existing = new HashMap<>();
        var sequences = server.getRandomSequences();
        sequences.forAllSequences((id, sequence) -> {
            if (keys.containsValue(id) && sequence.random() instanceof XoroshiroRandomSource rng) {
                var state = (XoroshiroStateAccessor) (Object) ((XoroshiroSourceAccessor) rng).vtp$getGenerator();
                existing.put(id, new Seed(state.vtp$getLo(), state.vtp$getHi()));
            }
        });
        var defaults = (RandomSequencesAccessor) sequences;
        Map<ResourceKey<TradeSet>, Seed> copied = new HashMap<>();
        keys.forEach((key, id) -> {
            Seed seed = existing.get(id);
            if (seed == null) {
                var initial = RandomSequenceSimulator.createForSequence(server.overworld().getSeed(),
                        id.toString(), defaults.vtp$getSalt(), defaults.vtp$includeWorldSeed(),
                        defaults.vtp$includeSequenceId()).getInternalRng();
                seed = new Seed(initial.getSeedLo(), initial.getSeedHi());
            }
            copied.put(key, seed);
        });
        return Map.copyOf(copied);
    }
    public static void tick(Minecraft client) {
        var server = client.getSingleplayerServer();
        UUID uuid = VillagerTracker.getLastVillagerUuid();
        if (server == null || client.level == null || uuid == null && wanted == null || inFlight || ++ticks % 5 != 0) return;
        var dimension = client.level.dimension();
        var profession = wanted;
        long token = epoch;
        inFlight = true;
        server.execute(() -> {
            Snapshot snapshot = null;
            try {
                var level = server.getLevel(dimension);
                if (level != null) {
                    Tracked tracked = null;
                    if (uuid != null && level.getEntity(uuid) instanceof Villager villager) {
                        var actual = ((AbstractVillagerAccessor) villager).vtp$getExistingOffers();
                        tracked = new Tracked(villager.getVillagerData(), actual == null ? null : ObservedOffer.copyOf(actual),
                                read(server, villager.getVillagerData().profession()), villager.getVillagerXp() > 0);
                    }
                    if (tracked != null || profession != null) snapshot = new Snapshot(tracked,
                            profession == null ? null : read(server, profession), server.registryAccess(), possibleStructures(level));
                }
            } catch (Exception e) {
                VillagerTradingPredictor.LOGGER.warn("[VTP] Could not snapshot integrated server", e);
            }
            Snapshot result = snapshot;
            client.execute(() -> {
                if (token != epoch || client.getSingleplayerServer() != server) return;
                if (client.level == null || !client.level.dimension().equals(dimension)) { inFlight = false; return; }
                inFlight = false;
                if (result == null) return;
                var villager = uuid != null && uuid.equals(VillagerTracker.getLastVillagerUuid()) ? result.tracked() : null;
                boolean browsing = profession != null && profession.equals(wanted);
                if (villager == null && !browsing) return;
                if (registry != result.registry()) { PredictionEngine.clearCache(); registry = result.registry(); }
                // Whatever was searched for without an answer from the server found nothing, so search again.
                if (villager != null && !ready(uuid) || browsing && !browsed() || !structures.equals(result.structures())
                        || villager != null && (!uuid.equals(selected) || !seeds.equals(villager.seeds()))
                        || browsing && (!profession.equals(browsed) || !browsedSeeds.equals(result.browsed()))) PredictionEngine.changed();
                structures = result.structures();
                if (browsing) { browsed = profession; browsedSeeds = result.browsed(); browsedAt = System.nanoTime(); }
                if (villager == null) return;
                selected = uuid; seeds = villager.seeds(); receivedAt = System.nanoTime();
                if (villager.offers() == null) VillagerTracker.observePending(uuid, villager.data());
                else VillagerTracker.observe(uuid, villager.data(), villager.offers(), true);
                VillagerTracker.setTradeLocked(uuid, villager.tradeLocked());
            });
        });
    }
}
