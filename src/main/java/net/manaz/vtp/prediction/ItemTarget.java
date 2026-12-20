package net.manaz.vtp.prediction;

import net.manaz.vtp.trade.ObservedOffer;
import net.manaz.vtp.trade.TradeSimulator;
import net.manaz.vtp.trade.TradeText;
import net.minecraft.world.item.ItemStack;

/**
 * One exact trade of a profession tier. Both sides identify it, because selling pumpkins and selling carrots
 * give the same emerald. Amounts are left out: they follow from the trade. {@code detail} names the map where all maps are
 * one item; whatever is rolled per villager is left out.
 */
public record ItemTarget(String profession, int tier, String costA, String costB, String result, String detail) implements TradeTarget {
    public ItemTarget { detail = detail == null ? "" : detail; }
    public ItemTarget(String profession, int tier, String costA, String costB, String result) { this(profession, tier, costA, costB, result, ""); }
    public static ItemTarget of(String profession, int tier, ObservedOffer offer) {
        return new ItemTarget(profession, tier, offer.costA(), offer.costB(), offer.result(),
                offer.result().equals("minecraft:filled_map") ? offer.detail() : "");
    }
    public boolean matches(ObservedOffer offer) {
        return result.equals(offer.result()) && costA.equals(offer.costA()) && costB.equals(offer.costB())
                && (detail.isEmpty() || detail.equals(offer.detail()));
    }
    @Override public boolean matches(TradeSimulator.SimulatedOffer offer) { return matches(offer.offer()); }
    @Override public String label() { return TradeText.name(costA, result, detail); }
    @Override public ItemStack icon() { return TradeText.icon(costA, result, detail); }
}
