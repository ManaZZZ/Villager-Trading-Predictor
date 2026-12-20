package net.manaz.vtp.trade;

import net.manaz.vtp.gui.VtpIcons;
import net.manaz.vtp.gui.VtpUi;
import net.manaz.vtp.render.VillagerHudRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import static net.manaz.vtp.VtpText.tr;

/** Short wording for a trade: what you buy, or "Sell" and what you hand over. Prices are always emeralds. */
public final class TradeText {
    private static final String EMERALD = "minecraft:emerald";
    private TradeText() {}
    private static Item item(String id) { return BuiltInRegistries.ITEM.getValue(Identifier.parse(id)); }
    private static boolean sells(String result) { return result.equals(EMERALD); }

    public static String name(String costA, String result) {
        String name = VtpIcons.of(item(sells(result) ? costA : result)).getHoverName().getString();
        return sells(result) ? tr("trade.sell", name) : name;
    }
    /** The item that tells trades apart at a glance; never the emerald they all share. */
    public static ItemStack icon(String costA, String result) { return VtpIcons.of(item(sells(result) ? costA : result)); }

    /** {@code detail} names the arrow or map; see {@link ObservedOffer}. */
    public static String name(String costA, String result, String detail) {
        if (detail.isEmpty() || sells(result)) return name(costA, result);
        // Vanilla gives every strength and length of a potion the same name.
        String path = detail.substring(detail.indexOf(':') + 1);
        String name = icon(costA, result, detail).getHoverName().getString();
        return path.startsWith("long_") ? tr("trade.long", name) : path.startsWith("strong_") ? tr("trade.strong", name) : name;
    }
    public static ItemStack icon(String costA, String result, String detail) {
        return detail.isEmpty() || sells(result) ? icon(costA, result) : VtpIcons.detailed(item(result), detail);
    }
    private static String text(ObservedOffer offer) {
        int count = sells(offer.result()) ? offer.basePrice() : offer.count();
        return name(offer.costA(), offer.result(), offer.detail()) + (count > 1 ? " ×" + count : "");
    }
    /** What was rolled for this villager; the icon already names the item. A dye is left to the icon as well. */
    private static String rolled(ObservedOffer offer) {
        if (!offer.enchantments().isEmpty()) return enchantments(offer);
        return offer.result().equals("minecraft:suspicious_stew") && !offer.detail().isEmpty() ? BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(offer.detail()))
                .map(effect -> effect.value().getDisplayName().getString()).orElse("") : "";
    }
    /** For the HUD, where an icon stands next to it. */
    public static String brief(ObservedOffer offer) { String rolled = rolled(offer); return rolled.isEmpty() ? text(offer) : rolled; }
    /** For lists with room to spell everything out. */
    public static String full(ObservedOffer offer) {
        String rolled = offer.detail().startsWith("#") ? offer.detail() : rolled(offer);
        return text(offer) + (rolled.isEmpty() ? "" : " · " + rolled);
    }
    public static ItemStack icon(ObservedOffer offer) {
        if (!offer.detail().isEmpty()) return icon(offer.costA(), offer.result(), offer.detail());
        return offer.enchantments().isEmpty() ? icon(offer.costA(), offer.result()) : VtpIcons.enchanted(item(offer.result()));
    }
    /** "Sharpness 2, Unbreaking 1" for enchanted gear, whose icon already names the item. */
    private static String enchantments(ObservedOffer offer) {
        return String.join(", ", offer.enchantments().stream()
                .map(e -> VtpUi.enchantment(e.key()) + " " + VillagerHudRenderer.fmtLvl(e.level())).toList());
    }
    /** Emeralds paid, or received when selling; -1 for a trade without emeralds. */
    public static int price(ObservedOffer offer) {
        return sells(offer.result()) ? offer.count() : offer.costA().equals(EMERALD) ? offer.basePrice()
                : offer.costB().equals(EMERALD) ? offer.countB() : -1;
    }
}
