package net.manaz.vtp;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import net.manaz.vtp.gui.VtpAccent;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.*;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.seed.ServerSeedStore;
import net.manaz.vtp.seed.ServerWorlds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Session identity is captured at JOIN, before Minecraft tears down its connection on disconnect. */
public final class VtpPersistence {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("vtp");
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "VTP state writer"); thread.setDaemon(true); return thread;
    });
    private static CompletableFuture<Void> pendingWrite = CompletableFuture.completedFuture(null);
    private static String identity;
    private static Long sessionSeed;
    private static boolean dirty;
    private static int ticks;
    private static long epoch;

    public static long epoch() { return epoch; }
    public static void beginSession() {
        resetState(); sessionSeed = null;
        ServerWorlds.join();
        identity = currentIdentity();
    }
    private static String currentIdentity() {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        String world = ServerWorlds.current();
        return server != null ? "world:" + server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                : world != null ? "server:" + world
                : "connection:" + mc.getConnection().getConnection().getRemoteAddress();
    }
    /** Uses the seed saved for this server's current world, if there is one. */
    public static void restoreSeed() {
        String world = ServerWorlds.current();
        if (world != null) ServerSeedStore.getSeedForServer(world).ifPresent(seed -> {
            SeedProvider.setManualSeed(seed);
            VillagerTradingPredictor.LOGGER.info("[VTP] Restored the saved seed for this server");
        });
    }
    /** Goes on with another of this server's worlds, which has its own seed, targets and history. Empty is the unnamed one. */
    public static void changeWorld(String name) {
        String world = ServerWorlds.find(name).orElse(name.trim());
        if (!ServerWorlds.available() || world.equals(ServerWorlds.selected())) return;
        if (sessionSeed != null) save(sessionSeed);
        var targets = VillagerHudRenderer.getTargets();
        SeedProvider.clearManualSeed();
        resetState(); sessionSeed = null;
        ServerWorlds.select(world);
        identity = currentIdentity();
        restoreSeed();
        // Nothing is saved for a world without a seed, so it starts with the same wishes.
        SeedProvider.getSeed().ifPresentOrElse(VtpPersistence::load, () -> VillagerHudRenderer.setTargets(targets));
    }
    private static void resetState() {
        epoch++; dirty = false;
        VillagerTracker.clear(); HudVisibility.reset(); PredictionEngine.clearAllOffsets(); SingleplayerSequences.clear();
        CalibrationListStore.clear(); CalibrationDraftStore.clear(); CalibrationService.clear(); VillagerHudRenderer.clearTargets();
    }
    public static void markDirty() { dirty = true; }
    public static void tick() {
        if (++ticks % 20 == 0 && dirty && sessionSeed != null) save(sessionSeed);
    }
    public static void saveCurrentWorldState() { markDirty(); }
    public static void changeSeed(long seed) {
        String world = ServerWorlds.current();
        if (world != null) ServerSeedStore.saveSeedForServer(world, seed);
        if (sessionSeed != null && sessionSeed == seed && SeedProvider.getSeed().equals(OptionalLong.of(seed))) return;
        if (sessionSeed != null && dirty) save(sessionSeed);
        var targets = new LinkedHashSet<>(VillagerHudRenderer.getTargets());
        SeedProvider.setManualSeed(seed);
        load(seed);
        // What the player wants does not depend on the seed, so it joins whatever was saved for the new one.
        if (targets.isEmpty()) return;
        targets.addAll(VillagerHudRenderer.getTargets());
        VillagerHudRenderer.setTargets(List.copyOf(targets));
        markDirty();
    }
    public static void endSession() {
        if (sessionSeed != null) save(sessionSeed);
        saveGlobalSettings();
        resetState(); sessionSeed = null; identity = null;
    }
    public static void flush() { pendingWrite.join(); }
    /** @param root runs on the writer thread, so it may only use immutable values and JSON that nobody else changes */
    private static void write(Path path, Supplier<JsonObject> root) {
        pendingWrite = CompletableFuture.runAsync(() -> {
            try { StateFiles.writeAtomic(path, GSON.toJson(root.get())); }
            catch (Exception e) { VillagerTradingPredictor.LOGGER.error("[VTP] Could not save {}", withoutSeed(path), withoutSeed(e)); }
        }, WRITER);
    }
    /** World files are named after their seed, and logs get shared. */
    private static String withoutSeed(Object text) { return String.valueOf(text).replaceAll("-?[0-9]+[.]json", "*.json"); }
    private static Exception withoutSeed(Exception e) {
        var safe = new Exception(withoutSeed((Object) e));
        safe.setStackTrace(e.getStackTrace());
        return safe;
    }
    public static void save(long seed) {
        if (identity == null) return;
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 3);
        root.addProperty("minecraftVersion", net.manaz.vtp.compat.BuildInfo.minecraftFamily());
        root.addProperty("seed", seed);
        JsonObject offsets = new JsonObject();
        PredictionEngine.getAllOffsets().forEach((key, value) -> offsets.addProperty(key.identifier().toString(), value));
        root.add("sequenceOffsets", offsets);
        root.add("tradeSetTotals", GSON.toJsonTree(VillagerTracker.getTradeSetTotals()));
        if (VillagerTracker.getLastVillagerUuid() != null) root.addProperty("lastVillager", VillagerTracker.getLastVillagerUuid().toString());
        root.add("targets", json(VillagerHudRenderer.getTargets()));
        // Calibration observations/candidates are transient and bound to a session, never replayed after reconnect.
        // By far the largest part after a visit to a trading hall, so the writer thread turns it into text.
        var states = VillagerTracker.getVillagerSavedStates();
        write(DIR.resolve(StateFiles.filename(identity, seed)), () -> {
            JsonObject villagers = new JsonObject();
            states.forEach((uuid, state) -> villagers.add(uuid.toString(), GSON.toJsonTree(state)));
            root.add("villagers", villagers);
            return root;
        });
        dirty = false;
    }
    public static void load(long seed) {
        flush(); resetState(); sessionSeed = seed;
        if (identity == null) return;
        Path file = DIR.resolve(StateFiles.filename(identity, seed));
        boolean legacy = !Files.exists(file);
        if (legacy) file = DIR.resolve(seed + ".json");
        if (!Files.exists(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            VillagerHudRenderer.setTargets(targets(root, "targets"));
            if (legacy || !root.has("schemaVersion") || root.get("schemaVersion").getAsInt() != 3
                    || !root.has("minecraftVersion") || !root.get("minecraftVersion").getAsString().equals(net.manaz.vtp.compat.BuildInfo.minecraftFamily())) {
                VillagerTradingPredictor.LOGGER.info("[VTP] Imported targets only. Old inferred trade state requires fresh observation/calibration.");
                return;
            }
            Map<ResourceKey<TradeSet>, Integer> offsets = new HashMap<>();
            root.getAsJsonObject("sequenceOffsets").entrySet().forEach(e ->
                    offsets.put(ResourceKey.create(Registries.TRADE_SET, Identifier.parse(e.getKey())), e.getValue().getAsInt()));
            Map<String, Integer> totals = new HashMap<>();
            root.getAsJsonObject("tradeSetTotals").entrySet().forEach(e -> {
                int value = e.getValue().getAsInt();
                if (Math.abs((long) value) <= PredictionEngine.MAX_ROUND) totals.put(e.getKey(), value);
            });
            Map<UUID, VillagerTracker.VillagerSavedState> states = new LinkedHashMap<>();
            root.getAsJsonObject("villagers").entrySet().forEach(e -> {
                try {
                    var state = GSON.fromJson(e.getValue(), VillagerTracker.VillagerSavedState.class);
                    if (state != null && state.profession() != null && state.observedOffers() != null
                            && state.levelOffers() != null && state.levelRounds() != null)
                        states.put(UUID.fromString(e.getKey()), state);
                } catch (Exception ignored) { }
            });
            PredictionEngine.loadOffsets(offsets);
            VillagerTracker.loadState(totals, states);
            if (root.has("lastVillager")) VillagerTracker.setLastVillagerUuid(UUID.fromString(root.get("lastVillager").getAsString()));
        } catch (Exception e) {
            resetState();
            VillagerTradingPredictor.LOGGER.error("[VTP] Could not load {}; starting with unverified state", withoutSeed(file), withoutSeed(e));
            try { Files.copy(file, file.resolveSibling(file.getFileName() + ".invalid-" + System.currentTimeMillis() + ".bak")); }
            catch (Exception backupError) { VillagerTradingPredictor.LOGGER.warn("[VTP] Could not back up invalid state", withoutSeed(backupError)); }
        }
    }
    private static JsonArray json(List<TradeTarget> targets) {
        JsonArray result = new JsonArray();
        for (var target : targets) {
            JsonObject json = new JsonObject();
            switch (target) {
                case EnchantmentTarget book -> {
                    json.addProperty("enchantment", book.enchantmentKey().identifier().toString());
                    json.addProperty("level", book.minLevel()); json.addProperty("maxPrice", book.maxPrice());
                }
                case ItemTarget item -> json = GSON.toJsonTree(item).getAsJsonObject();
            }
            result.add(json);
        }
        return result;
    }
    private static List<TradeTarget> targets(JsonObject root, String name) {
        List<TradeTarget> targets = new ArrayList<>();
        if (root.has(name)) for (var element : root.getAsJsonArray(name)) {
            try {
                var value = element.getAsJsonObject();
                if (value.has("result")) {
                    var item = GSON.fromJson(value, ItemTarget.class);
                    if (item.profession() != null && item.costA() != null && item.costB() != null && item.tier() >= 1 && item.tier() <= 5)
                        targets.add(item);
                    continue;
                }
                targets.add(new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT,
                        Identifier.parse(value.get("enchantment").getAsString())), Math.clamp(value.get("level").getAsInt(), 1, 255),
                        value.has("maxPrice") ? value.get("maxPrice").getAsInt() : -1));
            } catch (Exception ignored) { }
        }
        return targets;
    }
    /** One file for the whole game profile, so favorites are there in every world and on every server. */
    public static void saveFavorites() {
        JsonObject root = new JsonObject();
        root.add("favorites", json(Favorites.all()));
        write(DIR.resolve("favorites.json"), () -> root);
    }
    public static void loadFavorites() {
        Path file = DIR.resolve("favorites.json");
        if (!Files.exists(file)) return;
        try { Favorites.set(targets(JsonParser.parseString(Files.readString(file)).getAsJsonObject(), "favorites")); }
        catch (Exception e) {
            VillagerTradingPredictor.LOGGER.warn("[VTP] Could not read favorites", e);
            // The next star would overwrite the file.
            try { Files.copy(file, file.resolveSibling("favorites.json.invalid-" + System.currentTimeMillis() + ".bak")); }
            catch (Exception backupError) { VillagerTradingPredictor.LOGGER.warn("[VTP] Could not back up favorites", backupError); }
        }
    }
    public static void saveGlobalSettings() {
        JsonObject root = new JsonObject();
        root.addProperty("enabled", VillagerHudRenderer.isEnabled());
        root.addProperty("maxRerolls", PredictionEngine.getMaxRerolls());
        root.addProperty("accentColor", VtpAccent.hex(VtpAccent.color()));
        root.addProperty("hudVisibility", HudVisibility.mode().name());
        root.addProperty("hudTimeoutSeconds", HudVisibility.seconds());
        root.addProperty("hudRangeBlocks", HudVisibility.range());
        root.addProperty("romanNumerals", VillagerHudRenderer.isRomanNumerals());
        root.addProperty("showLevels", VillagerHudRenderer.isShowLevels());
        root.addProperty("allTrades", VillagerHudRenderer.isAllTrades());
        root.addProperty("hudSizePercent", HudSize.percent());
        root.addProperty("seedVisible", SeedProvider.isSeedVisible());
        write(DIR.resolve("settings.json"), () -> root);
    }
    public static void loadGlobalSettings() {
        Path file = DIR.resolve("settings.json");
        if (!Files.exists(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if (root.has("enabled")) VillagerHudRenderer.setEnabled(root.get("enabled").getAsBoolean());
            if (root.has("maxRerolls")) PredictionEngine.setMaxRerolls(root.get("maxRerolls").getAsInt());
            // Old theme choices are retired; all panels now use the unified dark frame.
            if (root.has("accentColor")) VtpAccent.parse(root.get("accentColor").getAsString()).ifPresent(VtpAccent::set);
            HudVisibility.configure(root.has("hudVisibility") ? HudVisibility.Mode.parse(root.get("hudVisibility").getAsString()) : HudVisibility.Mode.NEVER,
                    root.has("hudTimeoutSeconds") ? root.get("hudTimeoutSeconds").getAsInt() : 10,
                    root.has("hudRangeBlocks") ? root.get("hudRangeBlocks").getAsInt() : 16);
            if (root.has("showLevels")) VillagerHudRenderer.setShowLevels(root.get("showLevels").getAsBoolean());
            if (root.has("allTrades")) VillagerHudRenderer.setAllTrades(root.get("allTrades").getAsBoolean());
            if (root.has("romanNumerals")) VillagerHudRenderer.setRomanNumerals(root.get("romanNumerals").getAsBoolean());
            HudSize.set(root.has("hudSizePercent") ? root.get("hudSizePercent").getAsInt() : HudSize.DEFAULT);
            SeedProvider.setSeedVisible(root.has("seedVisible") && root.get("seedVisible").getAsBoolean());
        } catch (Exception e) {
            VillagerTradingPredictor.LOGGER.warn("[VTP] Could not read settings", e);
            // Leaving a world saves them again.
            try { StateFiles.setAside(file); }
            catch (Exception backupError) { VillagerTradingPredictor.LOGGER.warn("[VTP] Could not back up settings", backupError); }
        }
    }
}
