package net.manaz.vtp.trade;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import net.manaz.vtp.VillagerTradingPredictor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Loads vanilla TRADE_SET and VILLAGER_TRADE data directly from the Minecraft jar
 * (accessible as classpath resources) for use in multiplayer.
 *
 * The "trades" field in a TradeSet JSON is a HolderSet<VillagerTrade> which may be:
 *   - a tag reference:  "#minecraft:librarian/level_1"
 *   - a list of keys:  ["minecraft:foo", ...]
 *   - inline objects:  [{...}, ...]
 *
 * For tag references, we load the tag JSON, resolve all member VillagerTrade entries,
 * register them in a local MappedRegistry, and bind the tag before decoding TradeSet.
 */
public class ClientTradeRegistry {

    private static final Map<ResourceKey<TradeSet>, TradeSet> tradeSetCache = new HashMap<>();
    private static final Map<TradeSet, HolderLookup.Provider> tradeSetLookups = new IdentityHashMap<>();
    private static RegistryAccess clientAccess = null;
    private static boolean initialized = false, incomplete;

    private static final class StructureNames implements HolderLookup.RegistryLookup<Structure> {
        @Override public ResourceKey<? extends Registry<? extends Structure>> key() { return Registries.STRUCTURE; }
        @Override public Lifecycle registryLifecycle() { return Lifecycle.stable(); }
        @Override public java.util.stream.Stream<Holder.Reference<Structure>> listElements() { return java.util.stream.Stream.empty(); }
        @Override public java.util.stream.Stream<HolderSet.Named<Structure>> listTags() { return java.util.stream.Stream.empty(); }
        @Override public Optional<Holder.Reference<Structure>> get(ResourceKey<Structure> id) { return Optional.empty(); }
        @SuppressWarnings("deprecation")
        @Override public Optional<HolderSet.Named<Structure>> get(TagKey<Structure> id) { return Optional.of(HolderSet.emptyNamed(this, id)); }
    }

    public static void init() {
        if (initialized) return;

        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            VillagerTradingPredictor.LOGGER.warn("[VTP] ClientTradeRegistry.init() called before level loaded");
            return;
        }
        clientAccess = client.level.registryAccess();
        initialized = true;
        VillagerTradingPredictor.LOGGER.info("[VTP] ClientTradeRegistry initialized for multiplayer");
    }

    public static Optional<TradeSet> getTradeSet(ResourceKey<TradeSet> key) {
        // Retry here if an earlier init call had no loaded level.
        if (!initialized) init();
        if (!initialized || clientAccess == null) return Optional.empty();

        if (tradeSetCache.containsKey(key)) {
            return Optional.ofNullable(tradeSetCache.get(key));
        }

        Optional<TradeSet> result = loadTradeSet(key);

        if (result.isPresent()) {
            VillagerTradingPredictor.LOGGER.info("[VTP] Loaded TradeSet from classpath: {}", key.identifier());
        } else {
            VillagerTradingPredictor.LOGGER.warn("[VTP] Could not load TradeSet from classpath: {}", key.identifier());
        }

        tradeSetCache.put(key, result.orElse(null));
        return result;
    }

    public static void clear() {
        tradeSetCache.clear();
        tradeSetLookups.clear();
        clientAccess = null;
        initialized = false;
    }

    // ─────────────────────────────────────────────────────────────────────────

    static Optional<HolderLookup.Provider> getLookup(TradeSet tradeSet) {
        return Optional.ofNullable(tradeSetLookups.get(tradeSet));
    }

    private static Optional<TradeSet> loadTradeSet(ResourceKey<TradeSet> key) {
        String tsPath = dataPath(key, "trade_set");
        JsonElement tsJson = loadRawJson(tsPath);
        if (tsJson == null) return Optional.empty();

        // Build a local VillagerTrade registry, resolving tags and entries from classpath
        // Servers do not send structures. Map trades only name them, so a registry that knows every tag by name is enough.
        List<HolderLookup.RegistryLookup<?>> registries = new ArrayList<>(clientAccess.listRegistries()
                .filter(reg -> !reg.key().equals(Registries.VILLAGER_TRADE)).toList());
        if (registries.stream().noneMatch(reg -> reg.key().equals(Registries.STRUCTURE))) registries.add(new StructureNames());
        incomplete = false;
        RegistryOps<JsonElement> vtOps = RegistryOps.create(JsonOps.INSTANCE, HolderLookup.Provider.create(registries.stream()));
        MappedRegistry<VillagerTrade> vtReg = new MappedRegistry<>(Registries.VILLAGER_TRADE, Lifecycle.stable());
        Map<TagKey<VillagerTrade>, List<Holder<VillagerTrade>>> tagBindings = new HashMap<>();

        if (tsJson.isJsonObject()) {
            JsonElement tradesEl = tsJson.getAsJsonObject().get("trades");
            if (tradesEl != null) {
                collectEntries(tradesEl, vtReg, tagBindings, vtOps);
            }
        }

        // One missing trade would shift every draw, so a partial pool is worse than none.
        if (incomplete) return Optional.empty();

        vtReg.bindTags(tagBindings);
        vtReg.freeze(); // transitions tagSet from "unbound" to "bound" state so tag lookups work
        VillagerTradingPredictor.LOGGER.info("[VTP] VillagerTrade registry: {} entries, {} tags",
                vtReg.size(), tagBindings.size());

        HolderLookup.Provider lookupProvider = HolderLookup.Provider.create(
                java.util.stream.Stream.concat(registries.stream(), java.util.stream.Stream.of(vtReg)));
        RegistryOps<JsonElement> tsOps = RegistryOps.create(JsonOps.INSTANCE, lookupProvider);
        Optional<TradeSet> result = decodeFromPath(tsPath, TradeSet.CODEC, tsOps);
        // HolderSets belong to this local registry, not the server/client trade registry.
        // Keep its lookup for subsequent validation and serialization of these definitions.
        result.ifPresent(tradeSet -> tradeSetLookups.put(tradeSet, lookupProvider));
        return result;
    }

    /**
     * Recursively walk a HolderSet JSON value, registering all referenced VillagerTrade
     * entries and binding any tags encountered.
     */
    private static void collectEntries(JsonElement el,
                                        MappedRegistry<VillagerTrade> vtReg,
                                        Map<TagKey<VillagerTrade>, List<Holder<VillagerTrade>>> tagBindings,
                                        RegistryOps<JsonElement> vtOps) {
        if (el.isJsonPrimitive()) {
            String value = el.getAsString();
            if (value.startsWith("#")) {
                resolveTag(value.substring(1), vtReg, tagBindings, vtOps);
            } else {
                loadAndRegister(value, vtReg, vtOps);
            }
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                collectEntries(item, vtReg, tagBindings, vtOps);
            }
        }
        // JSON objects = inline VillagerTrade — codec handles them without pre-loading
    }

    /**
     * Load the tag file at /data/<ns>/tags/villager_trade/<path>.json,
     * register all member VillagerTrades, and bind the tag on vtReg.
     */
    private static void resolveTag(String tagId,
                                    MappedRegistry<VillagerTrade> vtReg,
                                    Map<TagKey<VillagerTrade>, List<Holder<VillagerTrade>>> tagBindings,
                                    RegistryOps<JsonElement> vtOps) {
        Identifier tagLoc = tagId.contains(":")
                ? Identifier.parse(tagId)
                : Identifier.fromNamespaceAndPath("minecraft", tagId);
        TagKey<VillagerTrade> tagKey = TagKey.create(Registries.VILLAGER_TRADE, tagLoc);

        if (tagBindings.containsKey(tagKey)) return; // already resolved

        String tagPath = "/data/" + tagLoc.getNamespace()
                + "/tags/villager_trade/" + tagLoc.getPath() + ".json";
        JsonElement tagJson = loadRawJson(tagPath);

        List<Holder<VillagerTrade>> members = new ArrayList<>();
        tagBindings.put(tagKey, members); // register early to prevent infinite recursion

        if (tagJson != null && tagJson.isJsonObject()) {
            JsonElement valuesEl = tagJson.getAsJsonObject().get("values");
            if (valuesEl != null && valuesEl.isJsonArray()) {
                for (JsonElement e : valuesEl.getAsJsonArray()) {
                    if (!e.isJsonPrimitive()) continue;
                    String id = e.getAsString();
                    if (id.startsWith("#")) {
                        // Nested tag — recurse then include its members
                        String nestedId = id.substring(1);
                        resolveTag(nestedId, vtReg, tagBindings, vtOps);
                        Identifier nestedLoc = nestedId.contains(":")
                                ? Identifier.parse(nestedId)
                                : Identifier.fromNamespaceAndPath("minecraft", nestedId);
                        TagKey<VillagerTrade> nestedKey = TagKey.create(Registries.VILLAGER_TRADE, nestedLoc);
                        List<Holder<VillagerTrade>> nestedMembers = tagBindings.get(nestedKey);
                        if (nestedMembers != null) members.addAll(nestedMembers);
                    } else {
                        Optional<Holder<VillagerTrade>> holder = loadAndRegister(id, vtReg, vtOps);
                        holder.ifPresent(members::add);
                    }
                }
            }
        } else {
            incomplete = true;
            VillagerTradingPredictor.LOGGER.warn("[VTP] Tag not found on classpath: {}", tagPath);
        }
    }

    private static Optional<Holder<VillagerTrade>> loadAndRegister(String id,
                                                                     MappedRegistry<VillagerTrade> vtReg,
                                                                     RegistryOps<JsonElement> vtOps) {
        Identifier loc = id.contains(":")
                ? Identifier.parse(id)
                : Identifier.fromNamespaceAndPath("minecraft", id);
        ResourceKey<VillagerTrade> vtKey = ResourceKey.create(Registries.VILLAGER_TRADE, loc);

        // Return existing holder if already registered
        Optional<Holder.Reference<VillagerTrade>> existing = vtReg.get(vtKey);
        if (existing.isPresent()) return existing.map(h -> h);

        String vtPath = dataPath(vtKey, "villager_trade");
        Optional<VillagerTrade> vt = decodeFromPath(vtPath, VillagerTrade.CODEC, vtOps);
        if (vt.isEmpty()) {
            incomplete = true;
            VillagerTradingPredictor.LOGGER.warn("[VTP] VillagerTrade not found on classpath: {}", vtPath);
            return Optional.empty();
        }

        Registry.register(vtReg, loc, vt.get());
        // Get the holder after registration
        return vtReg.get(vtKey).map(h -> h);
    }

    // ─────────────────────────────────────────────────────────────────────────

    /** e.g. key=minecraft:librarian/level_1, type=trade_set → /data/minecraft/trade_set/librarian/level_1.json */
    private static <T> String dataPath(ResourceKey<T> key, String type) {
        return "/data/" + key.identifier().getNamespace()
                + "/" + type + "/" + key.identifier().getPath() + ".json";
    }

    private static JsonElement loadRawJson(String path) {
        try (InputStream is = ClientTradeRegistry.class.getResourceAsStream(path)) {
            if (is == null) return null;
            return JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        } catch (Exception e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to read {}", path, e);
            return null;
        }
    }

    private static <T> Optional<T> decodeFromPath(String path,
                                                    com.mojang.serialization.Codec<T> codec,
                                                    RegistryOps<JsonElement> ops) {
        try (InputStream is = ClientTradeRegistry.class.getResourceAsStream(path)) {
            if (is == null) return Optional.empty();
            JsonElement json = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            return codec.decode(ops, json)
                    .resultOrPartial(err ->
                            VillagerTradingPredictor.LOGGER.warn("[VTP] Decode error for {}: {}", path, err))
                    .map(Pair::getFirst);
        } catch (Exception e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to decode {}", path, e);
            return Optional.empty();
        }
    }
}
