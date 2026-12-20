package net.manaz.vtp.trade;

import com.google.gson.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import java.util.*;

/**
 * What a trade does besides swapping fixed items, read from its definition. {@code biomes} is empty when every villager
 * may offer it; {@code structure} is what an explorer map needs to lead to; {@code mapName} tells filled maps apart
 * where they are all the same item.
 */
record TradeRules(Set<String> biomes, TagKey<Structure> structure, String mapName, List<String> stew, boolean dyed, boolean potion) {
    static final TradeRules NONE = new TradeRules(Set.of(), null, "", List.of(), false, false);

    /** Vanilla uses one to three dyes; both spellings of that roll. */
    private static final List<JsonElement> DYE_COUNT = List.of(
            JsonParser.parseString("{\"type\":\"minecraft:sum\",\"summands\":[1.0,{\"type\":\"minecraft:binomial\",\"n\":2.0,\"p\":0.75}]}"),
            JsonParser.parseString("{\"type\":\"minecraft:add\",\"inputs\":[1,{\"type\":\"minecraft:binomial\",\"n\":2,\"p\":0.75}]}"));
    static boolean vanillaDyes(JsonObject function) { return DYE_COUNT.contains(function.get("number_of_dyes")); }

    /** Vanilla's check that the roll worked. {@code item} null accepts a filter that names no item. */
    static boolean discardsWithout(JsonObject function, String item, String component, String value) {
        JsonObject expected = JsonParser.parseString("{\"type\":\"minecraft:filtered\",\"item_filter\":{\"predicates\":{\"" + component + "\":" + value
                + "}},\"on_fail\":{\"type\":\"minecraft:discard\"}}").getAsJsonObject();
        if (item != null) expected.getAsJsonObject("item_filter").addProperty("items", item);
        return function.equals(expected);
    }
    /** The villager biomes a condition allows, or null when it asks for anything else. */
    static Set<String> biomes(JsonObject condition) {
        JsonElement type = condition.has("type") ? condition.get("type") : condition.get("condition");
        if (condition.size() != 3 || type == null || !type.getAsString().equals("minecraft:entity_properties")
                || !condition.has("entity") || !condition.get("entity").getAsString().equals("this")
                || !(condition.get("predicate") instanceof JsonObject entity) || entity.size() != 1) return null;
        JsonElement inner = entity.has("predicates") ? entity.get("predicates") : entity.get("minecraft:predicates");
        if (!(inner instanceof JsonObject predicates) || predicates.size() != 1 || !predicates.has("minecraft:villager/variant")) return null;
        JsonElement value = predicates.get("minecraft:villager/variant");
        Set<String> result = new LinkedHashSet<>();
        for (JsonElement one : value.isJsonArray() ? value.getAsJsonArray().asList() : List.of(value)) {
            if (!one.isJsonPrimitive() || one.getAsString().startsWith("#")) return null;
            result.add(one.getAsString());
        }
        return result.isEmpty() ? null : Collections.unmodifiableSet(result);
    }
    /** Older versions write the structure tag without a #. */
    static TagKey<Structure> structure(JsonObject function) {
        JsonElement value = function.get("destination");
        if (value == null || !value.isJsonPrimitive()) return null;
        String id = value.getAsString();
        return TagKey.create(Registries.STRUCTURE, Identifier.parse(id.startsWith("#") ? id.substring(1) : id));
    }
    /** The translation key of a renamed map, or null for any other name. */
    static String mapName(JsonObject function) {
        return function.size() == 3 && function.has("target") && function.get("target").getAsString().equals("item_name")
                && function.get("name") instanceof JsonObject name && name.size() == 1 && name.has("translate") ? name.get("translate").getAsString() : null;
    }
    /** Effects in drawing order, or null when a duration is rolled too. */
    static List<String> stew(JsonObject function) {
        List<String> result = new ArrayList<>();
        if (function.get("effects") instanceof JsonArray effects) for (JsonElement element : effects) {
            JsonObject effect = element.getAsJsonObject();
            if (!effect.has("duration") || !effect.get("duration").isJsonPrimitive()) return null;
            result.add(effect.get("type").getAsString());
        }
        return result.isEmpty() ? null : List.copyOf(result);
    }
}
