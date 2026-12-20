package net.manaz.vtp;

import net.manaz.vtp.compat.ClientCompat;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.manaz.vtp.command.VtpCommand;
import net.manaz.vtp.command.VtpKeybinds;
import net.manaz.vtp.render.VillagerHudRenderer;
import net.manaz.vtp.render.VillagerTracker;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.trade.ClientTradeRegistry;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;

public class VillagerTradingPredictor implements ClientModInitializer {
    public static final String MOD_ID = "villager-trading-predictor";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** The connection that the current state belongs to, or null outside a world. Client thread only. */
    private static ClientPacketListener session;
    /** A connection that closed, until the client thread has seen it. */
    private static final AtomicReference<ClientPacketListener> CLOSED = new AtomicReference<>();

    private static void endSession() {
        session = null;
        net.manaz.vtp.trade.TradeDataLoader.resetRegistryLog();
        ClientTradeRegistry.clear();
        VtpPersistence.endSession();
        SeedProvider.onWorldLeave();
        VillagerTracker.clear();
    }

    @Override
    public void onInitializeClient() {
        LOGGER.info("Villager Trading Predictor initializing...");

        VtpPersistence.loadGlobalSettings();
        VtpPersistence.loadFavorites();

        VtpCommand.register();
        VtpKeybinds.register();
        VillagerHudRenderer.register();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            // Proxies move players to another server without a disconnect.
            if (session != null) endSession();
            session = handler;
            VtpPersistence.beginSession();
            SeedProvider.onWorldJoin();
            // In multiplayer, initialize the classpath-based trade registry.
            // In singleplayer, the integrated server registry is used directly (no-op here).
            if (client.getSingleplayerServer() == null) {
                ClientTradeRegistry.init();
                VtpPersistence.restoreSeed();
            }
            // For singleplayer the seed is available immediately — load saved state.
            // For multiplayer the seed is auto-restored above (or set manually via /vtp seed).
            OptionalLong seed = SeedProvider.getSeed();
            if (seed.isPresent()) {
                VtpPersistence.load(seed.getAsLong());
            }
        });

        // Fired on the network thread, while the client may still be using the session. A task queued with
        // client.execute() would not do: Minecraft drops its queue when it disconnects.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CLOSED.set(handler));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) ->
                net.manaz.vtp.prediction.SingleplayerSequences.onDataReload(net.minecraft.client.Minecraft.getInstance()));

        // Fabric's events instead of overrides added to MerchantScreen, which could clash with another mod's.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof net.manaz.vtp.gui.MerchantScreenHost merchant)) return;
            merchant.vtp$initControls();
            ScreenEvents.afterTick(screen).register(ignored -> merchant.vtp$tickControls());
        });

        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            var closed = CLOSED.getAndSet(null);
            if (closed != null && closed == session) endSession();
            if (ClientCompat.screen(client) instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen) {
                var uuid = VillagerTracker.getMenuVillagerUuid();
                VillagerTracker.getData(uuid).ifPresent(data -> VillagerTracker.updateAndSelect(uuid, data));
            } else if (client.crosshairPickEntity instanceof net.minecraft.world.entity.npc.villager.Villager villager) {
                VillagerTracker.updateAndSelect(villager.getUUID(), villager.getVillagerData());
            }
            net.manaz.vtp.prediction.SingleplayerSequences.tick(client);
            net.manaz.vtp.prediction.PredictionEngine.prepareView();
            net.manaz.vtp.render.HudView.tick();
            net.manaz.vtp.render.HudVisibility.tick(client);
            VtpPersistence.tick();
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            VtpPersistence.endSession();
            VtpPersistence.flush();
        });
        LOGGER.info("Villager Trading Predictor initialized.");
    }
}
