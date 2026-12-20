package net.manaz.vtp.gui;

import net.minecraft.world.item.*;
import java.util.IdentityHashMap;
import java.util.Map;

/** Lazy creation avoids touching item components during early config loading. */
public final class VtpIcons {
    private static final Map<Item, ItemStack> CACHE = new IdentityHashMap<>();
    private VtpIcons() {}
    public static ItemStack of(Item item) { return CACHE.computeIfAbsent(item, ItemStack::new); }
    public static ItemStack book() { return of(Items.ENCHANTED_BOOK); }
    private static final Map<Item, ItemStack> ENCHANTED = new IdentityHashMap<>();
    /** The same icon with the enchantment glint. */
    public static ItemStack enchanted(Item item) {
        return ENCHANTED.computeIfAbsent(item, value -> {
            var stack = new ItemStack(value);
            stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            return stack;
        });
    }
    private static final Map<String, ItemStack> DETAILED = new java.util.LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ItemStack> e) { return size() > 256; }
    };
    /** The item as the villager offers it: dyed, filled with a potion, or named after a place. */
    public static ItemStack detailed(Item item, String detail) {
        return DETAILED.computeIfAbsent(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item) + " " + detail, ignored -> {
            var stack = new ItemStack(item);
            if (detail.startsWith("#")) stack.set(net.minecraft.core.component.DataComponents.DYED_COLOR,
                    new net.minecraft.world.item.component.DyedItemColor(Integer.parseInt(detail.substring(1), 16)));
            else if (item == Items.FILLED_MAP) stack.set(net.minecraft.core.component.DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.translatable(detail));
            else if (item == Items.TIPPED_ARROW) return net.minecraft.core.registries.BuiltInRegistries.POTION.get(net.minecraft.resources.Identifier.parse(detail))
                    .map(potion -> net.minecraft.world.item.alchemy.PotionContents.createItemStack(item, potion)).orElse(stack);
            return stack;
        });
    }
    public static ItemStack profession(String id) {
        return of(switch (id) {
            case "armorer" -> Items.BLAST_FURNACE;
            case "butcher" -> Items.SMOKER;
            case "cartographer" -> Items.CARTOGRAPHY_TABLE;
            case "cleric" -> Items.BREWING_STAND;
            case "farmer" -> Items.COMPOSTER;
            case "fisherman" -> Items.BARREL;
            case "fletcher" -> Items.FLETCHING_TABLE;
            case "leatherworker" -> Items.CAULDRON;
            case "mason" -> Items.STONECUTTER;
            case "shepherd" -> Items.LOOM;
            case "toolsmith" -> Items.SMITHING_TABLE;
            case "weaponsmith" -> Items.GRINDSTONE;
            default -> Items.LECTERN;
        });
    }
}