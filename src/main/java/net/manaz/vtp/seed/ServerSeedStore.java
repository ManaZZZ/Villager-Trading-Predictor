package net.manaz.vtp.seed;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import net.manaz.vtp.StateFiles;
import net.manaz.vtp.VillagerTradingPredictor;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.*;
import java.util.*;

/**
 * Persists a mapping of server world (see {@link ServerWorlds#current}) → seed in config/vtp/servers.json.
 * Allows the seed (and associated state via VtpPersistence) to be auto-restored
 * when reconnecting to a known multiplayer server.
 */
public class ServerSeedStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("vtp").resolve("servers.json");

    public static void saveSeedForServer(String address, long seed) {
        try {
            Map<String, Long> map = loadMap();
            if (Objects.equals(map.get(ServerWorlds.normalize(address)), seed)) return;
            map.put(ServerWorlds.normalize(address), seed);
            write(map);
            VillagerTradingPredictor.LOGGER.info("[VTP] Saved the seed for this server");
        } catch (IOException e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to save servers.json", e);
        }
    }

    static void removeSeed(String address) {
        try {
            Map<String, Long> map = loadMap();
            if (map.remove(ServerWorlds.normalize(address)) != null) write(map);
        } catch (IOException e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to save servers.json", e);
        }
    }
    private static void write(Map<String, Long> map) throws IOException {
        JsonObject obj = new JsonObject();
        map.forEach(obj::addProperty);
        StateFiles.writeAtomic(FILE, GSON.toJson(obj));
    }

    public static OptionalLong getSeedForServer(String address) {
        try {
            Long seed = loadMap().get(ServerWorlds.normalize(address));
            return seed != null ? OptionalLong.of(seed) : OptionalLong.empty();
        } catch (IOException e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to read servers.json", e);
            return OptionalLong.empty();
        }
    }

    /** A damaged file is set aside and starts over empty; one that cannot be read right now must not be overwritten. */
    private static Map<String, Long> loadMap() throws IOException {
        Map<String, Long> map = new LinkedHashMap<>();
        if (!Files.exists(FILE)) return map;
        JsonObject obj;
        try { obj = GSON.fromJson(Files.readString(FILE), JsonObject.class); }
        catch (JsonParseException | CharacterCodingException e) {
            // Without the exception, whose message may quote a seed.
            VillagerTradingPredictor.LOGGER.error("[VTP] servers.json is damaged; kept as {}", StateFiles.setAside(FILE).getFileName());
            return map;
        }
        if (obj != null) for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            try { map.put(e.getKey(), e.getValue().getAsLong()); }
            catch (Exception ignored) {}
        }
        return map;
    }
}
