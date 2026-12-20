package net.manaz.vtp;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.manaz.vtp.prediction.SingleplayerSequences;
import net.manaz.vtp.trade.*;
import net.minecraft.core.registries.Registries;
import java.util.List;

/** Cartographers in a normally generated world, where vanilla really searches for every structure. */
public final class VtpExplorerMapGameTest implements FabricClientGameTest {
    @Override public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(ui -> ui.setSeed("1234")).create()) {
            world.getServer().runOnServer(mc -> {
                var possible = SingleplayerSequences.possibleStructures(mc.overworld());
                int maps = 0;
                long start = System.nanoTime();
                for (int tier : List.of(2, 3, 5)) {
                    var set = VtpAllTradesGameTest.set(mc, "cartographer", tier);
                    for (String biome : tier == 2 ? VtpAllTradesGameTest.BIOMES : List.of("plains")) {
                        var refused = TradeSimulator.refused(set, "minecraft:" + biome, possible::contains);
                        if (TradeSimulator.refused(set, "minecraft:" + biome, tag -> true).size() != refused.size())
                            throw new AssertionError("A normal world claims to lack a structure: " + refused);
                        maps += VtpAllTradesGameTest.compare(mc, set, "cartographer " + tier, biome, 7, 4);
                    }
                }
                if (maps < 20) throw new AssertionError("Only " + maps + " explorer maps were compared");
                VillagerTradingPredictor.LOGGER.info("[VTP EXPLORER MAP TEST] PASS: {} maps found by vanilla and predicted, {} s",
                        maps, (System.nanoTime() - start) / 1_000_000_000);
            });
        }
    }
}
