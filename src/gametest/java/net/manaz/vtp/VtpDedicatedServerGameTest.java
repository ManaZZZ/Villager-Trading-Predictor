package net.manaz.vtp;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.manaz.vtp.compat.ClientCompat;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.*;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.trade.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.phys.EntityHitResult;

import java.util.*;

/** Join a real dedicated server over TCP and compare the client's forecasts with the trades the server generates. */
public final class VtpDedicatedServerGameTest implements FabricClientGameTest {
    private static final long SEED = 1234;
    private ClientGameTestContext context;
    private TestDedicatedServerContext server;
    private UUID villager;
    /** Novice librarian rounds the server has consumed so far, across all villagers. */
    private int generated;
    private int verified, ambiguous;
    private static String job = "librarian";

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    @Override public void runTest(ClientGameTestContext context) {
        this.context = context;
        forgetServer();
        Properties properties = new Properties();
        properties.setProperty("server-ip", "127.0.0.1");
        properties.setProperty("server-port", "25599");
        try (var dedicated = context.worldBuilder().adjustSettings(ui -> ui.setSeed(String.valueOf(SEED))).createServer(properties)) {
            server = dedicated;
            check(server.computeOnServer(MinecraftServer::isDedicatedServer), "Test server is not dedicated");
            check(server.computeOnServer(mc -> mc.overworld().getSeed()) == SEED, "Test server uses another seed");
            try (var connection = server.connect()) {
                firstSession();
            }
            context.runOnClient(mc -> {
                check(!SeedProvider.hasSeed(), "The seed leaked out of the server session");
                check(VillagerTracker.getLastVillagerUuid() == null, "Villager state leaked out of the server session");
            });
            try (var connection = server.connect()) {
                reconnectedSession();
                otherProfession();
            }
        }
        VillagerTradingPredictor.LOGGER.info("[VTP DEDICATED SERVER TEST] PASS: real TCP session, {} server rounds, {} exact forecasts, "
                + "{} rounds reported as uncertain, other players, unseen rerolls, discounts, merchant-screen calibration, level-up and reconnect.",
                generated, verified, ambiguous);
    }

    /** The run directory is kept between runs; start as a player who never joined this server. */
    private static void forgetServer() {
        var config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("vtp");
        try {
            java.nio.file.Files.deleteIfExists(config.resolve("servers.json"));
            java.nio.file.Files.deleteIfExists(config.resolve(StateFiles.filename("server:localhost:25599", SEED)));
        } catch (java.io.IOException e) { throw new AssertionError("Cannot reset the test configuration", e); }
    }

    private void firstSession() {
        context.runOnClient(mc -> {
            check(mc.getSingleplayerServer() == null, "Client still sees an integrated server");
            check(!SeedProvider.hasSeed(), "Unknown server unexpectedly has a seed");
        });
        villager = server.computeOnServer(mc -> {
            var player = mc.getPlayerList().getPlayers().getFirst();
            var entity = newVillager(mc.overworld());
            entity.setNoAi(true);
            entity.setPos(player.getX() + 2, player.getY(), player.getZ());
            mc.overworld().addFreshEntity(entity);
            profession(mc, entity, true);
            return entity.getUUID();
        });
        context.waitFor(mc -> clientVillager(mc) != null && VillagerTracker.isProfessionAssigned(villager));

        // Without a seed the HUD must still show what the server sent.
        openRound();
        context.runOnClient(mc -> {
            HudView.tick();
            check(HudView.current() != null && HudView.current().target().equals("No seed set"), "HUD does not ask for the seed");
        });
        close();

        command("vtp seed " + SEED);
        context.waitFor(mc -> SeedProvider.getSeed().equals(OptionalLong.of(SEED)));
        context.runOnClient(mc -> {
            var data = VillagerTracker.getData(villager).orElse(clientVillager(mc).getVillagerData());
            for (int level = 1; level <= 5; level++) {
                String problem = PredictionEngine.compatibilityProblem(data.profession(), level);
                check(problem.isEmpty(), "Librarian level " + level + " rejected on a dedicated server: " + problem);
            }
        });
        // Reopening an already generated round must not count as a new one.
        open();
        verifyRound();
        close();
        synchronize("initial observations");
        for (int i = 0; i < 12; i++) forecastReroll();

        // Another player rerolls a villager this client never opens.
        consumeElsewhere(3);
        synchronize("another player's rerolls");
        for (int i = 0; i < 4; i++) forecastReroll();

        // A reroll completed within one tick, or outside tracking range, never shows the profession change.
        for (int i = 0; i < 4; i++) {
            server.runOnServer(mc -> { profession(mc, serverVillager(mc), false); profession(mc, serverVillager(mc), true); });
            context.waitTicks(5);
            openRound();
            close();
        }
        synchronize("unseen rerolls");

        // Personal discounts change the displayed price only.
        server.runOnServer(mc -> serverVillager(mc).onReputationEventFrom(ReputationEventType.ZOMBIE_VILLAGER_CURED,
                mc.getPlayerList().getPlayers().getFirst()));
        boolean discounted = false;
        for (int i = 0; i < 4; i++) {
            forecastReroll(false);
            discounted |= context.computeOnClient(mc -> ((MerchantScreen) ClientCompat.screen(mc)).getMenu().getOffers().stream()
                    .anyMatch(o -> o.getCostA().getCount() < o.getBaseCostA().getCount()));
            close();
        }
        check(discounted, "Fixture produced no discounted trade");

        calibrateFromMerchantScreen();
        levelUp();
        for (String wrong : List.of("mendin 1", "mending 5", "soul_speed 1")) command("vtp target " + wrong);
        context.waitTicks(3);
        context.runOnClient(mc -> check(VillagerHudRenderer.getTargets().isEmpty(), "An impossible target was accepted"));
        command("vtp target mending 1");
        context.waitFor(mc -> VillagerHudRenderer.getTargets().size() == 1);
        context.waitTicks(25);
        context.takeScreenshot("vtp-dedicated-server-hud");
    }

    private void reconnectedSession() {
        context.waitFor(mc -> clientVillager(mc) != null);
        context.runOnClient(mc -> {
            check(SeedProvider.getSeed().equals(OptionalLong.of(SEED)), "Seed was not restored for this server");
            check(VillagerHudRenderer.getTargets().size() == 1, "Targets were not restored for this server");
            var data = clientVillager(mc).getVillagerData();
            check(VillagerTracker.status(villager, data.withLevel(1)).startsWith("Uncertain"), "Saved alignment was trusted after reconnecting");
        });
        // The server kept running while this client was away; a fresh novice villager takes over.
        consumeElsewhere(2);
        replaceVillager();
        openRound();
        close();
        synchronize("reconnect");
        for (int i = 0; i < 4; i++) forecastReroll();
    }

    /** A farmer's few trades repeat constantly, so only several recorded rounds together identify the position. */
    private void otherProfession() {
        int librarians = generated;
        job = "farmer"; generated = 0;
        replaceVillager();
        openRound();
        close();
        calibrateFromMerchantScreen();
        job = "librarian"; generated += librarians;
    }

    private void replaceVillager() {
        villager = server.computeOnServer(mc -> {
            var old = serverVillager(mc);
            var entity = newVillager(mc.overworld());
            entity.setNoAi(true);
            entity.setPos(old.getX(), old.getY(), old.getZ());
            old.discard();
            mc.overworld().addFreshEntity(entity);
            profession(mc, entity, true);
            return entity.getUUID();
        });
        context.waitFor(mc -> clientVillager(mc) != null && VillagerTracker.isProfessionAssigned(villager));
    }

    /** Record rounds with the button below the merchant screen until it reports one match. */
    private void calibrateFromMerchantScreen() {
        command("vtp calibrate reset");
        context.waitTicks(2);
        context.runOnClient(mc -> check(status().startsWith("Uncertain"), "Calibration reset kept the old alignment"));
        checkSequenceWarning(true);
        consumeElsewhere(5);
        boolean calibrated = false;
        for (int i = 0; i < 10 && !calibrated; i++) {
            reroll();
            openRound();
            context.waitTicks(2); // The button refreshes once per container tick after the offers arrive.
            calibrated = context.computeOnClient(mc -> {
                String problem = CalibrationService.captureProblem(((MerchantScreen) ClientCompat.screen(mc)).getMenu());
                check(problem.isEmpty(), "Cannot record a fresh server round: " + problem);
                VtpUiGameTest.click(ClientCompat.screen(mc), "Add to calibration");
                return ClientCompat.screen(mc).children().stream().anyMatch(w -> w instanceof Button b
                        && b.getMessage().getString().equals("Calibrated"));
            });
            if (calibrated || i == 1) context.takeScreenshot("vtp-dedicated-server-" + job + (calibrated ? "-calibrated" : "-recording"));
            close();
            if (!calibrated && i == 1) {
                context.setScreen(net.manaz.vtp.gui.VtpSettingsScreen::new);
                context.runOnClient(mc -> VtpAllTradesGameTest.open(mc, "Calibrate"));
                context.waitTicks(2);
                context.takeScreenshot("vtp-dedicated-server-" + job + "-rounds");
                context.setScreen(() -> null);
            }
        }
        check(calibrated, "Ten recorded rounds did not calibrate");
        checkSequenceWarning(false);
        check(nextRound() == generated, "Calibration chose round " + nextRound() + " instead of " + generated);
        for (int i = 0; i < 3; i++) forecastReroll();
    }

    /** Sequence must say when the server's position is unknown, and stop saying so once it is. */
    private void checkSequenceWarning(boolean expected) {
        context.setScreen(net.manaz.vtp.gui.VtpSettingsScreen::new);
        context.runOnClient(mc -> VtpAllTradesGameTest.open(mc, "Sequence"));
        context.waitTicks(2);
        context.runOnClient(mc -> {
            var rows = VtpUiGameTest.list(ClientCompat.screen(mc), "Trade sequence").rows();
            check(rows.size() > 10, "Sequence lists no forecast for a " + job);
            check((rows.getFirst().mark() == net.manaz.vtp.gui.VtpList.Mark.WARNING) == expected, "Sequence warning for a " + job + " should be " + expected);
        });
        if (expected) context.takeScreenshot("vtp-dedicated-server-" + job + "-not-synced");
        context.setScreen(() -> null);
    }

    private void levelUp() {
        for (int level = 2; level <= 5; level++) {
            int tier = level;
            var predicted = context.computeOnClient(mc -> TradeSimulator.fingerprint(PredictionEngine.getForecastRounds(SEED,
                    clientVillager(mc).getVillagerData().profession(), tier, 1).getFirst()));
            var added = server.computeOnServer(mc -> {
                var entity = serverVillager(mc);
                var before = ObservedOffer.copyOf(entity.getOffers());
                entity.setVillagerXp(VillagerData.getMinXpPerLevel(tier));
                try {
                    var career = Villager.class.getDeclaredMethod("increaseMerchantCareer", ServerLevel.class);
                    career.setAccessible(true);
                    career.invoke(entity, mc.overworld());
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                return OfferMatching.added(before, ObservedOffer.copyOf(entity.getOffers()));
            });
            check(OfferMatching.same(predicted, added), "Tier " + tier + " forecast differs: " + predicted + " / " + added);
            context.waitFor(mc -> clientVillager(mc).getVillagerData().level() == tier);
            open();
            context.runOnClient(mc -> {
                check(VillagerTracker.isTradeLocked(villager), "Leveled villager is not locked");
                check(OfferMatching.same(added, VillagerTracker.getCalibrationOffers(villager).orElseThrow()), "Tier " + tier + " offers were not isolated");
                check(VillagerTracker.hasSavedLevel(villager, tier), "Tier " + tier + " was not recorded");
            });
            close();
        }
    }

    /** Reroll until the client claims alignment; it may stay uncertain, but must never claim a wrong position. */
    private void synchronize(String reason) {
        // Rounds consumed elsewhere are invisible until the next observation, so always take one.
        int attempts = 0;
        do {
            reroll();
            openRound();
            close();
        } while (++attempts < 10 && !context.computeOnClient(mc -> status().startsWith("Observed match")));
        check(context.computeOnClient(mc -> status().startsWith("Observed match")), "No alignment within ten rerolls after " + reason);
        check(nextRound() == generated, "Wrong alignment after " + reason + ": " + nextRound() + " instead of " + generated);
    }

    private void forecastReroll() { forecastReroll(true); }
    private void forecastReroll(boolean close) {
        var predicted = context.computeOnClient(mc -> TradeSimulator.fingerprint(PredictionEngine.getForecastRounds(SEED,
                clientVillager(mc).getVillagerData().profession(), 1, 1).getFirst()));
        reroll();
        openRound();
        var actual = serverOffers();
        check(OfferMatching.same(predicted, actual), "Forecast for round " + (generated - 1) + " differs: " + predicted + " / " + actual);
        check(nextRound() == generated, "Position drifted to " + nextRound() + " instead of " + generated);
        verified++;
        if (close) close();
    }

    private void reroll() {
        server.runOnServer(mc -> profession(mc, serverVillager(mc), false));
        context.waitFor(mc -> !VillagerTracker.isProfessionAssigned(villager));
        server.runOnServer(mc -> profession(mc, serverVillager(mc), true));
        context.waitFor(mc -> VillagerTracker.isProfessionAssigned(villager));
    }

    private void consumeElsewhere(int rounds) {
        server.runOnServer(mc -> {
            for (int i = 0; i < rounds; i++) {
                var other = newVillager(mc.overworld());
                profession(mc, other, true);
                other.getOffers();
            }
        });
        generated += rounds;
    }

    /** Open trades the server has not generated yet. */
    private void openRound() {
        open();
        generated++;
        verifyRound();
    }

    private void open() {
        context.runOnClient(mc -> {
            var entity = clientVillager(mc);
            mc.gameMode.interact(mc.player, entity, new EntityHitResult(entity), InteractionHand.MAIN_HAND);
        });
        context.waitFor(mc -> ClientCompat.screen(mc) instanceof MerchantScreen
                && villager.equals(VillagerTracker.getMenuVillagerUuid()) && VillagerTracker.getCurrentOffers(villager).isPresent());
    }

    private void verifyRound() {
        var actual = serverOffers();
        context.runOnClient(mc -> {
            var received = ObservedOffer.copyOf(((MerchantScreen) ClientCompat.screen(mc)).getMenu().getOffers());
            check(OfferMatching.same(actual, received), "Client received other trades than the server generated");
            check(OfferMatching.same(actual, VillagerTracker.getCalibrationOffers(villager).orElseThrow()), "Tracker stored other trades");
            if (!SeedProvider.hasSeed()) return;
            var simulated = TradeSimulator.fingerprint(PredictionEngine.simulateRound(SEED,
                    clientVillager(mc).getVillagerData().profession(), 1, generated - 1));
            check(OfferMatching.same(simulated, actual), "Server round " + (generated - 1) + " differs: " + simulated + " / " + actual);
            if (status().startsWith("Observed match")) {
                int next = VillagerTracker.getNextRoundForLevel(clientVillager(mc).getVillagerData().profession(), 1);
                check(next == generated, "Claimed alignment at round " + next + " instead of " + generated);
            } else ambiguous++;
        });
    }

    private void close() {
        context.runOnClient(mc -> mc.player.closeContainer());
        context.waitFor(mc -> ClientCompat.screen(mc) == null);
        context.waitTicks(3);
    }

    private void command(String command) { context.runOnClient(mc -> mc.player.connection.sendCommand(command)); }

    private String status() {
        return VillagerTracker.status(villager, clientVillager(Minecraft.getInstance()).getVillagerData());
    }
    private int nextRound() {
        return context.computeOnClient(mc -> VillagerTracker.getNextRoundForLevel(clientVillager(mc).getVillagerData().profession(), 1));
    }
    private List<ObservedOffer> serverOffers() {
        return server.computeOnServer(mc -> ObservedOffer.copyOf(serverVillager(mc).getOffers()));
    }
    private Villager clientVillager(Minecraft mc) {
        if (mc.level == null) return null;
        for (var entity : mc.level.entitiesForRendering())
            if (entity instanceof Villager match && match.getUUID().equals(villager)) return match;
        return null;
    }
    private Villager serverVillager(MinecraftServer mc) { return (Villager) mc.overworld().getEntity(villager); }

    private static void profession(MinecraftServer mc, Villager entity, boolean librarian) {
        entity.setVillagerData(entity.getVillagerData().withProfession(mc.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION)
                .getOrThrow(librarian ? net.minecraft.resources.ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.withDefaultNamespace(job)) : VillagerProfession.NONE)));
    }
    @SuppressWarnings("unchecked")
    private static Villager newVillager(ServerLevel level) {
        return new Villager((EntityType<? extends Villager>) BuiltInRegistries.ENTITY_TYPE.getValue(
                Identifier.withDefaultNamespace("villager")), level);
    }
}
