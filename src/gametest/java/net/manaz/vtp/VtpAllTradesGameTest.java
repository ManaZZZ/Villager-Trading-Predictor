package net.manaz.vtp;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.*;
import net.manaz.vtp.compat.ClientCompat;
import net.manaz.vtp.gui.*;
import net.manaz.vtp.mixin.accessor.*;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.*;
import net.manaz.vtp.rng.RandomSequenceSimulator;
import net.manaz.vtp.trade.*;
import net.minecraft.client.input.*;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.RandomSequence;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import java.util.*;
import static net.manaz.vtp.VtpUiGameTest.*;

/** Every profession: exact simulation, tracking of single trades across tiers, and the screens that show them. */
public class VtpAllTradesGameTest implements FabricClientGameTest {
    private static final List<String> PROFESSIONS = List.of("armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman",
            "fletcher", "leatherworker", "librarian", "mason", "shepherd", "toolsmith", "weaponsmith");
    static final List<String> BIOMES = List.of("desert", "jungle", "plains", "savanna", "snow", "swamp", "taiga");
    /** Where the villagers made by {@link #create} come from. */
    private static String biome = "plains";
    private static final MouseButtonInfo LEFT = new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static ResourceKey<VillagerProfession> key(String id) {
        return ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.withDefaultNamespace(id));
    }
    @SuppressWarnings("unchecked")
    private static Villager create(MinecraftServer mc, String profession) {
        var villager = new Villager((EntityType<? extends Villager>) BuiltInRegistries.ENTITY_TYPE.getValue(
                Identifier.withDefaultNamespace("villager")), mc.overworld());
        villager.setNoAi(true); villager.setPos(0.5, -60, 1.5);
        villager.setYRot(180); villager.setYBodyRot(180); villager.setYHeadRot(180);
        villager.setVillagerData(villager.getVillagerData().withProfession(
                mc.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key(profession)))
                .withType(mc.registryAccess().lookupOrThrow(Registries.VILLAGER_TYPE).getOrThrow(
                        ResourceKey.create(Registries.VILLAGER_TYPE, Identifier.withDefaultNamespace(biome)))));
        return villager;
    }
    private static void level(Villager villager, int tier) {
        try {
            var update = Villager.class.getDeclaredMethod("updateTrades", ServerLevel.class);
            update.setAccessible(true);
            villager.getOffers();
            while (villager.getVillagerData().level() < tier) {
                villager.setVillagerData(villager.getVillagerData().withLevel(villager.getVillagerData().level() + 1));
                update.invoke(villager, (ServerLevel) villager.level());
            }
            villager.setVillagerXp(new int[]{0, 0, 10, 70, 150, 250}[tier]);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private ClientGameTestContext context;
    private TestSingleplayerContext world;
    private UUID shown;
    /** Puts one villager in front of the player and waits for its live sequences. */
    private void show(String profession, int tier) {
        UUID old = shown;
        var spawned = world.getServer().computeOnServer(mc -> {
            if (old != null) mc.overworld().getEntity(old).discard();
            var villager = create(mc, profession);
            mc.overworld().addFreshEntity(villager);
            if (tier > 0) level(villager, tier);
            return villager;
        });
        shown = spawned.getUUID();
        var uuid = shown;
        context.waitTicks(4);
        context.runOnClient(mc -> VillagerTracker.updateAndSelect(uuid, spawned.getVillagerData()));
        context.waitFor(mc -> SingleplayerSequences.ready(uuid) && HudView.current() != null && uuid.equals(HudView.current().uuid())
                && (tier == 0 || VillagerTracker.getCurrentOffers(uuid).isPresent()));
        context.waitTicks(12);
    }
    private static List<List<TradeSimulator.SimulatedOffer>> future(net.minecraft.client.Minecraft mc, int tier, int count) {
        return PredictionEngine.getForecastRounds(mc.getSingleplayerServer().overworld().getSeed(),
                VillagerTracker.getLastVillagerData().orElseThrow(), tier, count);
    }
    /** A trade that first appears at the given position, so the expected wording is known. */
    private static ItemTarget pick(net.minecraft.client.Minecraft mc, String profession, int tier, int index) {
        var rounds = future(mc, tier, 60);
        for (var offer : rounds.get(index)) {
            var target = ItemTarget.of("minecraft:" + profession, tier, offer.offer());
            if (rounds.subList(0, index).stream().flatMap(List::stream).noneMatch(target::matches)) return target;
        }
        throw new AssertionError("No new " + profession + " trade at position " + index);
    }
    /** The trade that takes longest to appear. */
    private static ItemTarget pickLast(net.minecraft.client.Minecraft mc, String profession, int tier) {
        var seen = new LinkedHashSet<ItemTarget>();
        for (var round : future(mc, tier, 60)) for (var offer : round) seen.add(ItemTarget.of("minecraft:" + profession, tier, offer.offer()));
        return seen.getLast();
    }
    private static void clickRow(net.minecraft.client.Minecraft mc, VtpList list, int index) {
        list.reveal(index);
        double y = list.getY() + (index - list.offset()) * list.rowHeight() + 8;
        ClientCompat.screen(mc).mouseClicked(new MouseButtonEvent(list.getX() + 100, y, LEFT), false);
        ClientCompat.screen(mc).mouseReleased(new MouseButtonEvent(list.getX() + 100, y, LEFT));
    }
    /** Selects a tab or tier unless it already is, since the screen reopens where it was left. */
    static void open(net.minecraft.client.Minecraft mc, String label) {
        if (ClientCompat.screen(mc).children().stream().anyMatch(e -> e instanceof net.minecraft.client.gui.components.Button b
                && b.active && b.getMessage().getString().equals(label))) click(ClientCompat.screen(mc), label);
    }
    private void shot(String name) { context.waitTicks(8); context.takeScreenshot(name); }
    private void screenSize(int w, int h, int scale) {
        context.runOnClient(mc -> { mc.getWindow().setWindowed(w, h); mc.options.guiScale().set(scale); mc.resizeGui(); });
        context.waitTicks(6);
    }

    @Override public void runTest(ClientGameTestContext context) {
        this.context = context;
        try (var world = context.worldBuilder().create()) {
            this.world = world;
            parity();
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("tp @a 0.5 -60 -1.6 0 8");
            context.runOnClient(mc -> {
                VillagerHudRenderer.setEnabled(true); VillagerHudRenderer.setShowLevels(true); VillagerHudRenderer.setAllTrades(false);
                VillagerHudRenderer.clearTargets(); HudVisibility.configure(HudVisibility.Mode.NEVER, 10, 16);
                HudSize.set(100); VtpAccent.set(VtpAccent.DEFAULT);
            });
            screenSize(1280, 720, 2);
            masons();
            screens();
            others();
            picker();
            favorites();
            help();
            context.runOnClient(mc -> VillagerTradingPredictor.LOGGER.info("[VTP ALL TRADES TEST] PASS"));
        }
    }

    private void masons() {
        show("mason", 1);
        var target = context.computeOnClient(mc -> pick(mc, "mason", 4, 2));
        context.runOnClient(mc -> VillagerHudRenderer.setTarget(target));
        context.waitTicks(4);
        context.runOnClient(mc -> {
            var view = HudView.current();
            check(view.found() && view.result().equals("3rd mason to reach IV"), "Wrong tier result: " + view.result());
            check(view.trades().size() == 2 && view.trades().stream().allMatch(r -> r.label().equals("Current")), "A fixed Novice pool still lists rerolls");
            check(view.levels().size() == 8, "Mason level preview must list two trades per tier");
        });
        shot("all-1-hud-mason-novice");
        // The server levels real masons: the first two must miss and the third must get it.
        for (int i = 0; i < 3; i++) {
            int index = i;
            boolean got = world.getServer().computeOnServer(mc -> {
                var mason = create(mc, "mason"); level(mason, 4);
                return ObservedOffer.copyOf(mason.getOffers()).stream().anyMatch(target::matches);
            });
            check(got == (index == 2), "Mason " + (index + 1) + " did not match the prediction");
            context.waitTicks(12);
            if (index < 2) context.runOnClient(mc -> check(HudView.current().result().equals(index == 0 ? "2nd mason to reach IV" : "Next mason to reach IV"),
                    "Count did not follow the server: " + HudView.current().result()));
        }
        show("mason", 3);
        context.runOnClient(mc -> {
            VillagerHudRenderer.setTarget(pick(mc, "mason", 4, 0));
            // Lasting data: a trade target, and every observed trade of a tier.
            long seed = mc.getSingleplayerServer().overworld().getSeed();
            var before = VillagerHudRenderer.getTargets();
            var trades = VillagerTracker.getVillagerSavedStates().get(shown).levelTrades();
            VtpPersistence.save(seed); VtpPersistence.flush(); VtpPersistence.load(seed);
            check(VillagerHudRenderer.getTargets().equals(before), "Trade target lost on save/reload");
            check(VillagerTracker.getVillagerSavedStates().get(shown).levelTrades().equals(trades), "Observed trades lost on save/reload");
        });
        show("mason", 3);
        context.runOnClient(mc -> {
            check(HudView.current().trades().size() == 6, "A Journeyman mason must list its six trades");
            check(HudView.current().result().equals("Next mason to reach IV"), "Locked villager lost its higher-tier target");
        });
        shot("all-2-hud-mason-journeyman");
    }

    private void screens() {
        show("mason", 1);
        context.runOnClient(mc -> VillagerHudRenderer.setTarget(new EnchantmentTarget(
                ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("mending")), 1, 10)));
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { click(ClientCompat.screen(mc), "Trades"); click(ClientCompat.screen(mc), "Expert"); });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            var list = list(ClientCompat.screen(mc), "Available trades");
            check(list.size() == 33, "Mason Expert must list 33 trades, not " + list.size());
            clickRow(mc, list, 2); clickRow(mc, list, 5); clickRow(mc, list, 7); clickRow(mc, list, 5);
            check(VillagerHudRenderer.getTargets().size() == 3, "Clicking a trade twice must untrack it");
            list.offset(0);
        });
        double[] cursor = context.computeOnClient(mc -> {
            var list = list(ClientCompat.screen(mc), "Available trades");
            return new double[]{(list.getX() + 130) * 2, (list.getY() + 4 * 18 + 8) * 2};
        });
        context.getInput().setCursorPos(cursor[0], cursor[1]);
        shot("all-3-trades-tab-mason-expert");
        context.getInput().setCursorPos(2, 2);
        context.runOnClient(mc -> click(ClientCompat.screen(mc), "Targets"));
        shot("all-4-targets-tab");
        context.runOnClient(mc -> { click(ClientCompat.screen(mc), "Sequence"); click(ClientCompat.screen(mc), "Expert"); });
        shot("all-5-sequence-mason-expert");
        context.setScreen(() -> null);
        show("toolsmith", 1);
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { click(ClientCompat.screen(mc), "Trades"); });
        shot("all-6-trades-tab-toolsmith");
        context.setScreen(() -> null);
        shot("all-7-hud-toolsmith");
    }

    private void others() {
        show("farmer", 1);
        context.runOnClient(mc -> VillagerHudRenderer.setTargets(List.of(pickLast(mc, "farmer", 1))));
        shot("all-8-hud-farmer");
        context.runOnClient(mc -> check(HudView.current().result().matches("\\d+ rerolls?") || HudView.current().result().equals("Available"),
                "Novice trades must count rerolls: " + HudView.current().result()));
        context.runOnClient(mc -> VillagerHudRenderer.setTarget(new ItemTarget("minecraft:farmer", 2, "minecraft:pumpkin", "minecraft:air", "minecraft:emerald")));
        shot("all-15-hud-farmer-pumpkin");
        context.runOnClient(mc -> check(HudView.current().target().equals("Sell Pumpkin") && HudView.current().result().endsWith("farmer to reach II"),
                "Pumpkin target: " + HudView.current().result()));
        show("librarian", 1);
        context.runOnClient(mc -> {
            check(!HudView.current().tracking(), "A farmer trade is shown as a librarian target");
            check(HudView.current().trades().size() == 4, "Librarians must still default to books");
            VillagerHudRenderer.setTarget(new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("mending")), 1));
        });
        shot("all-9-hud-librarian-books");
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> {
            click(ClientCompat.screen(mc), "Settings"); click(ClientCompat.screen(mc), "HUD settings");
            click(ClientCompat.screen(mc), "Librarian trades: BOOKS");
        });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            check(HudView.current().trades().size() == 6, "The preview did not switch to all trades");
            check(!VillagerHudRenderer.isAllTrades(), "The preview changed the saved option");
            checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
        shot("all-10-hud-settings");
        context.runOnClient(mc -> click(ClientCompat.screen(mc), "Cancel"));
        context.waitTicks(2);
        context.runOnClient(mc -> {
            check(HudView.current().trades().size() == 4, "Cancel kept the previewed trades");
            click(ClientCompat.screen(mc), "HUD settings"); click(ClientCompat.screen(mc), "Librarian trades: BOOKS"); click(ClientCompat.screen(mc), "Apply");
            VtpPersistence.flush(); VillagerHudRenderer.setAllTrades(false); VtpPersistence.loadGlobalSettings();
            check(VillagerHudRenderer.isAllTrades(), "The trades option was not saved");
            click(ClientCompat.screen(mc), "Done");
        });
        shot("all-11-hud-librarian-all");
        gear();
        show("leatherworker", 1);
        context.runOnClient(mc -> check(HudView.current().levels().size() >= 8 && HudView.current().trades().size() == 6 && HudView.current().warning().isEmpty(),
                "Leatherworker forecasts are missing"));
        shot("all-12-hud-leatherworker");
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Novice"); });
        shot("all-21-sequence-leatherworker");
        context.setScreen(() -> null);
        biome = "savanna";
        show("cartographer", 1);
        var banner = new ItemTarget("minecraft:cartographer", 4, "minecraft:emerald", "minecraft:air", "minecraft:magenta_banner");
        context.runOnClient(mc -> VillagerHudRenderer.setTarget(banner));
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Expert"); });
        context.waitTicks(2);
        context.runOnClient(mc -> check(HudView.current().result().endsWith("cartographer to reach IV"), "Savanna banner: " + HudView.current().result()));
        shot("all-22-sequence-cartographer");
        context.runOnClient(mc -> { open(mc, "Trades"); open(mc, "Expert"); });
        shot("all-23-trades-cartographer");
        context.setScreen(() -> null);
        context.runOnClient(mc -> VillagerHudRenderer.setTarget(new ItemTarget("minecraft:cartographer", 4, "minecraft:emerald", "minecraft:air", "minecraft:black_banner")));
        context.waitTicks(4);
        context.runOnClient(mc -> check(HudView.current().result().equals("Other biomes only"), "Swamp banner at a savanna villager: " + HudView.current().result()));
        shot("all-24-hud-cartographer");
        show("fisherman", 1);
        context.runOnClient(mc -> {
            check(PredictionEngine.alwaysOffersAll(VillagerTracker.getLastVillagerData().orElseThrow(), 5), "A savanna fisherman always has its two Master trades");
            VillagerHudRenderer.clearTargets();
        });
        biome = "plains";
        show("fletcher", 1);
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Master"); });
        shot("all-25-sequence-fletcher");
        context.setScreen(() -> null);
        show("farmer", 4);
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Expert"); });
        shot("all-26-sequence-farmer-stew");
        context.setScreen(() -> null);
        screenSize(640, 480, 2);
        show("farmer", 1);
        shot("all-13-hud-farmer-minimum");
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> click(ClientCompat.screen(mc), "Trades"));
        shot("all-14-trades-tab-minimum");
        context.setScreen(() -> null);
        context.runOnClient(mc -> { VillagerHudRenderer.setAllTrades(false); VillagerHudRenderer.clearTargets(); VtpPersistence.saveGlobalSettings(); });
    }

    private static net.minecraft.client.gui.components.AbstractWidget pickerIcon(net.minecraft.client.Minecraft mc) {
        return ClientCompat.screen(mc).children().stream().filter(e -> e instanceof net.minecraft.client.gui.components.AbstractWidget w
                && w.getMessage().getString().startsWith("Villager: ")).map(e -> (net.minecraft.client.gui.components.AbstractWidget) e).findFirst().orElseThrow();
    }
    private static void checkPicked(net.minecraft.client.Minecraft mc, String name) {
        String actual = pickerIcon(mc).getMessage().getString();
        check(actual.equals("Villager: " + name), "Expected " + name + " but the picker says " + actual);
    }
    /** Real mouse input, in GUI pixels relative to the picker's icon. */
    private void moveToPicker(int dx, int dy) {
        double[] at = context.computeOnClient(mc -> new double[]{(pickerIcon(mc).getX() + dx) * mc.getWindow().getGuiScale(),
                (pickerIcon(mc).getY() + dy) * mc.getWindow().getGuiScale()});
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(8);
    }
    private void pickRow(int row, int dx, int menuTop) {
        moveToPicker(13, 11);
        moveToPicker(dx, menuTop + 4 + row * 18 + 9);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
    }
    /** A picked profession needs no villager of its own; Auto goes back to the tracked one. */
    private void picker() {
        int auto = 0, toolsmith = 1 + PROFESSIONS.indexOf("toolsmith"), librarian = 1 + PROFESSIONS.indexOf("librarian"), weaponsmith = PROFESSIONS.size();
        screenSize(1280, 720, 2);
        show("mason", 1);
        var mending = new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("mending")), 1);
        context.runOnClient(mc -> VillagerHudRenderer.setTargets(List.of(pick(mc, "mason", 4, 2), mending)));
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> {
            open(mc, "Targets");
            checkPicked(mc, "Auto");
            check(list(ClientCompat.screen(mc), "Saved targets").size() == 2, "Auto must show the mason's target and mention the other one");
            check(list(ClientCompat.screen(mc), "Trackable trades").size() > 40, "Auto must offer the mason's trades");
            open(mc, "Trades");
            var professions = list(ClientCompat.screen(mc), "Professions");
            check(professions.size() == 13 && professions.getHeight() >= 13 * professions.rowHeight(), "The professions do not fit without scrolling");
            open(mc, "Sequence"); open(mc, "Journeyman");
        });
        moveToPicker(13, 11);
        shot("picker-1-open");
        pickRow(weaponsmith, 0, 0);
        context.runOnClient(mc -> checkPicked(mc, "Weaponsmith"));
        pickRow(toolsmith, 0, 0);
        shot("picker-2-toolsmith-sequence");
        // At this size the menu starts 6 pixels from the window and is 140 wide, so it reaches past the icon.
        int edge = context.computeOnClient(mc -> 6 + 140 - pickerIcon(mc).getX());
        // Slipping just past the edge keeps the menu open; a row away from the icon can only be chosen while it is.
        moveToPicker(13, 11); moveToPicker(edge + 2, 60); moveToPicker(0, 4 + weaponsmith * 18 + 9);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
        context.runOnClient(mc -> checkPicked(mc, "Weaponsmith"));
        moveToPicker(13, 11); moveToPicker(edge + 6, 60); moveToPicker(0, 4 + librarian * 18 + 9);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(8);
        context.runOnClient(mc -> checkPicked(mc, "Weaponsmith"));
        pickRow(toolsmith, 0, 0);
        // The menu opens under the cursor, so a click meant for the icon must not pick Auto.
        context.getInput().setCursorPos(2, 2); context.waitTicks(8);
        moveToPicker(13, 11);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().setCursorPos(2, 2); context.waitTicks(8);
        var predicted = context.computeOnClient(mc -> {
            checkPicked(mc, "Toolsmith");
            check(HudView.current().profession().equals("minecraft:mason"), "The picker changed the HUD's villager");
            check(list(ClientCompat.screen(mc), "Trade sequence").size() >= 50, "A picked profession lists no sequence");
            checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            return PredictionEngine.getForecastRounds(mc.getSingleplayerServer().overworld().getSeed(), mc.level.registryAccess()
                    .lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key("toolsmith")), 3, 4).stream().map(TradeSimulator::fingerprint).toList();
        });
        var actual = world.getServer().computeOnServer(mc -> {
            var rounds = new ArrayList<List<ObservedOffer>>();
            for (int i = 0; i < 4; i++) {
                var villager = create(mc, "toolsmith"); level(villager, 2);
                int before = villager.getOffers().size();
                level(villager, 3);
                rounds.add(ObservedOffer.copyOf(villager.getOffers().subList(before, villager.getOffers().size())));
            }
            return rounds;
        });
        check(predicted.size() == 4 && predicted.equals(actual), "Picked toolsmith: predicted " + predicted + " but got " + actual);
        context.waitTicks(12);
        context.runOnClient(mc -> check(!PredictionEngine.getForecastRounds(mc.getSingleplayerServer().overworld().getSeed(), mc.level.registryAccess()
                .lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key("toolsmith")), 3, 1).stream().map(TradeSimulator::fingerprint).toList()
                .equals(predicted.subList(0, 1)), "The picked sequence did not follow the server"));
        context.runOnClient(mc -> {
            open(mc, "Targets");
            check(list(ClientCompat.screen(mc), "Saved targets").size() == 1, "A toolsmith must only mention the other targets");
            clickRow(mc, list(ClientCompat.screen(mc), "Trackable trades"), 3);
            check(VillagerHudRenderer.getTargets().size() == 3 && VillagerHudRenderer.getTargets().getLast() instanceof ItemTarget item
                    && item.profession().equals("minecraft:toolsmith"), "Clicking a toolsmith trade did not track it");
            check(list(ClientCompat.screen(mc), "Saved targets").size() == 2, "The new target is not listed");
        });
        shot("picker-3-toolsmith-targets");
        pickRow(librarian, 0, 0);
        context.runOnClient(mc -> {
            checkPicked(mc, "Librarian");
            check(list(ClientCompat.screen(mc), "Enchantments").size() > 30, "Librarians are targeted by enchantment");
            check(list(ClientCompat.screen(mc), "Saved targets").size() == 2, "Only Mending is a librarian target");
        });
        pickRow(auto, 0, 0);
        context.runOnClient(mc -> {
            checkPicked(mc, "Auto");
            open(mc, "Sequence"); open(mc, "Expert");
            check(list(ClientCompat.screen(mc), "Trade sequence").size() == 100, "Auto must list the mason again");
        });
        // The tracked mason dies; its profession can still be predicted.
        var gone = shown;
        shown = null;
        world.getServer().runOnServer(mc -> mc.overworld().getEntity(gone).discard());
        context.waitFor(mc -> !SingleplayerSequences.ready(gone));
        pickRow(1 + PROFESSIONS.indexOf("mason"), 0, 0);
        context.runOnClient(mc -> {
            checkPicked(mc, "Mason");
            check(list(ClientCompat.screen(mc), "Trade sequence").size() == 100, "A mason that is gone took its profession's forecast along");
        });
        pickRow(auto, 0, 0);
        context.runOnClient(mc -> click(ClientCompat.screen(mc), "Done"));
        // Too narrow for a place beside the panels: the menu drops from the tab strip.
        screenSize(1280, 720, 3);
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Targets"); checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); });
        pickRow(2, 60, 22);
        context.runOnClient(mc -> checkPicked(mc, "Butcher"));
        shot("picker-4-narrow");
        pickRow(auto, 60, 22);
        context.getInput().setCursorPos(2, 2);
        context.runOnClient(mc -> { checkPicked(mc, "Auto"); click(ClientCompat.screen(mc), "Done"); VillagerHudRenderer.clearTargets(); });
        screenSize(1280, 720, 2);
    }

    private static void clickStar(net.minecraft.client.Minecraft mc, VtpList list, int row) {
        list.reveal(row);
        double x = list.getX() + 9, y = list.getY() + (row - list.offset()) * list.rowHeight() + 8;
        ClientCompat.screen(mc).mouseClicked(new MouseButtonEvent(x, y, LEFT), false);
        ClientCompat.screen(mc).mouseReleased(new MouseButtonEvent(x, y, LEFT));
    }
    private static int row(VtpList list, String text) {
        for (int i = 0; i < list.size(); i++) if (list.rows().get(i).text().equals(text)) return i;
        throw new AssertionError("No row " + text);
    }
    private static void checkFavorites(VtpList list, String... labels) {
        check(list.rows().stream().filter(VtpList.Entry::starred).map(VtpList.Entry::text).toList().equals(List.of(labels)), "Wrong favorites: "
                + list.rows().stream().filter(VtpList.Entry::starred).map(VtpList.Entry::text).toList() + " instead of " + List.of(labels));
        for (int i = 0; i < labels.length; i++) check(list.rows().get(i).starred(), "Favorites are not on top");
        check(list.rows().get(labels.length).group() == labels.length > 0, "Nothing separates the favorites");
    }
    /** Stars bring enchantments and trades to the top of the list they are chosen from, in every world. */
    private static void rightClickRow(net.minecraft.client.Minecraft mc, VtpList list, int row, int dx) {
        var info = new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT, 0);
        var at = new net.minecraft.client.input.MouseButtonEvent(list.getX() + dx, list.getY() + (row - list.offset()) * list.rowHeight() + 8, info);
        ClientCompat.screen(mc).mouseClicked(at, false); ClientCompat.screen(mc).mouseReleased(at);
    }
    private void favorites() {
        show("mason", 1);
        context.runOnClient(mc -> { Favorites.set(List.of()); VillagerHudRenderer.clearTargets(); });
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> open(mc, "Targets"));
        pickAway(1 + PROFESSIONS.indexOf("librarian"));
        int count = context.computeOnClient(mc -> {
            check(new EnchantmentTarget(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace("bane_of_arthropods")), 1).label()
                    .equals("Bane of Arthropods 1"), "Targets do not use the game's enchantment names");
            var list = list(ClientCompat.screen(mc), "Enchantments");
            int size = list.size();
            checkFavorites(list);
            clickStar(mc, list, row(list, "Unbreaking"));
            check(list.offset() == 0, "The new favorite is out of view");
            checkFavorites(list, "Unbreaking 3");
            // With the keyboard, and in alphabetical order.
            list.keyPressed(GuiTestCompat.key(com.mojang.blaze3d.platform.InputConstants.KEY_HOME));
            for (int i = row(list, "Efficiency"); i > 0; i--) list.keyPressed(GuiTestCompat.key(com.mojang.blaze3d.platform.InputConstants.KEY_DOWN));
            list.keyPressed(GuiTestCompat.key(com.mojang.blaze3d.platform.InputConstants.KEY_F));
            checkFavorites(list, "Efficiency 5", "Unbreaking 3");
            check(list.size() == size, "A favorite is listed twice");
            check(VillagerHudRenderer.getTargets().isEmpty(), "A star added a target");
            return size;
        });
        context.getInput().setCursorPos(2, 2);
        shot("favorites-1-librarian");
        context.runOnClient(mc -> {
            // A favorite brings its level along; a star takes the level that is chosen.
            clickRow(mc, list(ClientCompat.screen(mc), "Enchantments"), 0);
            click(ClientCompat.screen(mc), "Add target");
            check(VillagerHudRenderer.getTargets().getFirst().label().equals("Efficiency 5"), "The favorite's level was ignored");
            clickRow(mc, list(ClientCompat.screen(mc), "Enchantments"), row(list(ClientCompat.screen(mc), "Enchantments"), "Sharpness"));
            click(ClientCompat.screen(mc), VillagerHudRenderer.fmtLvl(4));
            var list = list(ClientCompat.screen(mc), "Enchantments");
            clickStar(mc, list, row(list, "Sharpness"));
            checkFavorites(list, "Efficiency 5", "Sharpness 4", "Unbreaking 3");
            check(list.offset() == 0, "Starring a row further down did not show the favorites");
            clickStar(mc, list, 1);
            checkFavorites(list, "Efficiency 5", "Unbreaking 3");
            rightClickRow(mc, list, 1, 60);
            checkFavorites(list, "Efficiency 5");
            rightClickRow(mc, list, 3, 60);
            checkFavorites(list, "Efficiency 5");
            clickStar(mc, list, row(list, "Unbreaking"));
            checkFavorites(list, "Efficiency 5", "Unbreaking 3");
            rightClickRow(mc, list(ClientCompat.screen(mc), "Saved targets"), 0, 60);
            check(VillagerHudRenderer.getTargets().isEmpty(), "Right click did not remove the target");
            clickRow(mc, list, 0); click(ClientCompat.screen(mc), "Add target");
            clickRow(mc, list, row(list, "Sharpness"));
            check(list.size() == count && list.rows().stream().anyMatch(e -> e.text().equals("Sharpness")), "Sharpness did not return to the list");
        });
        context.getInput().setCursorPos(2, 2);
        shot("favorites-2-composer");
        pickAway(1 + PROFESSIONS.indexOf("mason"));
        context.runOnClient(mc -> {
            var list = list(ClientCompat.screen(mc), "Trackable trades");
            checkFavorites(list);
            clickStar(mc, list, row(list, "Lime Terracotta"));
            checkFavorites(list, "Lime Terracotta");
            check(VillagerHudRenderer.getTargets().size() == 1, "A star tracked the trade");
            clickRow(mc, list, 0);
            check(VillagerHudRenderer.getTargets().size() == 2, "A favorite trade cannot be tracked");
            checkFavorites(list, "Lime Terracotta");
            // On a trade that is both, the row stops tracking and the star only removes the favorite.
            rightClickRow(mc, list, 0, 60);
            check(VillagerHudRenderer.getTargets().size() == 1, "Right click did not stop tracking");
            checkFavorites(list, "Lime Terracotta");
            rightClickRow(mc, list, 0, 60);
            checkFavorites(list);
            clickStar(mc, list, row(list, "Lime Terracotta")); clickRow(mc, list, 0);
            rightClickRow(mc, list, 0, 8);
            checkFavorites(list);
            check(VillagerHudRenderer.getTargets().size() == 2, "Right click on a star stopped tracking");
            clickStar(mc, list, row(list, "Lime Terracotta"));
        });
        context.getInput().setCursorPos(2, 2);
        shot("favorites-3-mason");
        pickAway(1 + PROFESSIONS.indexOf("farmer"));
        context.runOnClient(mc -> {
            checkFavorites(list(ClientCompat.screen(mc), "Trackable trades"));
            // Another world resets everything but the favorites, and a restart reads them from their file.
            var before = Favorites.all();
            check(before.size() == 3, "Favorites are incomplete: " + before);
            VtpPersistence.load(987654321L);
            check(VillagerHudRenderer.getTargets().isEmpty() && Favorites.all().equals(before), "Favorites did not carry over to another world");
            VtpPersistence.flush(); Favorites.set(List.of()); VtpPersistence.loadFavorites();
            check(Favorites.all().equals(before), "Favorites lost after a restart");
            VtpPersistence.load(mc.getSingleplayerServer().overworld().getSeed());
        });
        // Beside the icon: clicks on its own spot are ignored until the cursor has left it.
        pickRow(0, -40, 0);
        context.runOnClient(mc -> {
            checkPicked(mc, "Auto");
            click(ClientCompat.screen(mc), "Done"); VillagerHudRenderer.clearTargets();
            Favorites.set(List.of()); VtpPersistence.saveFavorites();
        });
    }
    /** The menu stays open under the cursor and covers the stars, as it would for a player. */
    private void pickAway(int row) {
        pickRow(row, 0, 0);
        context.getInput().setCursorPos(2, 2); context.waitTicks(8);
    }
    /** The note about rerolls is on every page, at every size. */
    private void help() {
        for (int[] size : new int[][]{{1280, 720, 2}, {1280, 720, 3}, {640, 480, 2}}) {
            screenSize(size[0], size[1], size[2]);
            context.setScreen(VtpSettingsScreen::new);
            for (String tab : List.of("Targets", "Sequence", "Trades", "Settings")) {
                double[] at = context.computeOnClient(mc -> {
                    open(mc, tab);
                    checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                    var help = ClientCompat.screen(mc).children().stream().filter(e -> e instanceof net.minecraft.client.gui.components.AbstractWidget w
                            && w.getMessage().getString().equals("How rerolls work")).map(e -> (net.minecraft.client.gui.components.AbstractWidget) e).findFirst().orElseThrow();
                    return new double[]{(help.getX() + 10) * size[2], (help.getY() + 10) * size[2]};
                });
                context.getInput().setCursorPos(at[0], at[1]);
                if (tab.equals("Sequence")) shot("help-" + size[0] + "-scale-" + size[2]);
            }
            double[] row = context.computeOnClient(mc -> {
                var levels = ClientCompat.screen(mc).children().stream().filter(e -> e instanceof VtpButton b && b.getMessage().getString().startsWith("Levels: "))
                        .map(e -> (VtpButton) e).findFirst().orElseThrow();
                return new double[]{(levels.getX() + 2) * size[2], (levels.getY() + 10) * size[2]};
            });
            context.getInput().setCursorPos(row[0], row[1]);
            shot("settings-row-" + size[0] + "-scale-" + size[2]);
            context.getInput().setCursorPos(2, 2);
            context.setScreen(() -> null);
        }
        screenSize(1280, 720, 2);
    }

    /** The gear, enchantments and price a forecast promises must be what the next villagers on the server really get. */
    private void gear() {
        for (String[] job : new String[][]{{"weaponsmith", "1"}, {"toolsmith", "3"}, {"armorer", "4"}, {"armorer", "5"}, {"toolsmith", "5"}, {"fisherman", "3"}, {"fletcher", "4"},
                {"leatherworker", "1"}, {"leatherworker", "2"}, {"leatherworker", "4"}, {"farmer", "4"}, {"fletcher", "5"}, {"cartographer", "3"}, {"cartographer", "5"},
                {"cartographer", "4", "savanna"}, {"fisherman", "5", "taiga"}, {"cartographer", "2", "desert"}}) {
            int tier = Integer.parseInt(job[1]);
            biome = job.length > 2 ? job[2] : "plains";
            show(job[0], 1);
            var predicted = context.computeOnClient(mc -> future(mc, tier, 4).stream().map(TradeSimulator::fingerprint).toList());
            var actual = world.getServer().computeOnServer(mc -> {
                var rounds = new ArrayList<List<ObservedOffer>>();
                for (int i = 0; i < 4; i++) {
                    var villager = create(mc, job[0]);
                    if (tier > 1) level(villager, tier - 1);
                    int before = villager.getOffers().size();
                    if (tier > 1) level(villager, tier); else before = 0;
                    rounds.add(ObservedOffer.copyOf(villager.getOffers().subList(before, villager.getOffers().size())));
                }
                return rounds;
            });
            check(predicted.equals(actual), job[0] + " " + tier + ": predicted " + predicted + " but got " + actual);
        }
        biome = "plains";
        show("weaponsmith", 1);
        context.runOnClient(mc -> {
            VillagerHudRenderer.setTarget(new ItemTarget("minecraft:weaponsmith", 1, "minecraft:emerald", "minecraft:air", "minecraft:iron_sword"));
            long start = System.nanoTime();
            PredictionEngine.clearCache();
            check(future(mc, 1, 500).size() == 500, "Weaponsmith forecast is too short");
            String three = "Fire Aspect 1, Sharpness 2, Unbreaking 2";
            check(net.manaz.vtp.gui.VtpUi.fitEnchantments(mc.font, three, 400).equals(three), "Enchantments shortened without need");
            for (int width = 60; width < mc.font.width(three); width++) {
                String fitted = net.manaz.vtp.gui.VtpUi.fitEnchantments(mc.font, three, width);
                check(mc.font.width(fitted) <= width && fitted.matches(".* \\+[12]"), "Bad shortened enchantments at " + width + ": " + fitted);
            }
            VillagerTradingPredictor.LOGGER.info("[VTP ALL TRADES TEST] 500 weaponsmith rounds took {} ms", (System.nanoTime() - start) / 1_000_000);
        });
        context.waitTicks(4);
        context.runOnClient(mc -> {
            var view = HudView.current();
            check(view.warning().isEmpty() && view.trades().stream().anyMatch(r -> r.label().equals("+2")), "Weaponsmith rerolls are missing");
        });
        shot("all-16-hud-weaponsmith");
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Novice"); });
        context.waitTicks(2);
        context.runOnClient(mc -> check(list(ClientCompat.screen(mc), "Trade sequence").size() > 90, "Weaponsmith sequence does not list later rounds"));
        shot("all-17-sequence-weaponsmith");
        context.runOnClient(mc -> { open(mc, "Trades"); open(mc, "All levels"); });
        shot("all-18-trades-weaponsmith");
        context.setScreen(() -> null);
        show("toolsmith", 3);
        shot("all-19-hud-toolsmith-journeyman");
        show("mason", 1);
        context.setScreen(VtpSettingsScreen::new);
        context.runOnClient(mc -> { open(mc, "Sequence"); open(mc, "Novice"); });
        shot("all-20-sequence-fixed");
        context.setScreen(() -> null);
    }

    static TradeSet set(MinecraftServer mc, String profession, int tier) {
        return mc.registryAccess().lookupOrThrow(Registries.TRADE_SET).getValueOrThrow(mc.registryAccess()
                .lookupOrThrow(Registries.VILLAGER_PROFESSION).getOrThrow(key(profession)).value().getTrades(tier));
    }
    /** Runs vanilla's own generator next to the simulation. Returns how many offers carried anything rolled or looked up. */
    static int compare(MinecraftServer mc, TradeSet set, String name, String from, long seed, int rounds) { try {
        biome = from;
        var villager = create(mc, "mason");
        biome = "plains";
        var method = AbstractVillager.class.getDeclaredMethod("addOffersFromItemListingsWithoutDuplicates",
                LootContext.class, MerchantOffers.class, HolderSet.class, int.class);
        method.setAccessible(true);
        var refused = TradeSimulator.refused(set, "minecraft:" + from, SingleplayerSequences.possibleStructures(mc.overworld())::contains);
        var nativeRng = new RandomSequence(seed, set.randomSequence().orElseThrow()).random();
        var simulated = RandomSequenceSimulator.createForSequence(seed, set.randomSequence().orElseThrow().toString());
        var params = new LootParams.Builder(mc.overworld()).withParameter(LootContextParams.THIS_ENTITY, villager)
                .withParameter(LootContextParams.ORIGIN, villager.position())
                .withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, Unit.INSTANCE).create(LootContextParamSets.VILLAGER_TRADE);
        var loot = new LootContext.Builder(params).withOptionalRandomSource(nativeRng).create(Optional.empty());
        int special = 0;
        for (int round = 0; round < rounds; round++) {
            var actual = new MerchantOffers();
            method.invoke(null, loot, actual, net.manaz.vtp.compat.TradeCompat.trades(set), set.calculateNumberOfTrades(loot));
            var expected = ObservedOffer.copyOf(actual);
            var predicted = TradeSimulator.fingerprint(TradeSimulator.simulateTradeRound(set, simulated, refused));
            check(expected.equals(predicted), "Offer mismatch " + name + " " + from + " round " + round + ": " + predicted + " but vanilla gave " + expected);
            var state = (XoroshiroStateAccessor) (Object) ((XoroshiroSourceAccessor) nativeRng).vtp$getGenerator();
            check(state.vtp$getLo() == simulated.getInternalRng().getSeedLo() && state.vtp$getHi() == simulated.getInternalRng().getSeedHi(),
                    "RNG mismatch " + name + " " + from + " round " + round);
            special += (int) actual.stream().filter(o -> o.getResult().has(net.minecraft.core.component.DataComponents.MAP_ID)
                    || !ObservedOffer.from(o).enchantments().isEmpty() || !ObservedOffer.from(o).detail().isEmpty()).count();
        }
        return special;
    } catch (ReflectiveOperationException e) { throw new AssertionError(e); } }

    /** Vanilla is the reference for every tier, and for every biome where that matters. */
    private void parity() {
        world.getServer().runOnServer(mc -> {
            int supported = 0, special = 0;
            for (String id : PROFESSIONS) for (int tier = 1; tier <= 5; tier++) {
                var set = set(mc, id, tier);
                String problem = TradeSimulator.compatibilityProblem(set);
                check(problem.isEmpty(), id + " " + tier + " cannot be predicted: " + problem);
                supported++;
                boolean maps = TradeSimulator.sellsMaps(set);
                for (String from : TradeSimulator.dependsOnBiome(set) ? BIOMES : List.of("plains"))
                    for (long seed : new long[]{0, -123456789}) special += compare(mc, set, id + " " + tier, from, seed, maps ? 10 : 1000);
            }
            check(supported == 65 && special > 10000, "Predictable tiers changed: " + supported + ", special offers " + special);
        });
    }
}
