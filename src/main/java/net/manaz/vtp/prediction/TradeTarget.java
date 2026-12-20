package net.manaz.vtp.prediction;

import net.manaz.vtp.trade.TradeSimulator;
import net.minecraft.world.item.ItemStack;

/** Something the user wants a villager to offer: an enchanted book from any tier, or one exact trade. */
public sealed interface TradeTarget permits EnchantmentTarget, ItemTarget {
    boolean matches(TradeSimulator.SimulatedOffer offer);
    String label();
    ItemStack icon();
}
