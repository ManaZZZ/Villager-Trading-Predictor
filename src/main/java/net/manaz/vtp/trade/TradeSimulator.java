package net.manaz.vtp.trade;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.manaz.vtp.VillagerTradingPredictor;
import net.manaz.vtp.mixin.accessor.*;
import net.manaz.vtp.rng.SimulatedRandomSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import net.minecraft.world.level.storage.loot.functions.EnchantWithLevelsFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetRandomPotionFunction;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** Supported deterministic trade definitions are validated before simulation. */
public final class TradeSimulator {
    /** {@code offer} is what the server would show; {@code tradeDefinition} is null for offers read from the server. */
    public record SimulatedOffer(Holder<VillagerTrade> tradeDefinition, Optional<EnchantmentResult> enchantment, ObservedOffer offer) {}
    public record EnchantmentResult(Holder<Enchantment> enchantment, int level, int additionalCost, int emeraldPrice) {}

    private static RegistryAccess access() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().registryAccess()
                : mc.level.registryAccess();
    }

    public static List<LootItemFunction> getItemModifiers(VillagerTrade trade) {
        return net.manaz.vtp.compat.TradeCompat.modifiers(trade);
    }

    private static void collectModifierJson(JsonElement modifier, JsonArray result) {
        if (modifier.isJsonArray()) {
            modifier.getAsJsonArray().forEach(element -> collectModifierJson(element, result));
        } else if (modifier.isJsonObject()
                && "minecraft:sequence".equals(modifier.getAsJsonObject().get("type").getAsString())
                && !modifier.getAsJsonObject().has("condition")) {
            collectModifierJson(modifier.getAsJsonObject().get("functions"), result);
        } else result.add(modifier);
    }

    private record Definitions(String problem, Map<VillagerTrade, TradeRules> rules) {}
    private static final Map<TradeSet, Definitions> definitions = Collections.synchronizedMap(new IdentityHashMap<>());
    public static void clearCache() { definitions.clear(); }
    private static Definitions definitions(TradeSet set) {
        Definitions known = definitions.get(set);
        if (known == null) {
            Map<VillagerTrade, TradeRules> rules = new IdentityHashMap<>();
            String problem = read(set, rules);
            definitions.put(set, known = new Definitions(problem, problem.isEmpty() ? rules : Map.of()));
        }
        return known;
    }
    private static TradeRules rules(TradeSet set, Holder<VillagerTrade> trade) {
        return definitions(set).rules().getOrDefault(trade.value(), TradeRules.NONE);
    }
    public static String compatibilityProblem(TradeSet set) { return definitions(set).problem(); }

    /** Fills in what each trade does, or returns why the set cannot be simulated exactly. */
    private static String read(TradeSet set, Map<VillagerTrade, TradeRules> rules) {
        if (set.randomSequence().isEmpty()) return tr("problem.sequence");
        try {
            var ops = TradeDataLoader.createSerializationContext(set, JsonOps.INSTANCE);
            if (!net.manaz.vtp.compat.TradeCompat.constantAmount(set, ops))
                return tr("problem.amount");
            for (var holder : TradeDataLoader.getTradesFromSet(set)) {
                JsonObject trade = VillagerTrade.CODEC.encodeStart(ops, holder.value()).getOrThrow().getAsJsonObject();
                Set<String> biomes = Set.of();
                if (trade.has("merchant_predicate")) {
                    biomes = trade.get("merchant_predicate").isJsonObject() ? TradeRules.biomes(trade.getAsJsonObject("merchant_predicate")) : null;
                    if (biomes == null) return tr("problem.conditional");
                }
                for (String field : List.of("max_uses", "xp", "reputation_discount")) {
                    if (trade.has(field) && !trade.get(field).isJsonPrimitive()) return tr("problem.values");
                }
                for (String field : List.of("wants", "additional_wants")) {
                    if (trade.has(field)) {
                        JsonObject cost = trade.getAsJsonObject(field);
                        if (cost.has("count") && !cost.get("count").isJsonPrimitive()) return tr("problem.costs");
                        if (cost.has("components") && cost.getAsJsonObject("components").size() > 0)
                            return tr("problem.cost_components");
                        if (cost.has("count") && cost.get("count").getAsDouble() < 0) return tr("problem.cost");
                    }
                }
                JsonObject gives = trade.getAsJsonObject("gives");
                if (gives.has("components") && gives.getAsJsonObject("components").size() > 0)
                    return tr("problem.output");
                JsonArray functions = new JsonArray();
                JsonElement modifiers = net.manaz.vtp.compat.TradeCompat.modifiersJson(trade);
                if (modifiers != null) collectModifierJson(modifiers, functions);
                int randomFunctions = 0;
                boolean gear = false, filtered = false, dyed = false, potion = false;
                net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure> structure = null;
                String mapName = "";
                List<String> stew = List.of();
                String item = gives.get("id").getAsString();
                for (JsonElement element : functions) {
                    if (!element.isJsonObject()) return tr("problem.referenced");
                    JsonObject function = element.getAsJsonObject();
                    String id = function.get("type").getAsString();
                    if (function.has("condition")) return tr("problem.conditional_modifiers");
                    if (id.equals("minecraft:enchant_randomly")) {
                        randomFunctions++;
                        if (randomFunctions > 1 || !function.has("options"))
                            return tr("problem.enchantment_options");
                        if (!gives.get("id").getAsString().equals("minecraft:enchanted_book")
                                && !gives.get("id").getAsString().equals("minecraft:book")) return tr("problem.not_a_book");
                        if (function.has("only_compatible") && function.get("only_compatible").getAsBoolean())
                            return tr("problem.compatible_only");
                    } else if (id.equals("minecraft:enchant_with_levels")) {
                        randomFunctions++; gear = true;
                        if (randomFunctions > 1 || !function.has("options")) return tr("problem.enchantment_options");
                        if (item.equals("minecraft:book")) return tr("problem.level_books");
                    } else if (id.equals("minecraft:filtered") && gear) {
                        // Discards gear that ended up without an enchantment, which the simulation does as well.
                        JsonObject expected = JsonParser.parseString(
                                "{\"type\":\"minecraft:filtered\",\"item_filter\":{\"items\":\"" + item + "\",\"predicates\":{\"minecraft:enchantments\":[{}]}},\"on_fail\":{\"type\":\"minecraft:discard\"}}").getAsJsonObject();
                        if (!function.equals(expected)) return tr("problem.filter");
                        filtered = true;
                    } else if (id.equals("minecraft:set_random_dyes")) {
                        if (++randomFunctions > 1 || !TradeRules.vanillaDyes(function)) return tr("problem.dyes");
                        dyed = true;
                    } else if (id.equals("minecraft:filtered") && dyed) {
                        if (!TradeRules.discardsWithout(function, item, "minecraft:dyed_color", "{}")) return tr("problem.filter");
                        filtered = true;
                    } else if (id.equals("minecraft:set_random_potion")) {
                        if (++randomFunctions > 1 || !function.has("options")) return tr("problem.potions");
                        potion = true;
                    } else if (id.equals("minecraft:set_stew_effect")) {
                        stew = item.equals("minecraft:suspicious_stew") ? TradeRules.stew(function) : null;
                        if (++randomFunctions > 1 || stew == null) return tr("problem.stew");
                    } else if (id.equals("minecraft:exploration_map")) {
                        structure = TradeRules.structure(function);
                        if (++randomFunctions > 1 || structure == null) return tr("problem.map");
                    } else if (id.equals("minecraft:set_name") && structure != null && mapName.isEmpty()) {
                        mapName = TradeRules.mapName(function);
                        if (mapName == null || !item.equals("minecraft:map")) return tr("problem.name");
                    } else if (id.equals("minecraft:filtered") && structure != null) {
                        // Discards a map without a destination, which refused() accounts for.
                        if (!TradeRules.discardsWithout(function, mapName.isEmpty() ? null : "minecraft:filled_map", "minecraft:map_id", "{}")) return tr("problem.filter");
                        filtered = true;
                    } else if (id.equals("minecraft:filtered") && randomFunctions == 1) {
                        // Only the vanilla postcondition is safe to omit: the supported function always adds a book enchantment.
                        JsonObject expected = JsonParser.parseString(
                                "{\"type\":\"minecraft:filtered\",\"item_filter\":{\"items\":\"minecraft:enchanted_book\",\"predicates\":{\"minecraft:stored_enchantments\":[{}]}},\"on_fail\":{\"type\":\"minecraft:discard\"}}").getAsJsonObject();
                        if (!function.equals(expected)) return tr("problem.filter");
                    } else return tr("problem.modifier", id);
                }
                if (gear) {
                    var function = gearFunction(holder.value()).orElseThrow();
                    if (!filtered) return tr("problem.unfiltered_gear");
                    if (function.vtp$getOptions().isEmpty() || function.vtp$getOptions().get().size() == 0) return tr("problem.no_enchantments");
                    if (net.manaz.vtp.compat.TradeCompat.enchantingLevels(function) == null) return tr("problem.levels");
                } else if (dyed || structure != null) {
                    if (!filtered) return tr("problem.unfiltered");
                } else if (potion) {
                    if (potions(holder.value()).map(options -> options.size() == 0).orElse(true)) return tr("problem.no_potions");
                } else if (stew.isEmpty() && randomFunctions > 0) {
                    var random = getItemModifiers(holder.value()).stream().filter(f -> f instanceof EnchantRandomlyFunction).findFirst().orElseThrow();
                    var options = ((EnchantRandomlyAccessor) random).vtp$getOptions();
                    if (options.isEmpty() || options.get().size() == 0) return tr("problem.no_enchantments");
                }
                rules.put(holder.value(), new TradeRules(biomes, structure, mapName, stew, dyed, potion));
            }
            return "";
        } catch (Exception e) {
            VillagerTradingPredictor.LOGGER.warn("[VTP] Could not validate trade definitions for {}",
                    set.randomSequence().orElseThrow(), e);
            return tr("problem.definitions");
        }
    }

    private static Optional<EnchantWithLevelsAccessor> gearFunction(VillagerTrade trade) {
        return getItemModifiers(trade).stream().filter(f -> f instanceof EnchantWithLevelsFunction)
                .map(f -> (EnchantWithLevelsAccessor) f).findFirst();
    }
    private record Gear(int cost, List<ObservedOffer.Book> enchantments) {}
    /** Vanilla rolls the enchanting level, which is also the surcharge, and then picks enchantments for the item. */
    private static Gear enchantGear(EnchantWithLevelsAccessor function, VillagerTradeAccessor trade, SimulatedRandomSource rng) {
        int[] levels = net.manaz.vtp.compat.TradeCompat.enchantingLevels(function);
        int level = levels[0] >= levels[1] ? levels[0] : levels[0] + rng.nextInt(levels[1] - levels[0] + 1);
        List<EnchantmentInstance> picked = rng.withVanilla(random -> EnchantmentHelper.selectEnchantment(random,
                trade.vtp$getGives().create(), level, function.vtp$getOptions().orElseThrow().stream()));
        return new Gear(function.vtp$includeCost() ? Math.max(0, level) : 0, picked.stream()
                .map(e -> new ObservedOffer.Book(e.enchantment().unwrapKey().orElseThrow().identifier().toString(), e.level()))
                .sorted(Comparator.comparing(ObservedOffer.Book::key)).toList());
    }

    private static Optional<HolderSet<Potion>> potions(VillagerTrade trade) {
        return getItemModifiers(trade).stream().filter(f -> f instanceof SetRandomPotionFunction)
                .findFirst().flatMap(f -> ((SetRandomPotionAccessor) f).vtp$getOptions());
    }
    /** Draws what else is rolled for the item, or null when vanilla would discard it. */
    private static String rollDetail(TradeRules rules, VillagerTrade trade, SimulatedRandomSource rng) {
        if (rules.dyed()) {
            int count = 1;
            for (int i = 0; i < 2; i++) if (rng.nextFloat() < 0.75f) count++;
            List<DyeColor> dyes = new ArrayList<>();
            for (int i = 0; i < count; i++) dyes.add(DyeColor.VALUES.get(rng.nextInt(DyeColor.VALUES.size())));
            var color = DyedItemColor.applyDyes(((VillagerTradeAccessor) (Object) trade).vtp$getGives().create(), dyes).get(DataComponents.DYED_COLOR);
            return color == null ? null : ObservedOffer.color(color.rgb());
        }
        if (rules.potion()) {
            var options = potions(trade).orElseThrow();
            return options.get(rng.nextInt(options.size())).unwrapKey().orElseThrow().identifier().toString();
        }
        if (!rules.stew().isEmpty()) return rules.stew().get(rng.nextInt(rules.stew().size()));
        return rules.mapName();
    }

    public static boolean dependsOnBiome(TradeSet set) { return definitions(set).rules().values().stream().anyMatch(r -> !r.biomes().isEmpty()); }
    public static boolean sellsMaps(TradeSet set) { return definitions(set).rules().values().stream().anyMatch(r -> r.structure() != null); }
    /** The villager biomes that may offer this trade; empty when all of them may. */
    public static Set<String> biomes(TradeSet set, Holder<VillagerTrade> trade) { return rules(set, trade).biomes(); }
    /**
     * Trades that a villager from this biome can never offer. Vanilla still draws them, finds out, and draws again,
     * so they change the sequence even though they are never seen.
     */
    public static Set<Holder<VillagerTrade>> refused(TradeSet set, String biome,
            java.util.function.Predicate<net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure>> exists) {
        Set<Holder<VillagerTrade>> result = new HashSet<>();
        for (var trade : TradeDataLoader.getTradesFromSet(set)) {
            var rules = rules(set, trade);
            if (!rules.biomes().isEmpty() && !rules.biomes().contains(biome)
                    || rules.structure() != null && !exists.test(rules.structure())) result.add(trade);
        }
        return Set.copyOf(result);
    }

    public static List<SimulatedOffer> simulateTradeRound(TradeSet set, SimulatedRandomSource rng,
                                                          Collection<Holder<VillagerTrade>> refused) {
        List<Holder<VillagerTrade>> pool = new ArrayList<>(TradeDataLoader.getTradesFromSet(set));
        int amount = set.calculateNumberOfTrades(null);
        List<SimulatedOffer> result = new ArrayList<>();
        while (result.size() < amount && !pool.isEmpty()) {
            int index = rng.nextInt(pool.size());
            Holder<VillagerTrade> trade = set.allowDuplicates() ? pool.get(index) : pool.remove(index);
            if (refused.contains(trade)) {
                if (set.allowDuplicates()) pool.remove(index);
                continue;
            }
            var acc = (VillagerTradeAccessor) (Object) trade.value();
            var rules = rules(set, trade);
            var function = getItemModifiers(trade.value()).stream()
                    .filter(f -> f instanceof EnchantRandomlyFunction).findFirst();
            Optional<EnchantmentResult> enchantment = Optional.empty();
            if (function.isPresent()) {
                var random = (EnchantRandomlyAccessor) function.get();
                var options = random.vtp$getOptions().orElseThrow();
                Holder<Enchantment> ench = options.get(rng.nextInt(options.size()));
                int min = ench.value().getMinLevel(), max = ench.value().getMaxLevel();
                int level = min >= max ? min : min + rng.nextInt(max - min + 1);
                int cost = random.vtp$includeCost() ? 2 + rng.nextInt(5 + level * 10) + 3 * level : 0;
                if (acc.vtp$getDoubleTradePriceEnchantments().filter(s -> s.contains(ench)).isPresent()) cost *= 2;
                enchantment = Optional.of(new EnchantmentResult(ench, level, cost, acc.vtp$getWants().toItemCost(null, cost).count()));
            }
            var gear = gearFunction(trade.value()).map(f -> enchantGear(f, acc, rng));
            if (gear.isPresent() && gear.get().enchantments().isEmpty()) {
                // No enchantment fits this level: vanilla discards the item and draws another trade.
                if (set.allowDuplicates()) pool.remove(index);
                continue;
            }
            String detail = rollDetail(rules, trade.value(), rng);
            if (detail == null) {
                if (set.allowDuplicates()) pool.remove(index);
                continue;
            }
            int extra = gear.map(Gear::cost).orElse(enchantment.map(EnchantmentResult::additionalCost).orElse(0));
            if (acc.vtp$getWants().toItemCost(null, extra).count() < 1
                    || acc.vtp$getAdditionalWants().filter(c -> c.toItemCost(null, 0).count() < 1).isPresent()) {
                if (set.allowDuplicates()) pool.remove(index);
                continue;
            }
            result.add(new SimulatedOffer(trade, enchantment, describe(trade, enchantment, extra, gear.map(Gear::enchantments).orElse(List.of()), detail)));
        }
        return List.copyOf(result);
    }

    public static List<ObservedOffer> fingerprint(List<SimulatedOffer> offers) {
        return offers.stream().map(SimulatedOffer::offer).toList();
    }
    /** A trade as listed in the definitions, without anything that is rolled per villager. */
    public static ObservedOffer describe(TradeSet set, Holder<VillagerTrade> trade) { return describe(trade, Optional.empty(), 0, List.of(), rules(set, trade).mapName()); }
    /** The offer vanilla builds from a supported definition, before discounts. */
    private static ObservedOffer describe(Holder<VillagerTrade> trade, Optional<EnchantmentResult> enchantment, int extra,
                                          List<ObservedOffer.Book> enchantments, String detail) {
        var acc = (VillagerTradeAccessor) (Object) trade.value();
        var wants = acc.vtp$getWants().toItemCost(null, extra);
        var second = acc.vtp$getAdditionalWants().map(c -> c.toItemCost(null, 0).itemStack());
        List<ObservedOffer.Book> books = enchantment.map(e ->
                List.of(new ObservedOffer.Book(e.enchantment().unwrapKey().orElseThrow().identifier().toString(), e.level()))).orElse(List.of());
        String result = enchantment.isPresent() ? "minecraft:enchanted_book"
                : acc.vtp$getGives().item().value() == Items.MAP && !detail.isEmpty() ? "minecraft:filled_map"
                : BuiltInRegistries.ITEM.getKey(acc.vtp$getGives().item().value()).toString();
        return new ObservedOffer(result, acc.vtp$getGives().count(),
                BuiltInRegistries.ITEM.getKey(wants.itemStack().getItem()).toString(), wants.count(),
                second.map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString()).orElse("minecraft:air"),
                second.map(s -> s.getCount()).orElse(0), books, enchantments, detail);
    }
    public static boolean sellsBooks(Holder<VillagerTrade> trade) {
        return getItemModifiers(trade.value()).stream().anyMatch(f -> f instanceof EnchantRandomlyFunction);
    }
    /** Lowest and highest price of enchanted gear, or null for other trades. The enchanting level is added to the listed price. */
    public static int[] gearPrices(Holder<VillagerTrade> trade) {
        var function = gearFunction(trade.value()).orElse(null);
        int[] levels = function == null ? null : net.manaz.vtp.compat.TradeCompat.enchantingLevels(function);
        if (levels == null) return null;
        var wants = ((VillagerTradeAccessor) (Object) trade.value()).vtp$getWants();
        boolean extra = function.vtp$includeCost();
        return new int[]{wants.toItemCost(null, extra ? levels[0] : 0).count(), wants.toItemCost(null, extra ? levels[1] : 0).count()};
    }
    /** Every villager at this tier offers the same trades, so there is nothing to wait for. Anything rolled always differs. */
    public static boolean alwaysOffersAll(TradeSet set, Collection<Holder<VillagerTrade>> refused) {
        var offered = TradeDataLoader.getTradesFromSet(set).stream().filter(t -> !refused.contains(t)).toList();
        return !set.allowDuplicates() && set.calculateNumberOfTrades(null) >= offered.size() && offered.stream().noneMatch(t -> {
            var rules = rules(set, t);
            return sellsBooks(t) || gearFunction(t.value()).isPresent() || rules.dyed() || rules.potion() || !rules.stew().isEmpty();
        });
    }

    public static List<SimulatedOffer> fromObserved(List<ObservedOffer> observations) {
        List<SimulatedOffer> result = new ArrayList<>();
        var registry = access().lookupOrThrow(Registries.ENCHANTMENT);
        for (var offer : observations) {
            if (offer.books().isEmpty()) result.add(new SimulatedOffer(null, Optional.empty(), offer));
            for (var book : offer.books()) registry.get(ResourceKey.create(Registries.ENCHANTMENT, Identifier.parse(book.key())))
                    .ifPresent(ench -> result.add(new SimulatedOffer(null, Optional.of(
                            new EnchantmentResult(ench, book.level(), offer.basePrice(), offer.basePrice())), offer)));
        }
        return List.copyOf(result);
    }
}
