package net.manaz.vtp.prediction;

import net.manaz.vtp.render.VillagerTracker;
import net.manaz.vtp.rng.*;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.trade.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** Forecasts consume copied RNG only. UI results use relative reroll counts. */
public final class PredictionEngine {
    public static final int MAX_ROUND = 1_000_000;
    private static int maxRerolls = 500;
    private static long revision;
    private static long preparedRevision = -1;
    private static UUID preparedUuid;
    private static boolean preparing;
    public static long revision() { return revision; }
    public static void changed() { revision++; targetCache.clear(); tierCache.clear(); }
    /** Levelling a villager is slow, so a search further than this would not help anyone. */
    public static final int MAX_VILLAGERS = 200;
    /**
     * Tiers above Novice cannot be rerolled: each round goes to the next villager of that profession to reach the tier.
     * {@code index} 0 is the very next one. {@code offer} is empty when nothing was found within {@code searched} rounds.
     */
    public record TierResult(int tier, int index, Optional<TradeSimulator.SimulatedOffer> offer, boolean always, int searched) {}
    private record TierKey(long seed, VillagerData data, TradeTarget target, List<Integer> next) {}
    private static final Map<TierKey, TierResult> tierCache = new HashMap<>();
    private record TargetKey(long seed, UUID uuid, VillagerData data, TradeTarget target,
            List<TradeSimulator.SimulatedOffer> actual, SingleplayerSequences.Seed snapshot,
            int next, boolean pending, int max) {}
    private static final Map<TargetKey, PredictionResult> targetCache = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<TargetKey, PredictionResult> e) { return size() > 256; }
    };
    private static final Map<ResourceKey<TradeSet>, Integer> offsets = new HashMap<>();
    private static final Map<TradeSet, String> compatibility = new IdentityHashMap<>();
    private record TimelineKey(long worldSeed, ResourceKey<TradeSet> key, TradeSet definition,
                               long lo, long hi, Set<Holder<VillagerTrade>> refused) {}
    private static final Map<TimelineKey, Timeline> timelines = new LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<TimelineKey, Timeline> entry) { return size() > 8; }
    };
    private static final class Timeline {
        final TradeSet set;
        final Set<Holder<VillagerTrade>> refused;
        final NavigableMap<Integer, SingleplayerSequences.Seed> checkpoints = new TreeMap<>();
        final Map<Integer, List<TradeSimulator.SimulatedOffer>> rounds = new LinkedHashMap<>(1024, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Integer, List<TradeSimulator.SimulatedOffer>> e) { return size() > 1024; }
        };
        Timeline(TradeSet set, Set<Holder<VillagerTrade>> refused, SingleplayerSequences.Seed seed) { this.set = set; this.refused = refused; checkpoints.put(0, seed); }
        List<List<TradeSimulator.SimulatedOffer>> read(int start, int count) {
            List<List<TradeSimulator.SimulatedOffer>> result = new ArrayList<>();
            boolean cached = true;
            for (int i = start; i < start + count; i++) if (!rounds.containsKey(i)) { cached = false; break; }
            if (cached) {
                for (int i = start; i < start + count; i++) result.add(rounds.get(i));
                return List.copyOf(result);
            }
            var checkpoint = checkpoints.floorEntry(start);
            var rng = checkpoint.getValue().copy();
            for (int i = checkpoint.getKey(); i < start + count; i++) {
                if (i % 128 == 0) {
                    var state = rng.getInternalRng();
                    checkpoints.put(i, new SingleplayerSequences.Seed(state.getSeedLo(), state.getSeedHi()));
                }
                var offers = TradeSimulator.simulateTradeRound(set, rng, refused);
                if (i >= start) { rounds.put(i, offers); result.add(offers); }
            }
            // Whoever reads on from here need not repeat the rounds since the last checkpoint.
            if ((start + count) % 128 == 0) {
                var state = rng.getInternalRng();
                checkpoints.put(start + count, new SingleplayerSequences.Seed(state.getSeedLo(), state.getSeedHi()));
            }
            return List.copyOf(result);
        }
    }

    public static void setMaxRerolls(int max) { maxRerolls = Math.clamp(max, 1, 10000); changed(); }
    public static int getMaxRerolls() { return maxRerolls; }
    public static ResourceKey<TradeSet> sequenceKey(ResourceKey<TradeSet> key) {
        return TradeDataLoader.getTradeSet(key).flatMap(TradeSet::randomSequence)
                .map(id -> ResourceKey.create(Registries.TRADE_SET, id)).orElse(key);
    }
    public static int getOffset(ResourceKey<TradeSet> key) { return offsets.getOrDefault(sequenceKey(key), 0); }
    public static void setOffset(ResourceKey<TradeSet> key, int value) {
        offsets.put(sequenceKey(key), Math.clamp(value, 0, MAX_ROUND));
        VillagerTracker.invalidateSynchronization(); clearCache();
    }
    public static Map<ResourceKey<TradeSet>, Integer> getAllOffsets() { return Map.copyOf(offsets); }
    public static void loadOffsets(Map<ResourceKey<TradeSet>, Integer> saved) {
        offsets.clear(); saved.forEach((k, v) -> offsets.put(k, Math.clamp(v, 0, MAX_ROUND))); clearCache();
    }
    public static void clearAllOffsets() { offsets.clear(); clearCache(); }
    public static void clearCache() { timelines.clear(); compatibility.clear(); TradeSimulator.clearCache(); bookSellers.clear(); changed(); }

    public static String compatibilityProblem(Holder<VillagerProfession> profession, int level) {
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.enabledFeatures().contains(net.minecraft.world.flag.FeatureFlags.TRADE_REBALANCE))
            return tr("problem.rebalance");
        var key = TradeDataLoader.getTradeSetKey(profession, level);
        if (key == null) return tr("problem.no_trades");
        var set = TradeDataLoader.getTradeSet(key);
        if (set.isEmpty()) return tr("problem.definitions");
        return compatibility.computeIfAbsent(set.get(), TradeSimulator::compatibilityProblem);
    }
    /**
     * Trades this villager can never offer, because of its biome or because the world has no such structure.
     * Empty when that is unknown. Servers do not tell which structures they generate, so there the Overworld has them all.
     */
    private static Optional<Set<Holder<VillagerTrade>>> refused(TradeSet set, Holder<VillagerType> type) {
        boolean biome = TradeSimulator.dependsOnBiome(set), maps = TradeSimulator.sellsMaps(set);
        if (!biome && !maps) return Optional.of(Set.of());
        if (biome && type == null) return Optional.empty();
        var mc = Minecraft.getInstance();
        java.util.function.Predicate<net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure>> exists;
        if (mc.getSingleplayerServer() != null) {
            var known = maps ? SingleplayerSequences.structures() : Optional.of(Set.<net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure>>of());
            if (known.isEmpty()) return Optional.empty();
            exists = known.get()::contains;
        } else exists = ignored -> mc.level != null && mc.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
        return Optional.of(TradeSimulator.refused(set, type == null ? "" : type.unwrapKey().map(k -> k.identifier().toString()).orElse(""), exists));
    }
    /** See above; also empty for a tier without known trades. */
    public static Optional<Set<Holder<VillagerTrade>>> refused(VillagerData data, int level) {
        return set(data.profession(), level).flatMap(set -> refused(set, data.type()));
    }
    private static Optional<TradeSet> set(Holder<VillagerProfession> profession, int level) {
        var key = TradeDataLoader.getTradeSetKey(profession, level);
        return key == null ? Optional.empty() : TradeDataLoader.getTradeSet(key);
    }
    /** Later rounds go to other villagers, so a tier like this is only certain while they come from the same biome. */
    public static boolean dependsOnBiome(Holder<VillagerProfession> profession, int level) {
        return set(profession, level).filter(TradeSimulator::dependsOnBiome).isPresent();
    }
    /** Why no villager like this one will ever get the trade, or empty when it might. */
    public static Optional<String> neverOffered(VillagerData data, ItemTarget target) {
        // Only supported definitions can be described; others may roll their prices.
        if (!compatibilityProblem(data.profession(), target.tier()).isEmpty()) return Optional.empty();
        var set = set(data.profession(), target.tier());
        var refused = refused(data, target.tier());
        if (set.isEmpty() || refused.isEmpty()) return Optional.empty();
        var trades = TradeDataLoader.getTradesFromSet(set.get()).stream()
                .filter(t -> target.matches(TradeSimulator.describe(set.get(), t))).toList();
        if (!refused.get().containsAll(trades)) return Optional.empty();
        if (trades.isEmpty()) return Optional.of(tr("hud.never"));
        String biome = data.type().unwrapKey().map(key -> key.identifier().toString()).orElse("");
        // A villager from the right biome is only held back by a map without a destination.
        return Optional.of(trades.stream().map(t -> TradeSimulator.biomes(set.get(), t)).anyMatch(from -> from.isEmpty() || from.contains(biome))
                ? tr("hud.not_here") : tr("hud.other_biomes"));
    }

    public static List<List<TradeSimulator.SimulatedOffer>> getUpcomingRounds(long seed,
            Holder<VillagerProfession> profession, int level, int start, int count) {
        return upcoming(seed, profession, null, level, start, count);
    }
    public static List<List<TradeSimulator.SimulatedOffer>> getUpcomingRounds(long seed, VillagerData data, int level, int start, int count) {
        return upcoming(seed, data.profession(), data.type(), level, start, count);
    }
    private static List<List<TradeSimulator.SimulatedOffer>> upcoming(long seed, Holder<VillagerProfession> profession,
            Holder<VillagerType> type, int level, int start, int count) {
        if (start < 0 || start > MAX_ROUND || count <= 0 || !compatibilityProblem(profession, level).isEmpty()) return List.of();
        var key = TradeDataLoader.getTradeSetKey(profession, level);
        TradeSet set = TradeDataLoader.getTradeSet(key).orElseThrow();
        var refused = refused(set, type);
        if (refused.isEmpty()) return List.of();
        var initial = RandomSequenceSimulator.createForSequence(seed, set.randomSequence().orElseThrow().toString()).getInternalRng();
        return read(seed, key, set, refused.get(), new SingleplayerSequences.Seed(initial.getSeedLo(), initial.getSeedHi()), start, count);
    }
    private static List<List<TradeSimulator.SimulatedOffer>> read(long seed, ResourceKey<TradeSet> key,
            TradeSet set, Set<Holder<VillagerTrade>> refused, SingleplayerSequences.Seed state, int start, int count) {
        int bounded = Math.min(Math.min(count, 20000), MAX_ROUND - start + 1);
        return timelines.computeIfAbsent(new TimelineKey(seed, key, set, state.lo(), state.hi(), refused),
                ignored -> new Timeline(set, refused, state)).read(start, bounded);
    }
    /** Without a villager, tiers that depend on its biome have no forecast. */
    public static List<List<TradeSimulator.SimulatedOffer>> getForecastRounds(long seed,
            Holder<VillagerProfession> profession, int level, int count) {
        return forecast(seed, profession, null, level, 0, count);
    }
    public static List<List<TradeSimulator.SimulatedOffer>> getForecastRounds(long seed, VillagerData data, int level, int count) {
        return forecast(seed, data.profession(), data.type(), level, 0, count);
    }
    private static List<List<TradeSimulator.SimulatedOffer>> forecast(long seed, Holder<VillagerProfession> profession,
            Holder<VillagerType> type, int level, int from, int count) {
        if (!compatibilityProblem(profession, level).isEmpty()) return List.of();
        var key = TradeDataLoader.getTradeSetKey(profession, level);
        if (Minecraft.getInstance().getSingleplayerServer() != null) {
            var snapshot = SingleplayerSequences.get(key);
            if (snapshot.isEmpty()) return List.of();
            TradeSet set = TradeDataLoader.getTradeSet(key).orElseThrow();
            return refused(set, type).map(refused -> read(seed, key, set, refused, snapshot.get(), from, count)).orElse(List.of());
        }
        return upcoming(seed, profession, type, level, VillagerTracker.getNextRoundForLevel(profession, level) + from, count);
    }
    public static List<TradeSimulator.SimulatedOffer> simulateRound(long seed,
            Holder<VillagerProfession> profession, int level, int round) {
        var rounds = getUpcomingRounds(seed, profession, level, round, 1);
        return rounds.isEmpty() ? List.of() : rounds.getFirst();
    }

    /** Check actual current offers, then search the shared future. Historical consumed rounds cannot be targets. */
    public static PredictionResult predictForVillager(long seed, UUID uuid, VillagerData data, TradeTarget target) {
        var actual = VillagerTracker.getCurrentOffers(uuid).orElse(List.of());
        if (matchesTarget(actual, target)) return new PredictionResult(Optional.of(0), 0, actual, actual);
        if (data.level() > 1 || VillagerTracker.isTradeLocked(uuid) || target instanceof ItemTarget item && item.tier() > 1) return new PredictionResult(Optional.empty(), 0, List.of(), actual);
        boolean pending = VillagerTracker.isAwaitingOffers(uuid);
        var tradeKey = TradeDataLoader.getTradeSetKey(data.profession(), data.level());
        TargetKey cacheKey = new TargetKey(seed, uuid, data, target, actual,
                tradeKey == null ? null : SingleplayerSequences.get(tradeKey).orElse(null),
                VillagerTracker.getNextRoundForLevel(data.profession(), data.level()), pending, maxRerolls);
        PredictionResult cached = targetCache.get(cacheKey);
        if (cached != null) return cached;
        if (!preparing) return new PredictionResult(Optional.empty(), 0, List.of(), actual);
        if (search == null) search = new Search(seed, data);
        int searched = 0;
        for (var offers = search.round(0); offers != null; offers = search.round(searched)) {
            searched++;
            if (matchesTarget(offers, target)) {
                int remaining = SequencePosition.remaining(searched - 1, 0, pending);
                PredictionResult result = new PredictionResult(Optional.of(remaining), searched, offers, actual);
                targetCache.put(cacheKey, result);
                return result;
            }
        }
        PredictionResult result = new PredictionResult(Optional.empty(), searched, List.of(), actual);
        if (searched > 0) targetCache.put(cacheKey, result);
        return result;
    }
    /** The rounds ahead of one villager, simulated once for all targets and only as far as the search for one of them goes. */
    private static final class Search {
        private static final int STEP = 512;
        private final long seed;
        private final VillagerData data;
        private final List<List<TradeSimulator.SimulatedOffer>> rounds = new ArrayList<>();
        private boolean ended;
        Search(long seed, VillagerData data) { this.seed = seed; this.data = data; }
        /** Null past the search limit. */
        List<TradeSimulator.SimulatedOffer> round(int index) {
            if (index == rounds.size() && !ended) {
                int count = Math.min(STEP, maxRerolls - index);
                if (count > 0) rounds.addAll(forecast(seed, data.profession(), data.type(), data.level(), index, count));
                ended = rounds.size() < index + STEP;
            }
            return index < rounds.size() ? rounds.get(index) : null;
        }
    }
    /** Only while preparing: up to 10,000 rounds are too many to keep. */
    private static Search search;
    private static Object language;
    /** Whether the results for this villager are the ones a view may show. */
    public static boolean prepared(UUID uuid) { return preparedRevision == revision && uuid.equals(preparedUuid); }
    /** Refresh the view once per changed state on the client tick, never from a draw call. */
    public static void prepareView() {
        // Some results contain text.
        if (language != net.minecraft.locale.Language.getInstance()) { language = net.minecraft.locale.Language.getInstance(); clearCache(); }
        UUID uuid = VillagerTracker.getLastVillagerUuid();
        var data = VillagerTracker.getLastVillagerData();
        if (uuid == null || data.isEmpty() || !SeedProvider.hasSeed()) return;
        if (preparedRevision == revision && uuid.equals(preparedUuid)) return;
        preparing = true;
        try {
            long seed = SeedProvider.getSeed().orElseThrow();
            for (int level = 1; level <= 5; level++) getForecastRounds(seed, data.get(), level, 50);
            for (var target : net.manaz.vtp.render.VillagerHudRenderer.getTargets())
                if (relevant(data.get().profession(), target)) {
                    predictForVillager(seed, uuid, data.get(), target);
                    predictTier(seed, data.get(), target);
                }
            preparedRevision = revision; preparedUuid = uuid;
        } finally { preparing = false; search = null; }
    }
    private static boolean matchesTarget(List<TradeSimulator.SimulatedOffer> offers, TradeTarget target) {
        return offers.stream().anyMatch(target::matches);
    }
    /** Book targets apply to professions that sell books; trade targets to their own profession. */
    public static boolean relevant(Holder<VillagerProfession> profession, TradeTarget target) {
        return target instanceof ItemTarget item ? item.profession().equals(VillagerTracker.professionId(profession)) : sellsBooks(profession);
    }
    private static final Map<VillagerProfession, Boolean> bookSellers = new IdentityHashMap<>();
    public static boolean sellsBooks(Holder<VillagerProfession> profession) {
        return bookSellers.computeIfAbsent(profession.value(), ignored -> {
            for (int tier = 1; tier <= 5; tier++) {
                var key = TradeDataLoader.getTradeSetKey(profession, tier);
                if (key != null && TradeDataLoader.getTradeSet(key).stream().flatMap(set -> TradeDataLoader.getTradesFromSet(set).stream())
                        .anyMatch(TradeSimulator::sellsBooks)) return true;
            }
            return false;
        });
    }
    /** True when every villager offers this tier's whole pool, so rerolls and waiting change nothing. */
    public static boolean alwaysOffersAll(VillagerData data, int tier) {
        if (!compatibilityProblem(data.profession(), tier).isEmpty()) return false;
        var set = set(data.profession(), tier);
        return set.isPresent() && refused(set.get(), data.type()).filter(refused -> TradeSimulator.alwaysOffersAll(set.get(), refused)).isPresent();
    }
    /** The first villager, counted across the world, that will get the target on reaching one of the tiers above Novice. */
    public static Optional<TierResult> predictTier(long seed, VillagerData data, TradeTarget target) {
        var profession = data.profession();
        if (target instanceof ItemTarget item && item.tier() == 1) return Optional.empty();
        int from = target instanceof ItemTarget item ? item.tier() : 2, to = target instanceof ItemTarget item ? item.tier() : 5;
        List<Integer> next = new ArrayList<>();
        for (int tier = from; tier <= to; tier++) next.add(VillagerTracker.getNextRoundForLevel(profession, tier));
        TierKey key = new TierKey(seed, data, target, next);
        TierResult cached = tierCache.get(key);
        if (cached != null) return Optional.of(cached);
        if (!preparing) return Optional.empty();
        TierResult best = null;
        for (int tier = from; tier <= to; tier++) {
            var rounds = getForecastRounds(seed, data, tier, best == null || best.offer().isEmpty() ? MAX_VILLAGERS : best.index());
            for (int i = 0; i < rounds.size(); i++) {
                var offer = rounds.get(i).stream().filter(target::matches).findFirst();
                if (offer.isEmpty()) continue;
                best = new TierResult(tier, i, offer, alwaysOffersAll(data, tier), i + 1);
                break;
            }
            if (best == null && !rounds.isEmpty()) best = new TierResult(tier, 0, Optional.empty(), false, rounds.size());
        }
        if (best != null) tierCache.put(key, best);
        return Optional.ofNullable(best);
    }
    public static boolean matchesObserved(VillagerData data, int round, List<ObservedOffer> observed) {
        var predicted = getUpcomingRounds(SeedProvider.getSeed().orElseThrow(), data, data.level(), round, 1);
        return !predicted.isEmpty() && OfferMatching.same(TradeSimulator.fingerprint(predicted.getFirst()), observed);
    }
    public static List<Integer> findObserved(VillagerData data, List<ObservedOffer> observed, int expected) {
        int start = Math.max(0, expected - maxRerolls);
        int count = Math.min(MAX_ROUND - start + 1, Math.max(maxRerolls, expected - start + maxRerolls));
        var rounds = getUpcomingRounds(SeedProvider.getSeed().orElseThrow(), data, data.level(), start, count);
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i < rounds.size(); i++) {
            if (OfferMatching.same(TradeSimulator.fingerprint(rounds.get(i)), observed)) matches.add(start + i);
            if (matches.size() > 1) break; // Ambiguity must never silently pick a candidate.
        }
        return matches;
    }

    public record CalibrationSpec(ResourceKey<Enchantment> enchantment, int level, int price, boolean noTrade,
                                  List<ObservedOffer> offers) {
        public CalibrationSpec { offers = List.copyOf(offers); }
        public CalibrationSpec(ResourceKey<Enchantment> enchantment, int level, int price, boolean noTrade) {
            this(enchantment, level, price, noTrade, List.of());
        }
        public CalibrationSpec(ResourceKey<Enchantment> ench, int level) { this(ench, level, -1, false); }
        public static CalibrationSpec of(ResourceKey<Enchantment> ench, int level, int price) { return new CalibrationSpec(ench, level, price, false); }
        public static CalibrationSpec missing() { return new CalibrationSpec(null, 0, -1, true); }
        public static CalibrationSpec captured(List<ObservedOffer> offers) {
            return new CalibrationSpec(null, 0, -1, false, offers);
        }
    }
    public static List<Integer> findCalibrationSequence(long seed, VillagerData data, List<CalibrationSpec> specs) {
        if (specs.isEmpty() || specs.size() > 100) return List.of();
        int next = VillagerTracker.getNextRoundForLevel(data.profession(), data.level());
        int start = Math.max(0, next - maxRerolls);
        int count = Math.min(20000, maxRerolls + next - start + specs.size() - 1);
        var rounds = getUpcomingRounds(seed, data, data.level(), start, count);
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i + specs.size() <= rounds.size(); i++) {
            boolean match = true;
            for (int j = 0; j < specs.size(); j++) {
                CalibrationSpec spec = specs.get(j);
                if (!spec.offers().isEmpty()) {
                    if (!OfferMatching.same(spec.offers(), TradeSimulator.fingerprint(rounds.get(i + j)))) {
                        match = false; break;
                    }
                    continue;
                }
                var books = rounds.get(i + j).stream().flatMap(o -> o.enchantment().stream()).toList();
                if (spec.noTrade() ? !books.isEmpty() : books.stream().noneMatch(e ->
                        e.enchantment().is(spec.enchantment()) && e.level() == spec.level()
                                && (spec.price() < 0 || e.emeraldPrice() == spec.price()))) { match = false; break; }
            }
            if (match) matches.add(start + i + specs.size() - 1);
        }
        return List.copyOf(matches);
    }
    public static Optional<ResourceKey<TradeSet>> applyCalibration(Holder<VillagerProfession> profession, int level, int round) {
        var key = TradeDataLoader.getTradeSetKey(profession, level);
        if (key == null) return Optional.empty();
        setOffset(key, round); return Optional.of(key);
    }
}
