package net.manaz.vtp.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.manaz.vtp.VtpPersistence;
import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;
import net.manaz.vtp.gui.VtpSettingsScreen;
import net.manaz.vtp.gui.VtpUi;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.HudView;
import net.manaz.vtp.render.VillagerHudRenderer;
import net.manaz.vtp.render.VillagerTracker;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.seed.ServerWorlds;
import net.manaz.vtp.trade.TradeDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

public class VtpCommand {
    /** Vanilla enchantments go without their namespace, as they can be typed that way. */
    private static void suggestEnchantments(SuggestionsBuilder builder, String before, String typed) {
        String start = typed.toLowerCase(Locale.ROOT);
        for (Holder<Enchantment> holder : TradeDataLoader.getTradeableEnchantments()) holder.unwrapKey().ifPresent(key -> {
            Identifier id = key.identifier();
            String name = id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
            if (name.startsWith(start) || id.getPath().startsWith(start)) builder.suggest(before + name);
        });
    }
    private static final SuggestionProvider<FabricClientCommandSource> ENCHANTMENTS = (ctx, builder) -> {
        suggestEnchantments(builder, "", builder.getRemaining());
        return builder.buildFuture();
    };
    /** For several rounds separated by ';' or ',': completes the last one and keeps what is before it. */
    private static final SuggestionProvider<FabricClientCommandSource> ROUNDS = (ctx, builder) -> {
        String typed = builder.getRemaining();
        int separator = Math.max(typed.lastIndexOf(';'), typed.lastIndexOf(','));
        suggestEnchantments(builder, separator >= 0 ? typed.substring(0, separator + 1) + " " : "", typed.substring(separator + 1).stripLeading());
        return builder.buildFuture();
    };
    private static final SuggestionProvider<FabricClientCommandSource> TARGETS = (ctx, builder) -> {
        for (int i = 1; i <= VillagerHudRenderer.getTargets().size(); i++) builder.suggest(i);
        return builder.buildFuture();
    };
    private static final SuggestionProvider<FabricClientCommandSource> WORLDS = (ctx, builder) -> {
        String start = builder.getRemainingLowerCase();
        ServerWorlds.names().stream().filter(name -> name.toLowerCase(Locale.ROOT).startsWith(start)).forEach(builder::suggest);
        return builder.buildFuture();
    };

    private static int say(FabricClientCommandSource source, String key, Object... args) {
        source.sendFeedback(VtpText.chat(key, args));
        return 1;
    }
    private static int fail(FabricClientCommandSource source, String key, Object... args) {
        source.sendError(VtpText.chat(key, args));
        return 0;
    }
    private static String text(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx, String name) { return ctx.getArgument(name, String.class); }
    private static int number(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx, String name) { return IntegerArgumentType.getInteger(ctx, name); }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(ClientCommands.literal("vtp")
                .executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.execute(() -> ClientCompat.setScreen(mc, new VtpSettingsScreen()));
                    return 1;
                })
                // /vtp seed [value]
                .then(ClientCommands.literal("seed")
                        .then(ClientCommands.argument("value", LongArgumentType.longArg())
                                .executes(ctx -> setSeed(ctx.getSource(), LongArgumentType.getLong(ctx, "value"))))
                        .executes(ctx -> {
                            var seed = SeedProvider.getSeed();
                            return seed.isEmpty() ? say(ctx.getSource(), "command.seed.none")
                                    : SeedProvider.isSeedVisible() ? say(ctx.getSource(), "command.seed.current", String.valueOf(seed.getAsLong()))
                                    : say(ctx.getSource(), "command.seed.hidden");
                        }))
                // /vtp world [use <name> | main | remove <name>]
                .then(ClientCommands.literal("world")
                        .then(ClientCommands.literal("use").then(ClientCommands.argument("name", NameArgument.rest()).suggests(WORLDS)
                                .executes(ctx -> useWorld(ctx.getSource(), text(ctx, "name")))))
                        .then(ClientCommands.literal("main").executes(ctx -> useWorld(ctx.getSource(), "")))
                        .then(ClientCommands.literal("remove").then(ClientCommands.argument("name", NameArgument.rest()).suggests(WORLDS)
                                .executes(ctx -> removeWorld(ctx.getSource(), text(ctx, "name")))))
                        .executes(ctx -> listWorlds(ctx.getSource())))
                // /vtp target [<enchantment> [level [maxPrice]] | remove <index> | clear]
                .then(ClientCommands.literal("target")
                        .then(ClientCommands.literal("clear").executes(ctx -> {
                            VillagerHudRenderer.clearTargets();
                            VtpPersistence.saveCurrentWorldState();
                            return say(ctx.getSource(), "command.target.cleared");
                        }))
                        .then(ClientCommands.literal("remove").then(ClientCommands.argument("index", IntegerArgumentType.integer(1)).suggests(TARGETS)
                                .executes(ctx -> removeTarget(ctx.getSource(), number(ctx, "index")))))
                        .then(ClientCommands.argument("enchantment", NameArgument.word("clear", "remove")).suggests(ENCHANTMENTS)
                                .then(ClientCommands.argument("level", IntegerArgumentType.integer(1, 255))
                                        .then(ClientCommands.argument("maxPrice", IntegerArgumentType.integer(1))
                                                .executes(ctx -> addTarget(ctx.getSource(), text(ctx, "enchantment"), number(ctx, "level"), number(ctx, "maxPrice"))))
                                        .executes(ctx -> addTarget(ctx.getSource(), text(ctx, "enchantment"), number(ctx, "level"), -1)))
                                .executes(ctx -> addTarget(ctx.getSource(), text(ctx, "enchantment"), HIGHEST, -1)))
                        .executes(ctx -> {
                            if (VillagerHudRenderer.getTargets().isEmpty()) return say(ctx.getSource(), "command.target.none");
                            ctx.getSource().sendFeedback(VtpText.chatLine(tr("command.target.list") + targets("\n  ")));
                            return 1;
                        }))
                .then(ClientCommands.literal("toggle").executes(ctx -> {
                    VillagerHudRenderer.setEnabled(!VillagerHudRenderer.isEnabled());
                    VtpPersistence.saveGlobalSettings();
                    return say(ctx.getSource(), VillagerHudRenderer.isEnabled() ? "command.overlay.on" : "command.overlay.off");
                }))
                .then(ClientCommands.literal("maxrerolls")
                        .then(ClientCommands.argument("count", IntegerArgumentType.integer(1, 10000)).executes(ctx -> {
                            PredictionEngine.setMaxRerolls(number(ctx, "count"));
                            VtpPersistence.saveGlobalSettings();
                            return say(ctx.getSource(), "command.maxrerolls.set", PredictionEngine.getMaxRerolls());
                        }))
                        .executes(ctx -> say(ctx.getSource(), "command.maxrerolls", PredictionEngine.getMaxRerolls())))
                // /vtp calibrate fire_aspect 2; knockback 2; mending | confirm <round> | reset
                .then(ClientCommands.literal("calibrate")
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            VillagerTracker.resetCalibration();
                            return say(ctx.getSource(), "command.calibrate.reset");
                        }))
                        .then(ClientCommands.literal("confirm").then(ClientCommands.argument("round", IntegerArgumentType.integer(0, PredictionEngine.MAX_ROUND))
                                .executes(ctx -> confirmCalibrate(ctx.getSource(), number(ctx, "round")))))
                        .then(ClientCommands.argument("enchantments", NameArgument.rest("reset", "confirm")).suggests(ROUNDS)
                                .executes(ctx -> runCalibrate(ctx.getSource(), text(ctx, "enchantments"))))
                        .executes(ctx -> {
                            int offsets = PredictionEngine.getAllOffsets().size();
                            return offsets == 0 ? say(ctx.getSource(), "command.calibrate.none") : say(ctx.getSource(), "command.calibrate.count", offsets);
                        }))
                .then(ClientCommands.literal("help").executes(ctx -> help(ctx.getSource())))
                .then(ClientCommands.literal("debug").then(ClientCommands.argument("enabled", BoolArgumentType.bool()).executes(ctx -> {
                    boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
                    VillagerTracker.setDebug(enabled);
                    return say(ctx.getSource(), enabled ? "command.debug.on" : "command.debug.off");
                })))
                .then(ClientCommands.literal("status").executes(ctx -> status(ctx.getSource())))));
    }

    private static int help(FabricClientCommandSource source) {
        StringBuilder text = new StringBuilder(tr("help.title"));
        // Only the explanations are translated; the commands are the same in every language.
        // /vtp debug is left out: it is for bug reports.
        String[][] lines = {{"", "open"}, {" help", "help"}, {" status", "status"}, {" seed [value]", "seed"},
                {" world", "world"}, {" world use <name>", "world_use"}, {" world main", "world_main"}, {" world remove <name>", "world_remove"},
                {" toggle", "toggle"}, {" maxrerolls <count>", "maxrerolls"},
                {" target [<enchantment> [level] [maxPrice]]", "target"}, {" target remove <index>", "target_remove"}, {" target clear", "target_clear"},
                {" calibrate <enchantment> [level] [basePrice]; ...", "calibrate"}, {" calibrate none", "calibrate_none"},
                {" calibrate confirm <round>", "calibrate_confirm"}, {" calibrate reset", "calibrate_reset"}};
        for (String[] line : lines) text.append("\n  /vtp").append(line[0]).append(" – ").append(tr("help." + line[1]));
        source.sendFeedback(VtpText.chatLine(text.toString()));
        return 1;
    }
    private static int status(FabricClientCommandSource source) {
        var seed = SeedProvider.getSeed();
        StringBuilder text = new StringBuilder(tr("status.title"));
        text.append("\n  ").append(tr("status.seed", seed.isEmpty() ? tr("status.none")
                : SeedProvider.isSeedVisible() ? String.valueOf(seed.getAsLong()) : tr("status.hidden")));
        if (ServerWorlds.available()) text.append("\n  ").append(tr("status.world", worldName(ServerWorlds.selected())));
        text.append("\n  ").append(tr(VillagerHudRenderer.isEnabled() ? "status.overlay_on" : "status.overlay_off"));
        text.append("\n  ").append(tr("command.maxrerolls", PredictionEngine.getMaxRerolls()));
        text.append("\n  ").append(tr("status.calibrated", PredictionEngine.getAllOffsets().size()));
        VillagerTracker.getLastVillagerData().ifPresent(data -> {
            var uuid = VillagerTracker.getLastVillagerUuid();
            text.append("\n  ").append(tr("status.villager", String.valueOf(uuid)));
            text.append("\n  ").append(tr("status.tracking", VillagerTracker.status(uuid, data)));
            text.append("\n  ").append(tr("status.next", String.valueOf(VillagerTracker.getNextRoundForLevel(data.profession(), data.level()))));
        });
        text.append("\n  ").append(VillagerHudRenderer.getTargets().isEmpty() ? tr("status.targets_none") : tr("status.targets") + targets("\n    "));
        source.sendFeedback(VtpText.chatLine(text.toString()));
        return 1;
    }

    private static int setSeed(FabricClientCommandSource source, long seed) {
        if (Minecraft.getInstance().getSingleplayerServer() != null) return fail(source, "command.seed.singleplayer");
        VtpPersistence.changeSeed(seed);
        // The game logs chat, so a hidden seed is not repeated here.
        return SeedProvider.isSeedVisible() ? say(source, "command.seed.set_to", String.valueOf(seed)) : say(source, "command.seed.set");
    }

    // ── Worlds of one server ─────────────────────────────────────────────────

    private static String worldName(String world) { return world.isEmpty() ? tr("worlds.main") : world; }
    private static int useWorld(FabricClientCommandSource source, String name) {
        if (!ServerWorlds.available()) return fail(source, "command.world.unavailable");
        VtpPersistence.changeWorld(name);
        String world = worldName(ServerWorlds.selected());
        return SeedProvider.hasSeed() ? say(source, "command.world.use", world) : say(source, "command.world.use_no_seed", world);
    }
    private static int removeWorld(FabricClientCommandSource source, String name) {
        if (!ServerWorlds.available()) return fail(source, "command.world.unavailable");
        String world = ServerWorlds.find(name).orElse(null);
        if (world == null) return fail(source, "command.world.unknown", name);
        if (world.equals(ServerWorlds.selected())) return fail(source, "command.world.in_use", world);
        ServerWorlds.remove(world);
        return say(source, "command.world.removed", world);
    }
    private static int listWorlds(FabricClientCommandSource source) {
        if (!ServerWorlds.available()) return fail(source, "command.world.unavailable");
        StringBuilder text = new StringBuilder(tr("command.world.list"));
        List<String> worlds = new ArrayList<>(ServerWorlds.names());
        worlds.addFirst("");
        for (String world : worlds) text.append(world.equals(ServerWorlds.selected()) ? "\n  > " : "\n  - ").append(worldName(world));
        source.sendFeedback(VtpText.chatLine(text.append("\n  ").append(tr("command.world.hint")).toString()));
        return 1;
    }

    // ── Targets ──────────────────────────────────────────────────────────────

    private static String describe(TradeTarget target) {
        return switch (target) {
            case EnchantmentTarget book -> book.maxPrice() < 0 ? book.label() : tr("command.target.max", book.label(), book.maxPrice());
            case ItemTarget item -> tr("command.target.trade", item.label(), VtpUi.profession(item.profession()), HudView.numeral(item.tier()));
        };
    }
    private static String targets(String separator) {
        StringBuilder text = new StringBuilder();
        var targets = VillagerHudRenderer.getTargets();
        for (int i = 0; i < targets.size(); i++) text.append(separator).append(i + 1).append(". ").append(describe(targets.get(i)));
        return text.toString();
    }
    private static int removeTarget(FabricClientCommandSource source, int index) {
        var targets = VillagerHudRenderer.getTargets();
        if (index > targets.size()) return fail(source, "command.target.missing", index, targets.size());
        VillagerHudRenderer.removeTarget(index - 1);
        VtpPersistence.saveCurrentWorldState();
        return say(source, "command.target.removed", describe(targets.get(index - 1)));
    }
    private static final int HIGHEST = 0;
    /** Adds an enchantment that librarians sell at this level, or tells the player why there is none. */
    private static int addTarget(FabricClientCommandSource source, String name, int level, int maxPrice) {
        String id = (name.contains(":") ? name : "minecraft:" + name).toLowerCase(Locale.ROOT);
        Holder<Enchantment> found = TradeDataLoader.getTradeableEnchantments().stream()
                .filter(holder -> holder.unwrapKey().filter(key -> key.identifier().toString().equals(id)).isPresent()).findFirst().orElse(null);
        if (found == null) return fail(source, "command.not_sold", name);
        int min = found.value().getMinLevel(), max = found.value().getMaxLevel();
        if (level == HIGHEST) level = max;
        if (level < min || level > max) {
            String label = found.value().description().getString();
            return min == max ? fail(source, "command.only_level", label, max) : fail(source, "command.only_levels", label, min, max);
        }
        var target = new EnchantmentTarget(found.unwrapKey().orElseThrow(), level, maxPrice);
        VillagerHudRenderer.addTarget(target);
        VtpPersistence.saveCurrentWorldState();
        return say(source, "command.target.added", describe(target));
    }

    // ── Calibration ──────────────────────────────────────────────────────────

    /** The villager the player points at, or null after saying so. */
    private static Villager villager(FabricClientCommandSource source, String hint) {
        if (Minecraft.getInstance().crosshairPickEntity instanceof Villager villager) return villager;
        fail(source, hint);
        return null;
    }
    /**
     * Consecutive rounds such as "fire_aspect 2; knockback 2 17; mending": a name, its level (1 without one) and
     * the base price. Commas separate rounds as well, and the words of a name may be separated by spaces.
     */
    private static List<PredictionEngine.CalibrationSpec> parseRounds(String input) {
        List<PredictionEngine.CalibrationSpec> result = new ArrayList<>();
        for (String part : input.split("[;,]")) {
            part = part.trim().toLowerCase(Locale.ROOT);
            if (part.isEmpty()) continue;
            if (part.equals("none") || part.equals("no_trade")) {
                result.add(PredictionEngine.CalibrationSpec.missing()); continue;
            }
            String[] tokens = part.split("\\s+");
            String number = "[0-9]{1,4}";
            int nameEnd = tokens.length, level = 1, price = -1;
            if (nameEnd > 2 && tokens[nameEnd - 1].matches(number) && tokens[nameEnd - 2].matches(number))
                price = Integer.parseInt(tokens[--nameEnd]);
            if (nameEnd > 1 && tokens[nameEnd - 1].matches(number)) level = Integer.parseInt(tokens[--nameEnd]);
            String name = String.join("_", Arrays.copyOf(tokens, nameEnd));
            Identifier id = Identifier.tryParse(name.contains(":") ? name : "minecraft:" + name);
            var key = id == null ? null : ResourceKey.create(Registries.ENCHANTMENT, id);
            var enchantment = key == null ? null : Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOptional(key).orElse(null);
            if (enchantment == null) throw new IllegalArgumentException(tr("command.calibrate.unknown", name));
            if (level < enchantment.getMinLevel() || level > enchantment.getMaxLevel())
                throw new IllegalArgumentException(tr("command.calibrate.level", name));
            if (price != -1 && (price < 1 || price > 64)) throw new IllegalArgumentException(tr("command.calibrate.price"));
            result.add(PredictionEngine.CalibrationSpec.of(key, level, price));
        }
        if (result.size() > 100) throw new IllegalArgumentException(tr("calibrate.maximum"));
        return result;
    }
    private static int runCalibrate(FabricClientCommandSource source, String input) {
        Villager villager = villager(source, "command.calibrate.look");
        if (villager == null) return 0;
        if (!SeedProvider.hasSeed()) return fail(source, "command.seed.none");
        List<PredictionEngine.CalibrationSpec> specs;
        try { specs = parseRounds(input); }
        catch (IllegalArgumentException e) { return fail(source, "command.calibrate.invalid", e.getMessage()); }
        if (specs.isEmpty()) return fail(source, "command.calibrate.empty");

        VillagerData data = villager.getVillagerData();
        String problem = CalibrationService.problem(data);
        if (!problem.isEmpty()) { source.sendError(VtpText.chatLine(problem)); return 0; }
        var matches = CalibrationService.search(villager.getUUID(), data, specs);
        if (matches.isEmpty()) return specs.size() == 1 ? fail(source, "command.calibrate.no_round", PredictionEngine.getMaxRerolls())
                : fail(source, "command.calibrate.no_rounds", specs.size(), PredictionEngine.getMaxRerolls());
        if (matches.size() == 1) return apply(source, villager, matches.getFirst());
        return say(source, "command.calibrate.matches", String.join(", ", matches.stream().map(String::valueOf).toList()));
    }
    private static int confirmCalibrate(FabricClientCommandSource source, int round) {
        Villager villager = villager(source, "command.calibrate.same");
        return villager == null ? 0 : apply(source, villager, round);
    }
    private static int apply(FabricClientCommandSource source, Villager villager, int round) {
        return CalibrationService.confirm(villager.getUUID(), villager.getVillagerData(), round)
                ? say(source, "command.calibrate.done", String.valueOf(round)) : fail(source, "command.calibrate.stale");
    }
}
