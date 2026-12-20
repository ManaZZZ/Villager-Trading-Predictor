package net.manaz.vtp.trade;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.List;

/** Immutable server observation. Demand, discounts and uses are deliberately not part of identity. */
public record ObservedOffer(String result, int count, String costA, int basePrice,
                            String costB, int countB, List<Book> books, List<Book> enchantments, String detail) {
    public record Book(String key, int level) {}
    /**
     * {@code books} are stored in an enchanted book, {@code enchantments} are on the item itself. {@code detail} is whatever else
     * tells two such items apart: a potion, a stew effect, a #RRGGBB dye or the name of a map. Older saves lack the last two.
     */
    public ObservedOffer {
        enchantments = enchantments == null ? List.of() : List.copyOf(enchantments);
        detail = detail == null ? "" : detail;
    }
    public ObservedOffer(String result, int count, String costA, int basePrice, String costB, int countB, List<Book> books) {
        this(result, count, costA, basePrice, costB, countB, books, List.of(), "");
    }
    /** Offers saved by an older version, completed from the same villager's offers as received now. */
    public static List<ObservedOffer> complete(List<ObservedOffer> saved, List<ObservedOffer> received) {
        return saved.stream().map(old -> !old.enchantments().isEmpty() || !old.detail().isEmpty() ? old
                : received.stream().filter(o -> new ObservedOffer(o.result(), o.count(), o.costA(), o.basePrice(), o.costB(), o.countB(), o.books()).equals(old))
                        .findFirst().orElse(old)).toList();
    }

    public static ObservedOffer from(MerchantOffer offer) {
        ItemStack result = offer.getResult();
        return new ObservedOffer(id(result), result.getCount(), id(offer.getBaseCostA()),
                offer.getBaseCostA().getCount(), id(offer.getCostB()), offer.getCostB().getCount(),
                list(result.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)),
                list(result.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY)), detail(result));
    }
    private static String detail(ItemStack stack) {
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) return potion.potion().get().unwrapKey().orElseThrow().identifier().toString();
        var dye = stack.get(DataComponents.DYED_COLOR);
        if (dye != null) return color(dye.rgb());
        var stew = stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
        if (stew != null && !stew.effects().isEmpty()) return stew.effects().getFirst().effect().unwrapKey().orElseThrow().identifier().toString();
        // The map's own number differs for every villager, so only its name counts.
        return stack.is(Items.FILLED_MAP) && stack.get(DataComponents.ITEM_NAME) instanceof Component name
                && name.getContents() instanceof TranslatableContents text ? text.getKey() : "";
    }
    static String color(int rgb) { return String.format(java.util.Locale.ROOT, "#%06X", rgb & 0xFFFFFF); }
    private static List<Book> list(ItemEnchantments enchantments) {
        return enchantments.keySet().stream()
                .map(h -> new Book(h.unwrapKey().orElseThrow().identifier().toString(), enchantments.getLevel(h)))
                .sorted(java.util.Comparator.comparing(Book::key)).toList();
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static List<ObservedOffer> copyOf(List<MerchantOffer> offers) {
        return offers.stream().map(ObservedOffer::from).toList();
    }
}
