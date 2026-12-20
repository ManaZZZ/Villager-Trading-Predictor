package net.manaz.vtp.seed;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import net.manaz.vtp.StateFiles;
import net.manaz.vtp.VillagerTradingPredictor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.*;
import java.util.*;

/**
 * Tells apart the worlds behind one server address. A network can have several, each with its own seed, and a client
 * is not told which one it is in, so the player names them. Until then a server has one world without a name.
 */
public final class ServerWorlds {
    public static final int MAX_NAME = 32;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("vtp").resolve("worlds.json");
    /** The worlds of one server, and the one that was used last; empty is the unnamed one. */
    private record Entry(String selected, List<String> names) {
        static final Entry NONE = new Entry("", List.of());
    }
    private static String selected = "";
    private ServerWorlds() {}

    private static ServerData server() {
        var mc = Minecraft.getInstance();
        return mc.getSingleplayerServer() != null ? null : mc.getCurrentServer();
    }
    /** What stays the same about a server: a LAN world gets a new port each time, and a Realm a new address. */
    public static String key(ServerData server) {
        return normalize(switch (server.type()) {
            case LAN -> "lan:" + server.name;
            case REALM -> "realm:" + server.name;
            default -> server.ip;
        });
    }
    static String normalize(String address) { return address.toLowerCase(Locale.ROOT).trim(); }

    /** The current world's key for seeds and saves, or null outside multiplayer. */
    public static String current() {
        var server = server();
        return server == null ? null : key(server) + (selected.isEmpty() ? "" : "#" + normalize(selected));
    }
    /** Empty for the unnamed world. */
    public static String selected() { return selected; }
    public static boolean available() { return server() != null; }

    /** Goes back to the world that was used last on this server. */
    public static void join() {
        var server = server();
        selected = server == null ? "" : read(key(server)).selected();
    }
    public static List<String> names() {
        var server = server();
        return server == null ? List.of() : read(key(server)).names();
    }
    /** The name as it was first written; a difference in case does not make another world. */
    public static Optional<String> find(String name) {
        return names().stream().filter(known -> normalize(known).equals(normalize(name))).findFirst();
    }
    /** Adds the world if it is new. VtpPersistence.changeWorld calls this and also changes the state. */
    public static void select(String name) {
        var server = server();
        if (server == null) return;
        String clean = name.trim();
        if (clean.length() > MAX_NAME) clean = clean.substring(0, MAX_NAME).trim();
        selected = find(clean).orElse(clean);
        var names = new ArrayList<>(names());
        if (!selected.isEmpty() && !names.contains(selected)) names.add(selected);
        write(key(server), new Entry(selected, names));
    }
    /** Forgets a world that is not in use, with its seed. */
    public static void remove(String name) {
        var server = server();
        if (server == null || name.equals(selected)) return;
        var names = new ArrayList<>(names());
        if (!names.remove(name)) return;
        ServerSeedStore.removeSeed(key(server) + "#" + normalize(name));
        write(key(server), new Entry(selected, names));
    }

    private static Entry read(String key) {
        try {
            var servers = load();
            if (!servers.has(key)) return Entry.NONE;
            var json = servers.getAsJsonObject(key);
            List<String> names = new ArrayList<>();
            for (var name : json.getAsJsonArray("names")) names.add(name.getAsString());
            String used = json.get("selected").getAsString();
            return new Entry(names.contains(used) ? used : "", List.copyOf(names));
        } catch (IOException | RuntimeException e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to read worlds.json", e);
            return Entry.NONE;
        }
    }
    private static void write(String key, Entry entry) {
        try {
            var servers = load();
            servers.remove(key);
            if (!entry.names().isEmpty()) {
                var names = new JsonArray();
                entry.names().forEach(names::add);
                var json = new JsonObject();
                json.addProperty("selected", entry.selected()); json.add("names", names);
                servers.add(key, json);
            }
            StateFiles.writeAtomic(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(servers));
        } catch (IOException e) {
            VillagerTradingPredictor.LOGGER.error("[VTP] Failed to save worlds.json", e);
        }
    }
    /** As in ServerSeedStore: a damaged file is set aside, one that cannot be read right now is left alone. */
    private static JsonObject load() throws IOException {
        if (!Files.exists(FILE)) return new JsonObject();
        try { if (JsonParser.parseString(Files.readString(FILE)) instanceof JsonObject json) return json; }
        catch (JsonParseException | CharacterCodingException ignored) {}
        VillagerTradingPredictor.LOGGER.error("[VTP] worlds.json is damaged; kept as {}", StateFiles.setAside(FILE).getFileName());
        return new JsonObject();
    }
}
