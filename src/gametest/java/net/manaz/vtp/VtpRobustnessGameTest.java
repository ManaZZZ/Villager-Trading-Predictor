package net.manaz.vtp;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.manaz.vtp.compat.ClientCompat;
import net.manaz.vtp.gui.*;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.*;
import net.manaz.vtp.seed.*;
import net.manaz.vtp.trade.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Unusual data packs, damaged files and connections that end or change without a goodbye. */
public final class VtpRobustnessGameTest implements FabricClientGameTest {
    private static final long SEED = 987654321987L;
    private static final int PORT = Integer.getInteger("vtp.test.port", 25598);
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("vtp");
    private interface Step { void run() throws Exception; }
    private final List<String> failures = new ArrayList<>();
    private ClientGameTestContext context;

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    /** The steps are independent, so one failure does not hide the next. */
    private void step(String name, Step step) {
        try { step.run(); VillagerTradingPredictor.LOGGER.info("[VTP ROBUSTNESS TEST] ok: {}", name); }
        catch (Throwable e) {
            failures.add(name + ": " + e);
            VillagerTradingPredictor.LOGGER.error("[VTP ROBUSTNESS TEST] FAILED: {}", name, e);
        }
    }

    @Override public void runTest(ClientGameTestContext context) {
        this.context = context;
        step("damaged files", this::damagedFiles);
        singleplayer();
        server();
        check(failures.isEmpty(), failures.size() + " robustness checks failed: " + failures);
        VillagerTradingPredictor.LOGGER.info("[VTP ROBUSTNESS TEST] PASS");
    }

    private static List<Path> backups(Path file) throws java.io.IOException {
        try (var files = Files.list(CONFIG)) {
            return files.filter(f -> f.getFileName().toString().startsWith(file.getFileName() + ".invalid-")).toList();
        }
    }
    private static void withDamaged(String name, Step step) throws Exception {
        Files.createDirectories(CONFIG);
        Path file = CONFIG.resolve(name);
        byte[] original = Files.exists(file) ? Files.readAllBytes(file) : null;
        for (Path old : backups(file)) Files.delete(old);
        try {
            String damaged = "{\"some.server\": 12";
            Files.writeString(file, damaged);
            step.run();
            var kept = backups(file);
            check(kept.size() == 1 && Files.readString(kept.getFirst()).equals(damaged), name + " was not kept: " + kept);
        } finally {
            for (Path old : backups(file)) Files.delete(old);
            if (original == null) Files.deleteIfExists(file); else Files.write(file, original);
        }
    }
    private void damagedFiles() throws Exception {
        withDamaged("servers.json", () -> context.runOnClient(mc -> {
            ServerSeedStore.saveSeedForServer("Robustness.invalid:1", 7);
            ServerSeedStore.saveSeedForServer("robustness.invalid:2", 8);
            check(ServerSeedStore.getSeedForServer("robustness.invalid:1").equals(OptionalLong.of(7))
                    && ServerSeedStore.getSeedForServer("robustness.invalid:2").equals(OptionalLong.of(8)), "Seeds were not saved after the damage");
        }));
        withDamaged("settings.json", () -> context.runOnClient(mc -> {
            VtpPersistence.loadGlobalSettings(); VtpPersistence.saveGlobalSettings(); VtpPersistence.flush();
        }));
    }

    private static ResourceKey<VillagerProfession> key(String id) {
        return ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.withDefaultNamespace(id));
    }
    @SuppressWarnings("unchecked")
    private static Villager spawn(MinecraftServer mc, String profession, UUID uuid) {
        var level = mc.overworld();
        var villager = new Villager((EntityType<? extends Villager>) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("villager")), level);
        if (uuid != null) villager.setUUID(uuid);
        // Beside the player, so that the crosshair never picks it and the test alone decides who is selected.
        var player = mc.getPlayerList().getPlayers().getFirst();
        villager.setNoAi(true);
        villager.setPos(player.getX() + 3, player.getY(), player.getZ() - 3);
        villager.setVillagerData(villager.getVillagerData().withProfession(
                mc.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key(profession))));
        level.addFreshEntity(villager);
        return villager;
    }
    private static EnchantmentTarget mending() {
        return new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("mending")), 1);
    }
    private static void write(Path pack, String path, String json) throws java.io.IOException {
        Files.createDirectories(pack.resolve(path).getParent());
        Files.writeString(pack.resolve(path), json);
    }

    private void singleplayer() {
        TestWorldSaveHolder save = new TestWorldSaveHolder();
        try (var world = context.worldBuilder().create()) {
            save.world = world.getWorldSave();
            step("seed command in singleplayer", this::seedCommand);
            step("target added while the villager is unloaded", () -> unloadedVillager(world.getServer()));
            step("search for several targets", () -> search(world.getServer()));
            step("saved villagers", this::savedVillagers);
        }
        Path pack = save.world.getSaveDirectory().resolve("datapacks/vtp-robustness");
        step("write data pack", () -> {
            write(pack, "pack.mcmeta", "{\"pack\":{\"description\":\"VTP test\",\"min_format\":101,\"max_format\":9999}}");
            write(pack, "data/vtp-test/villager_trade/random_price.json", "{\"wants\":{\"id\":\"minecraft:emerald\",\"count\":{\"type\":\"minecraft:uniform\","
                    + "\"min\":2,\"max\":5}},\"gives\":{\"id\":\"minecraft:apple\"},\"max_uses\":16,\"xp\":2,\"reputation_discount\":0.05}");
            write(pack, "data/minecraft/tags/villager_trade/butcher/level_1.json",
                    "{\"replace\":true,\"values\":[\"minecraft:butcher/1/chicken_emerald\",\"vtp-test:random_price\"]}");
        });
        try (var world = save.world.open()) {
            step("random prices", () -> randomPrices(world.getServer()));
            step("data pack reload", () -> reload(world.getServer(), pack));
        }
    }
    private static final class TestWorldSaveHolder { net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave world; }

    private void seedCommand() {
        long actual = context.computeOnClient(mc -> mc.getSingleplayerServer().overworld().getSeed());
        context.runOnClient(mc -> mc.player.connection.sendCommand("vtp seed " + SEED));
        context.waitTicks(3);
        try { context.runOnClient(mc -> check(SeedProvider.getSeed().equals(OptionalLong.of(actual)), "The command replaced this world's seed")); }
        finally { context.runOnClient(mc -> SeedProvider.clearManualSeed()); }
    }

    private void unloadedVillager(TestServerContext server) {
        var spawned = server.computeOnServer(mc -> spawn(mc, "librarian", null));
        UUID uuid = spawned.getUUID();
        var data = spawned.getVillagerData();
        context.runOnClient(mc -> { VillagerHudRenderer.clearTargets(); VillagerTracker.updateAndSelect(uuid, data); });
        context.waitFor(mc -> SingleplayerSequences.ready(uuid));
        server.runOnServer(mc -> mc.overworld().getEntity(uuid).discard());
        // Snapshots expire after two real seconds, however fast the test ticks.
        context.waitFor(mc -> !SingleplayerSequences.ready(uuid), 6000);
        context.runOnClient(mc -> VillagerHudRenderer.addTarget(mending()));
        context.waitTicks(5);
        context.runOnClient(mc -> check(HudView.current().result().equals("Waiting for trades"), "Unexpected result without a villager: " + HudView.current().result()));
        server.runOnServer(mc -> spawn(mc, "librarian", uuid));
        context.waitFor(mc -> SingleplayerSequences.ready(uuid));
        context.waitTicks(10);
        context.runOnClient(mc -> check(HudView.current().found(), "Still stuck after the villager came back: " + HudView.current().result()));
        server.runOnServer(mc -> mc.overworld().getEntity(uuid).discard());
        context.runOnClient(mc -> VillagerHudRenderer.clearTargets());
    }

    /** All targets share one search, so each must still find exactly what a search of its own would. */
    private void search(TestServerContext server) {
        var spawned = server.computeOnServer(mc -> spawn(mc, "librarian", null));
        UUID uuid = spawned.getUUID();
        var data = spawned.getVillagerData();
        int limit = context.computeOnClient(mc -> PredictionEngine.getMaxRerolls());
        context.runOnClient(mc -> { VillagerHudRenderer.clearTargets(); PredictionEngine.setMaxRerolls(10000); VillagerTracker.updateAndSelect(uuid, data); });
        context.waitFor(mc -> SingleplayerSequences.ready(uuid));
        context.runOnClient(mc -> {
            long seed = SeedProvider.getSeed().orElseThrow();
            List<TradeTarget> targets = new ArrayList<>();
            for (var enchantment : TradeDataLoader.getTradeableEnchantments())
                targets.add(new EnchantmentTarget(enchantment.unwrapKey().orElseThrow(), enchantment.value().getMaxLevel(), enchantment.value().getMaxLevel() > 2 ? 18 : -1));
            // Nobody sells these, so they need the whole range.
            List<TradeTarget> never = new ArrayList<>();
            for (int price = 1; price <= 6; price++) never.add(new EnchantmentTarget(mending().enchantmentKey(), 1, price));
            targets.addAll(never);
            VillagerHudRenderer.setTargets(targets);
            PredictionEngine.prepareView();
            var rounds = PredictionEngine.getForecastRounds(seed, data, 1, 10000);
            check(rounds.size() == 10000, "Only " + rounds.size() + " rounds");
            boolean pending = VillagerTracker.isAwaitingOffers(uuid);
            int far = 0;
            for (var target : targets) {
                var result = PredictionEngine.predictForVillager(seed, uuid, data, target);
                if (result.rerollsNeeded().filter(n -> n == 0).isPresent() && !pending) continue;
                int first = 0;
                while (first < rounds.size() && rounds.get(first).stream().noneMatch(target::matches)) first++;
                check(first == rounds.size() ? !result.found() && result.maxRerollsSearched() == rounds.size()
                        : result.rerollsNeeded().equals(Optional.of(SequencePosition.remaining(first, 0, pending))), target.label() + ": " + result.rerollsNeeded() + " instead of round " + first);
                if (first < rounds.size()) far = Math.max(far, first);
            }
            check(far > 512, "No target lies beyond the first step of the search: " + far);
            VillagerTradingPredictor.LOGGER.info("[VTP ROBUSTNESS TEST] 10,000 rounds: {} ms for one target, {} ms for {}", millis(never.subList(0, 1)), millis(never), never.size());
            VillagerHudRenderer.setTargets(List.of(mending()));
        });
        context.waitTicks(5);
        Object view = context.computeOnClient(mc -> HudView.current());
        context.waitTicks(3);
        // Snapshots keep arriving and confirm the same state.
        context.runOnClient(mc -> check(HudView.current() == view, "The HUD view is rebuilt although nothing changed"));
        context.runOnClient(mc -> { VillagerHudRenderer.setRomanNumerals(true); HudView.tick(); check(HudView.current().target().equals("Mending I"), "The HUD view missed a setting"); });
        context.runOnClient(mc -> { VillagerHudRenderer.setRomanNumerals(false); VillagerHudRenderer.clearTargets(); PredictionEngine.setMaxRerolls(limit); });
        context.waitTicks(2);
        context.runOnClient(mc -> check(!HudView.current().tracking(), "The HUD view missed that the targets are gone"));
        server.runOnServer(mc -> mc.overworld().getEntity(uuid).discard());
    }
    private static long millis(List<TradeTarget> targets) {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            VillagerHudRenderer.setTargets(targets);
            long start = System.nanoTime();
            PredictionEngine.prepareView();
            best = Math.min(best, System.nanoTime() - start);
        }
        return best / 1_000_000;
    }
    private void savedVillagers() {
        context.runOnClient(mc -> {
            var access = mc.level.registryAccess();
            var data = new VillagerData(access.lookupOrThrow(Registries.VILLAGER_TYPE).getOrThrow(VillagerType.PLAINS),
                    access.lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key("librarian")), 1);
            VillagerTracker.clear();
            var paper = List.of(new ObservedOffer("minecraft:emerald", 1, "minecraft:paper", 24, "minecraft:air", 0, List.of()));
            var first = UUID.randomUUID(); var second = UUID.randomUUID();
            VillagerTracker.update(UUID.randomUUID(), data);
            check(VillagerTracker.getVillagerSavedStates().isEmpty(), "A villager that was only seen is saved");
            VillagerTracker.observe(first, data, paper, true);
            VillagerTracker.observe(second, data, paper, true);
            for (int i = 2; i < VillagerTracker.MAX_SAVED; i++) VillagerTracker.observe(UUID.randomUUID(), data, paper, true);
            VillagerTracker.observePending(first, data);
            VillagerTracker.observe(first, data, paper, true);
            VillagerTracker.observe(UUID.randomUUID(), data, paper, true);
            var saved = VillagerTracker.getVillagerSavedStates();
            check(saved.size() == VillagerTracker.MAX_SAVED && saved.containsKey(first) && !saved.containsKey(second),
                    "Not the last observed villagers are kept: " + saved.size());
            long seed = SeedProvider.getSeed().orElseThrow();
            VtpPersistence.save(seed);
            VtpPersistence.load(seed);
            check(VillagerTracker.getVillagerSavedStates().equals(saved), "Saved villagers changed by saving and loading");
            VillagerTracker.clear(); VtpPersistence.save(seed);
        });
    }

    private void randomPrices(TestServerContext server) {
        var spawned = server.computeOnServer(mc -> spawn(mc, "butcher", null));
        UUID uuid = spawned.getUUID();
        var data = spawned.getVillagerData();
        context.runOnClient(mc -> { VillagerHudRenderer.clearTargets(); VillagerTracker.updateAndSelect(uuid, data); });
        context.waitFor(mc -> SingleplayerSequences.ready(uuid));
        context.runOnClient(mc -> {
            String problem = PredictionEngine.compatibilityProblem(data.profession(), 1);
            check(problem.equals("random trade costs"), "The data pack trade is not in use: " + problem);
            // As saved before the data pack changed; the HUD asks this on every tick.
            var target = new ItemTarget("minecraft:butcher", 1, "minecraft:chicken", "", "minecraft:emerald");
            check(PredictionEngine.neverOffered(data, target).isEmpty(), "Claims to know what an unsupported tier offers");
        });
        context.setScreen(VtpSettingsScreen::new);
        try {
            context.runOnClient(mc -> VtpAllTradesGameTest.open(mc, "Trades"));
            context.waitTicks(5);
            context.takeScreenshot("vtp-random-price");
            context.runOnClient(mc -> {
                var rows = VtpUiGameTest.list(ClientCompat.screen(mc), "Available trades").rows();
                check(rows.stream().anyMatch(r -> r.text().equals("Apple")), "Unsupported trade is not listed: " + rows.stream().map(VtpList.Entry::text).toList());
            });
        } finally { context.setScreen(() -> null); }
        server.runOnServer(mc -> mc.overworld().getEntity(uuid).discard());
    }

    private static Set<String> sold(net.minecraft.client.Minecraft mc, VillagerData data) {
        Set<String> costs = new TreeSet<>();
        for (var round : PredictionEngine.getForecastRounds(mc.getSingleplayerServer().overworld().getSeed(), data, 1, 50))
            for (var offer : round) costs.add(offer.offer().costA());
        return costs;
    }
    private void reload(TestServerContext server, Path pack) throws Exception {
        var spawned = server.computeOnServer(mc -> spawn(mc, "farmer", null));
        UUID uuid = spawned.getUUID();
        var data = spawned.getVillagerData();
        context.runOnClient(mc -> VillagerTracker.updateAndSelect(uuid, data));
        context.waitFor(mc -> SingleplayerSequences.ready(uuid));
        context.runOnClient(mc -> check(sold(mc, data).size() == 5, "Vanilla farmers should have five trades: " + sold(mc, data)));
        write(pack, "data/minecraft/tags/villager_trade/farmer/level_1.json",
                "{\"replace\":true,\"values\":[\"minecraft:farmer/1/wheat_emerald\",\"minecraft:farmer/1/potato_emerald\"]}");
        server.runCommand("reload");
        for (int tick = 0; server.computeOnServer(mc -> net.manaz.vtp.compat.TradeCompat.trades(mc.registryAccess().lookupOrThrow(Registries.TRADE_SET)
                .getValueOrThrow(data.profession().value().getTrades(1))).size()) != 2; tick++) {
            check(tick < 1200, "The data pack was not reloaded");
            context.waitTick();
        }
        context.waitTicks(10);
        context.runOnClient(mc -> check(sold(mc, data).equals(Set.of("minecraft:wheat", "minecraft:potato")), "Forecast uses the old trades: " + sold(mc, data)));
        server.runOnServer(mc -> mc.overworld().getEntity(uuid).discard());
    }

    private void server() {
        try {
            // The run directory is kept between runs.
            Files.deleteIfExists(CONFIG.resolve(StateFiles.filename("server:localhost:" + PORT, SEED)));
        } catch (java.io.IOException e) { throw new AssertionError(e); }
        Properties properties = new Properties();
        properties.setProperty("server-ip", "127.0.0.1");
        properties.setProperty("server-port", String.valueOf(PORT));
        try (var server = context.worldBuilder().createServer(properties)) {
            var first = server.connect();
            context.runOnClient(mc -> mc.player.connection.sendCommand("vtp seed " + SEED));
            context.waitFor(mc -> SeedProvider.getSeed().equals(OptionalLong.of(SEED)));
            var spawned = server.computeOnServer(mc -> spawn(mc, "librarian", null));
            UUID uuid = spawned.getUUID();
            step("moved by a proxy", () -> moved(server, uuid));
            step("commands", () -> commands(uuid));
            step("several worlds on one server", this::worlds);
            step("lost connection", () -> lost(server, uuid));
            if (context.computeOnClient(mc -> mc.level != null)) first.close();
            else context.setScreen(TitleScreen::new);
            try (var again = server.connect()) {
                step("state after the lost connection", () -> context.runOnClient(mc -> {
                    check(SeedProvider.getSeed().equals(OptionalLong.of(SEED)), "Seed was not restored");
                    check(VillagerHudRenderer.getTargets().size() == 2, "Last changes were lost: " + VillagerHudRenderer.getTargets());
                }));
            }
        }
    }
    private static VillagerData clientData(net.minecraft.client.Minecraft mc, UUID uuid) {
        if (mc.level != null) for (var entity : mc.level.entitiesForRendering())
            if (entity instanceof Villager villager && villager.getUUID().equals(uuid)) return villager.getVillagerData();
        return null;
    }
    private void select(UUID uuid) {
        context.waitFor(mc -> clientData(mc, uuid) != null && !clientData(mc, uuid).profession().is(VillagerProfession.NONE));
        context.runOnClient(mc -> VillagerTracker.updateAndSelect(uuid, clientData(mc, uuid)));
    }
    private static Object trades(UUID uuid) {
        return TradeDataLoader.getTradeSet(VillagerTracker.getData(uuid).orElseThrow().profession().value().getTrades(1)).orElseThrow();
    }
    /** A proxy sends the client through configuration again: a new JOIN without a DISCONNECT. */
    private void moved(TestDedicatedServerContext server, UUID uuid) {
        select(uuid);
        Object oldTrades = context.computeOnClient(mc -> trades(uuid));
        Object oldConnection = context.computeOnClient(mc -> {
            VillagerHudRenderer.addTarget(mending()); VtpPersistence.saveCurrentWorldState();
            return mc.getConnection();
        });
        server.runOnServer(mc -> ServerPlayNetworking.reconfigure(mc.getPlayerList().getPlayers().getFirst()));
        context.waitFor(mc -> mc.getConnection() != null && mc.getConnection() != oldConnection && mc.level != null && mc.player != null, 1200);
        context.waitTicks(5);
        select(uuid);
        context.runOnClient(mc -> {
            check(SeedProvider.getSeed().equals(OptionalLong.of(SEED)), "Seed was not restored");
            check(VillagerHudRenderer.getTargets().size() == 1, "Unsaved target was lost: " + VillagerHudRenderer.getTargets());
            check(trades(uuid) != oldTrades, "The previous server's trade registry is still in use");
        });
    }
    private static void command(net.minecraft.client.Minecraft mc, String command) { mc.player.connection.sendCommand(command); }
    private void commands(UUID uuid) {
        select(uuid);
        context.runOnClient(mc -> {
            var root = ClientCommands.getActiveDispatcher().getRoot().getChild("vtp");
            List<String> ambiguous = new ArrayList<>();
            root.findAmbiguities((parent, child, sibling, inputs) -> ambiguous.add(child.getName() + "/" + sibling.getName() + " " + inputs));
            check(ambiguous.isEmpty(), "Ambiguous commands: " + ambiguous);
            check(root.getChild("configure") == null && root.getChild("confirm") == null, "A removed command is back");
            var before = VillagerHudRenderer.getTargets();
            for (String wrong : List.of("other:mending 1", "minecraft:bad!name 1", ":: 1", "efficiency 6")) command(mc, "vtp target " + wrong);
            check(VillagerHudRenderer.getTargets().equals(before), "An unknown enchantment was accepted: " + VillagerHudRenderer.getTargets());
            command(mc, "vtp target minecraft:unbreaking 3 20");
            check(VillagerHudRenderer.getTargets().size() == before.size() + 1, "An enchantment with its namespace was refused");
            command(mc, "vtp target remove " + (before.size() + 1));
            check(VillagerHudRenderer.getTargets().equals(before), "Target was not removed");
            command(mc, "vtp target efficiency");
            check(VillagerHudRenderer.getTargets().size() == before.size() + 1 && VillagerHudRenderer.getTargets().getLast() instanceof net.manaz.vtp.prediction.EnchantmentTarget book
                    && book.minLevel() == 5 && book.maxPrice() == -1, "Not the highest level: " + VillagerHudRenderer.getTargets());
            command(mc, "vtp target remove " + (before.size() + 1));
            check(VillagerHudRenderer.getTargets().equals(before), "Target was not removed");
            command(mc, "vtp help");

            var pointed = mc.crosshairPickEntity;
            try {
                for (var entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(uuid)) mc.crosshairPickEntity = entity;
                command(mc, "vtp calibrate minecraft:bad!name 1; mending");
            } finally { mc.crosshairPickEntity = pointed; }
        });
        context.runOnClient(mc -> {
            var dispatcher = ClientCommands.getActiveDispatcher();
            var source = (net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource) mc.player.connection.getSuggestionsProvider();
            for (String typed : List.of("vtp target mend", "vtp calibrate fire_aspect 2; mend")) {
                var suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse(typed, source)).join().getList();
                check(suggestions.size() == 1 && suggestions.getFirst().getText().endsWith("mending"), "Wrong suggestions for " + typed + ": " + suggestions);
            }
        });
    }
    private void worlds() {
        context.runOnClient(mc -> {
            for (String name : ServerWorlds.names()) ServerWorlds.remove(name);
            check(ServerWorlds.selected().isEmpty(), "Started in world " + ServerWorlds.selected());
            var targets = VillagerHudRenderer.getTargets();
            command(mc, "vtp world use Sky Block");
            check(ServerWorlds.selected().equals("Sky Block") && !SeedProvider.hasSeed(), "A new world took over the seed");
            check(VillagerHudRenderer.getTargets().equals(targets), "A new world lost the targets");
            command(mc, "vtp seed 5");
            VillagerHudRenderer.clearTargets(); VtpPersistence.saveCurrentWorldState();
            command(mc, "vtp world main");
            check(SeedProvider.getSeed().equals(OptionalLong.of(SEED)) && VillagerHudRenderer.getTargets().equals(targets), "The main world was not restored");
            command(mc, "vtp world use sky block");
            check(ServerWorlds.selected().equals("Sky Block") && ServerWorlds.names().size() == 1, "Case made another world: " + ServerWorlds.names());
            check(SeedProvider.getSeed().equals(OptionalLong.of(5)) && VillagerHudRenderer.getTargets().isEmpty(), "The second world was not restored");
            command(mc, "vtp world remove Sky Block");
            check(ServerWorlds.names().size() == 1, "The world in use was removed");
            ServerWorlds.join();
            check(ServerWorlds.selected().equals("Sky Block"), "The last world was not remembered");

            var lan = net.minecraft.client.multiplayer.ServerData.Type.LAN;
            check(ServerWorlds.key(new net.minecraft.client.multiplayer.ServerData("Bob - Base", "192.168.0.2:50001", lan))
                    .equals(ServerWorlds.key(new net.minecraft.client.multiplayer.ServerData("Bob - Base", "192.168.0.2:61002", lan))), "A LAN world's port counts");
        });
        context.setScreen(VtpSettingsScreen::new);
        try {
            context.runOnClient(mc -> VtpAllTradesGameTest.open(mc, "Settings"));
            context.waitTicks(3);
            context.takeScreenshot("vtp-settings-multiplayer");
            context.runOnClient(mc -> {
                VtpUiGameTest.checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                VtpUiGameTest.click(ClientCompat.screen(mc), "World on this server");
                VtpUiGameTest.checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                var rows = VtpUiGameTest.list(ClientCompat.screen(mc), "This server's worlds").rows();
                check(rows.stream().map(VtpList.Entry::text).toList().equals(List.of("Main world", "Sky Block")) && rows.get(1).mark() == VtpList.Mark.SELECTED, "Wrong worlds: " + rows);
            });
            context.waitTicks(3);
            context.takeScreenshot("vtp-server-worlds");
            context.runOnClient(mc -> {
                VtpUiGameTest.list(ClientCompat.screen(mc), "This server's worlds").rows().getFirst().action().run();
                check(ServerWorlds.selected().isEmpty() && SeedProvider.getSeed().equals(OptionalLong.of(SEED)), "Choosing the main world did nothing");
                ServerWorlds.remove("Sky Block");
                check(ServerWorlds.names().isEmpty(), "World was not removed");
            });
        } finally { context.setScreen(() -> null); }
    }
    private void lost(TestDedicatedServerContext server, UUID uuid) {
        var seen = new AtomicReference<String>();
        // Registered after the mod's own listener, so it sees what that left behind.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> seen.compareAndSet(null,
                Thread.currentThread().getName() + (VillagerTracker.getLastVillagerUuid() == null ? " cleared" : " kept")));
        context.runOnClient(mc -> {
            VillagerHudRenderer.addTarget(new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("silk_touch")), 1));
            VtpPersistence.saveCurrentWorldState();
        });
        server.runOnServer(mc -> {
            try {
                var connection = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
                connection.setAccessible(true);
                var channel = net.minecraft.network.Connection.class.getDeclaredField("channel");
                channel.setAccessible(true);
                ((io.netty.channel.Channel) channel.get(connection.get(mc.getPlayerList().getPlayers().getFirst().connection))).close();
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        context.waitFor(mc -> mc.level == null, 1200);
        context.waitTicks(3);
        check(seen.get() != null && seen.get().endsWith(" kept"), "State was cleared on the network thread: " + seen.get());
        context.runOnClient(mc -> {
            check(!SeedProvider.hasSeed() && VillagerTracker.getLastVillagerUuid() == null, "State was not cleared after the lost connection");
            check(VillagerHudRenderer.getTargets().isEmpty(), "Targets leaked out of the session");
        });
        VillagerTradingPredictor.LOGGER.info("[VTP ROBUSTNESS TEST] disconnect seen on {}", seen.get());
    }
}
