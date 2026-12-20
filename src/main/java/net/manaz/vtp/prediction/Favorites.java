package net.manaz.vtp.prediction;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.*;

/**
 * What the player targets again and again, listed first where targets are chosen. Favorites are not targets themselves,
 * and they belong to the game profile rather than to a world.
 */
public final class Favorites {
    private static final Set<TradeTarget> all = new LinkedHashSet<>();
    private Favorites() {}
    public static List<TradeTarget> all() { return List.copyOf(all); }
    public static void set(Collection<? extends TradeTarget> favorites) { all.clear(); all.addAll(favorites); }
    public static boolean contains(TradeTarget target) { return all.contains(target); }
    /** An enchantment is a favorite at one level. */
    public static Optional<EnchantmentTarget> of(ResourceKey<Enchantment> enchantment) {
        return all.stream().filter(EnchantmentTarget.class::isInstance).map(EnchantmentTarget.class::cast)
                .filter(book -> book.enchantmentKey().equals(enchantment)).findFirst();
    }
    /** Returns whether the target is a favorite now. */
    public static boolean toggle(TradeTarget target) { return !all.remove(target) && all.add(target); }
}
