package net.manaz.vtp.render;

import net.manaz.vtp.gui.VtpIcons;
import net.manaz.vtp.gui.VtpUi;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.trade.TradeSimulator;
import net.manaz.vtp.trade.TradeText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** A coherent view published after prediction preparation, never assembled during a draw. */
public record HudView(UUID uuid, String profession, ItemStack icon, String target, String result, int price, boolean found,
                      String warning, List<Row> trades, List<Row> levels, boolean locked, boolean tracking) {
    /** Book rows have no icon; they are all the same item. {@code full} is the wording where there is more room. */
    public record Row(String label, String text, int price, boolean match, boolean forecast, ItemStack icon, String full) {
        public Row(String label, String text, int price, boolean match, boolean forecast, ItemStack icon) {
            this(label, text, price, match, forecast, icon, text);
        }
        public Row(String label, String text, int price, boolean match, boolean forecast) {
            this(label, text, price, match, forecast, ItemStack.EMPTY);
        }
        /** A tier whose trades the mod cannot work out; a status, not an offer. */
        public boolean unavailable() { return text.equals(tr("hud.unavailable")); }
    }
    private static HudView current;
    private static Boolean preview;
    public static HudView current() { return current; }
    /** An unsaved choice from the HUD settings screen, or null to follow the saved one. */
    public static void previewAllTrades(Boolean all) { preview = all; }

    /** Pending generation occupies Current, so numbered rerolls always begin at +1. */
    public static int futureIndex(boolean pending, int rerolls) {
        return rerolls - (pending ? 0 : 1);
    }
    /** Librarians list only books unless asked otherwise. Nobody else sells any, so they always list everything. */
    public static boolean showsAll(Holder<VillagerProfession> profession) {
        return (preview != null ? preview : VillagerHudRenderer.isAllTrades()) || !PredictionEngine.sellsBooks(profession);
    }
    public static String numeral(int tier) {
        return switch (tier) { case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; default -> "V"; };
    }
    public static String ordinal(int n) {
        int tens = n % 100;
        return n + (tens >= 11 && tens <= 13 ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; });
    }
    /** "Next mason to reach IV", "3rd mason to reach IV". */
    public static String tierText(String profession, int tier, int index) {
        // The last two are for languages that write ordinals or professions differently.
        return tr(index == 0 ? "hud.tier_next" : "hud.tier_nth", ordinal(index + 1), profession.toLowerCase(Locale.ROOT), numeral(tier), index + 1, profession);
    }

    /** One target's outcome. Rerolls come first because they are far cheaper than levelling another villager. */
    private record Outcome(TradeTarget target, int rank, int count, String text, Optional<TradeSimulator.SimulatedOffer> offer) {
        static final int AVAILABLE = 0, REROLL = 1, TIER = 2, MISSING = 3;
        boolean found() { return rank < MISSING; }
        boolean better(Outcome other) { return other == null || rank < other.rank || rank == other.rank && count < other.count; }
    }
    private static Outcome outcome(long seed, UUID uuid, net.minecraft.world.entity.npc.villager.VillagerData data,
                                   TradeTarget target, String profession, boolean locked) {
        var rerolls = PredictionEngine.predictForVillager(seed, uuid, data, target);
        if (rerolls.found()) {
            int count = rerolls.rerollsNeeded().orElseThrow();
            return new Outcome(target, count == 0 ? Outcome.AVAILABLE : Outcome.REROLL, count,
                    count == 0 ? tr("hud.available") : tr(count == 1 ? "hud.reroll" : "hud.rerolls", count),
                    rerolls.targetRollOffers().stream().filter(target::matches).findFirst());
        }
        var tier = PredictionEngine.predictTier(seed, data, target);
        if (tier.isPresent() && tier.get().offer().isPresent()) {
            var found = tier.get();
            return new Outcome(target, Outcome.TIER, found.index(), found.always() ? tr("hud.always", numeral(found.tier()))
                    : tierText(profession, found.tier(), found.index()), found.offer());
        }
        var never = target instanceof ItemTarget wanted ? PredictionEngine.neverOffered(data, wanted) : Optional.<String>empty();
        String text = never.isPresent() ? never.get()
                : target instanceof ItemTarget item && item.tier() > 1
                ? !PredictionEngine.compatibilityProblem(data.profession(), item.tier()).isEmpty() ? tr("hud.unavailable")
                        : tier.isEmpty() ? tr("hud.waiting") : tr("hud.over_villagers", tier.get().searched())
                : locked ? tr("hud.locked")
                : rerolls.maxRerollsSearched() > 0 ? tr("hud.over_rerolls", rerolls.maxRerollsSearched()) : tr("hud.waiting");
        return new Outcome(target, Outcome.MISSING, 0, text, Optional.empty());
    }

    /** Everything a view is made from. Targets, offers, alignment and language all count as a new revision. */
    private record Key(UUID uuid, net.minecraft.world.entity.npc.villager.VillagerData data, OptionalLong seed, long revision, boolean prepared, long observations,
                       boolean all, boolean roman, boolean ready, boolean browsed, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {}
    private static Key key;

    /** Publishes a new view, unless it would be the same as the last one. */
    public static void tick() {
        var mc = Minecraft.getInstance();
        UUID uuid = VillagerTracker.getLastVillagerUuid();
        var dataOpt = VillagerTracker.getLastVillagerData();
        if (mc.level == null || uuid == null || dataOpt.isEmpty()) { current = null; key = null; return; }
        var data = dataOpt.get();
        var next = new Key(uuid, data, SeedProvider.getSeed(), PredictionEngine.revision(), PredictionEngine.prepared(uuid), VillagerTracker.observationRevision(uuid),
                showsAll(data.profession()), VillagerHudRenderer.isRomanNumerals(), SingleplayerSequences.ready(uuid), SingleplayerSequences.browsed(), mc.level.dimension());
        if (next.equals(key)) return;
        key = next;
        if (data.profession().is(VillagerProfession.NONE) || data.profession().is(VillagerProfession.NITWIT)) {
            current = null; return;
        }
        String professionId = VillagerTracker.professionId(data.profession()), profession = VtpUi.profession(professionId);
        boolean locked = data.level() > 1 || VillagerTracker.isTradeLocked(uuid), all = showsAll(data.profession());
        if (!SeedProvider.hasSeed()) {
            var observed = VillagerTracker.getCurrentOffers(uuid);
            current = new HudView(uuid, professionId, VtpIcons.book(), tr("hud.no_seed"), tr("hud.set_seed"), -1, false, "",
                    observed.map(offers -> rows(locked ? "" : "Current", offers, false, all)).orElse(List.of()), List.of(), locked, !VillagerHudRenderer.getTargets().isEmpty());
            return;
        }
        long seed = SeedProvider.getSeed().orElseThrow();
        Outcome best = null;
        for (var target : VillagerHudRenderer.getTargets()) {
            if (!PredictionEngine.relevant(data.profession(), target)) continue;
            var outcome = outcome(seed, uuid, data, target, profession, locked);
            if (outcome.better(best)) best = outcome;
        }
        boolean books = PredictionEngine.sellsBooks(data.profession());
        boolean uncertain = VillagerTracker.isUncertain(data) || best != null && best.rank() == Outcome.TIER
                && !PredictionEngine.predictTier(seed, data, best.target()).filter(t -> t.always() || VillagerTracker.isSynchronized(data.profession(), t.tier())).isPresent();
        boolean unsupported = !PredictionEngine.compatibilityProblem(data.profession(), data.level()).isEmpty();
        String warning = unsupported ? tr("hud.forecast_unavailable") : uncertain ? tr("hud.check") : "";
        var future = locked ? List.<List<TradeSimulator.SimulatedOffer>>of()
                : PredictionEngine.getForecastRounds(seed, data, data.level(), 5);
        var actual = VillagerTracker.getCurrentOffers(uuid);
        boolean pending = VillagerTracker.isAwaitingOffers(uuid);
        List<Row> trades = new ArrayList<>();
        if (locked) {
            trades.addAll(actual.map(offers -> rows("", offers, false, all))
                    .orElse(List.of(new Row("", tr("hud.open"), -1, false, false))));
        } else {
            trades.addAll(rows("Current", actual.orElseGet(() -> pending && !future.isEmpty() ? future.getFirst() : null),
                    actual.isEmpty(), all));
            // Full rounds take more rows, so they look one reroll less far ahead. A fixed pool has no rerolls to show.
            boolean fixed = PredictionEngine.alwaysOffersAll(data, data.level());
            for (int reroll = 1; reroll <= (unsupported || fixed ? 0 : all ? 2 : 3); reroll++) {
                int index = futureIndex(pending, reroll);
                trades.addAll(rows("+" + reroll, index < future.size() ? future.get(index) : null, true, all));
            }
        }
        List<Row> levels = new ArrayList<>();
        // A locked villager's current offers already include every unlocked tier.
        // Keep only future tiers below that list so observed books aren't repeated.
        boolean predicted = false;
        for (int level = locked ? data.level() + 1 : 2; level <= 5; level++) {
            String label = numeral(level);
            var observed = VillagerTracker.getSavedLevelTrades(uuid, level);
            if (observed.isPresent()) levels.addAll(rows(label, observed.get(), false, all));
            else if (VillagerTracker.hasSavedLevel(uuid, level)) {
                var saved = VillagerTracker.getSavedLevelOffers(uuid, level);
                if (saved.isEmpty()) levels.add(new Row(label, "—", -1, false, false));
                for (var e : saved) {
                    boolean match = VillagerHudRenderer.getTargets().stream().anyMatch(t -> t instanceof EnchantmentTarget book
                            && book.matchesKey(e.enchantmentKey(), e.enchantmentLevel(), e.additionalCost()));
                    levels.add(new Row(label, VtpUi.enchantment(e.enchantmentKey()) + " " + VillagerHudRenderer.fmtLvl(e.enchantmentLevel()),
                            e.additionalCost(), match, false));
                }
            } else if (level <= data.level() && !(level == data.level() && pending)) {
                levels.add(new Row(label, tr("not_observed"), -1, false, false));
            } else if (!PredictionEngine.compatibilityProblem(data.profession(), level).isEmpty()) {
                levels.add(new Row(label, tr("hud.unavailable"), -1, false, true));
                continue;
            } else {
                var rounds = PredictionEngine.getForecastRounds(seed, data, level, 1);
                levels.addAll(rows(label, rounds.isEmpty() ? null : rounds.getFirst(), true, all));
            }
            predicted = true;
        }
        // A panel that only says "can't be predicted" five times is not worth its space.
        if (!predicted) levels.clear();
        String target = best == null ? tr("hud.no_target") : best.target().label();
        String result = best != null ? best.text() : books ? tr("hud.add_target") : tr("hud.pick_trade");
        int price = best == null ? -1 : best.offer().map(HudView::price).orElse(-1);
        current = new HudView(uuid, professionId, best == null ? books ? VtpIcons.book() : VtpIcons.of(net.minecraft.world.item.Items.TARGET)
                : best.target().icon(), target, result, price, best != null && best.found(), warning,
                List.copyOf(trades), List.copyOf(levels), locked, best != null);
    }
    private static int price(TradeSimulator.SimulatedOffer offer) {
        return offer.enchantment().map(TradeSimulator.EnchantmentResult::emeraldPrice).orElseGet(() -> TradeText.price(offer.offer()));
    }
    private static boolean tracked(TradeSimulator.SimulatedOffer offer) {
        return VillagerHudRenderer.getTargets().stream().anyMatch(t -> t.matches(offer));
    }

    public static List<Row> rows(String label, List<TradeSimulator.SimulatedOffer> offers, boolean forecast, boolean all) {
        if (!all || offers == null || offers.isEmpty()) return bookRows(label, offers, forecast);
        return offers.stream().map(o -> {
            if (o.enchantment().isPresent()) return new Row(label, book(o.enchantment().get()), price(o), tracked(o), forecast, VtpIcons.book());
            return new Row(label, TradeText.brief(o.offer()), price(o), tracked(o), forecast, TradeText.icon(o.offer()), TradeText.full(o.offer()));
        }).toList();
    }
    private static String book(TradeSimulator.EnchantmentResult e) {
        return e.enchantment().value().description().getString() + " " + VillagerHudRenderer.fmtLvl(e.level());
    }
    /** Each book keeps its own name, base price and target match; no comma-joined rows. */
    public static List<Row> bookRows(String label, List<TradeSimulator.SimulatedOffer> offers, boolean forecast) {
        if (offers == null) return List.of(new Row(label, "…", -1, false, forecast));
        var books = offers.stream().filter(o -> o.enchantment().isPresent()).toList();
        if (books.isEmpty()) return List.of(new Row(label, "—", -1, false, forecast));
        return books.stream().map(o -> new Row(label, book(o.enchantment().orElseThrow()), price(o), tracked(o), forecast)).toList();
    }
}
