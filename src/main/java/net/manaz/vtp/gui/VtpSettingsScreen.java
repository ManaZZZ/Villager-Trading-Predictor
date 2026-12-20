package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;

import net.manaz.vtp.VtpPersistence;
import net.manaz.vtp.mixin.accessor.VillagerTradeAccessor;
import net.manaz.vtp.prediction.*;
import net.manaz.vtp.render.*;
import net.manaz.vtp.seed.SeedProvider;
import net.manaz.vtp.seed.ServerWorlds;
import net.manaz.vtp.trade.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.TradeCost;
import java.util.*;
import java.util.function.*;

import static net.manaz.vtp.VtpText.tr;

/**
 * The HUD, opened up: a tab strip above free-standing HUD panels on one shared grid, with a native Done button.
 * Panels and action buttons are the only frames; rows, tabs and fields sit directly on the panels.
 */
public class VtpSettingsScreen extends VtpMenuScreen {
    private static final int TABS_HEIGHT = 22, LIST_TOP = 22, LIST_BOTTOM = 4, ROW = VtpProfessionPicker.ROW;
    /** Two HUD panels side by side, tall enough for a header and exactly 13 rows: the height of the open villager picker. */
    static final int MAX_WIDTH = 2 * VtpUi.PANEL + VtpUi.GAP, MAX_HEIGHT = TABS_HEIGHT + VtpUi.GAP
            + LIST_TOP + 13 * ROW + LIST_BOTTOM + VtpUi.GAP + VtpUi.CONTROL;

    private enum Tab {
        TARGETS(Items.TARGET), CALIBRATE(Items.COMPASS), SEQUENCE(Items.LECTERN), TRADES(Items.EMERALD), SETTINGS(Items.COMPARATOR);
        final Item icon;
        Tab(Item icon) { this.icon = icon; }
        String label() { return tr("tab." + name().toLowerCase(Locale.ROOT)); }
    }
    private static final String[] PROFESSIONS = {"armorer", "butcher", "cartographer", "cleric", "farmer",
            "fisherman", "fletcher", "leatherworker", "librarian", "mason", "shepherd", "toolsmith", "weaponsmith"};
    private static Tab lastTab = Tab.TARGETS;
    /** The profession Targets and Sequence are about, or null to follow the tracked villager. */
    private static String picked;

    /** What the pages show: the tracked villager, or a picked profession without any particular villager. */
    private record Subject(VillagerData data, UUID villager) {
        String id() { return VillagerTracker.professionId(data.profession()); }
        boolean employed() { return !data.profession().is(VillagerProfession.NONE) && !data.profession().is(VillagerProfession.NITWIT); }
    }

    private interface Drawing { void draw(GuiGraphicsExtractor g, int mx, int my); }
    /** Panel frames, headers, labels and notes: everything on the page that isn't a widget. */
    private final List<Drawing> drawings = new ArrayList<>();
    private final Map<String, VtpList> lists = new HashMap<>();
    private final Map<String, Integer> scrolls = new HashMap<>();
    private final VtpProfessionPicker picker = new VtpProfessionPicker();
    private VtpRerollHelp help;
    private Subject subject;
    private Tab tab = lastTab;
    /** Left and right panel origins, their widths, and the vertical range panels may use. */
    private int left, right, half, full, top, bottom;
    private String message = "";
    private boolean warning;
    private long viewRevision = -1;

    private List<Holder<Enchantment>> enchantments = List.of();
    private Holder<Enchantment> chosen;
    private int chosenLevel = 1;
    private String query = "", targetPrice = "64";
    private boolean cheapestPrice, updatingPrice;
    private OptionalInt minimumPrice = OptionalInt.empty();
    private List<VtpButton> targetLevels = List.of();
    private Button addButton;
    private VtpSlider priceSlider;
    private EditBox priceBox;

    private Holder<Enchantment> observationChosen;
    private int observationLevel = 1;
    private String observationPrice = "", observationBinding;
    private List<VtpButton> observationLevels = List.of();
    private Button matchButton;
    private List<Integer> matches = List.of();
    private boolean showingMatches;

    private int sequenceLevel = 1, tradeLevel = 0;
    /** Opens on the picked profession, or else the one the player is dealing with. */
    private String professionId = picked != null ? picked : trackedProfession().orElse("librarian");

    private String maxSearch = String.valueOf(PredictionEngine.getMaxRerolls());
    private String seedText = SeedProvider.getSeed().isPresent() ? String.valueOf(SeedProvider.getSeed().orElseThrow()) : "";
    /** A seed that is still being typed, or null. Every digit on the way would be a valid seed too. */
    private Long typedSeed;
    private long typedAt, typedEpoch;
    private static final long TYPING_PAUSE = 800_000_000L;
    private VtpColorPicker colorPicker;
    private boolean customAccent;
    private final VtpMotion.Glide accentMotion = new VtpMotion.Glide(0.24);
    /** How far the color picker is unfolded, from 0 to 1. */
    private float accentOpen;
    /** The Appearance panel's option rows, which the screen draws itself because the picker can push them out. */
    private final List<VtpButton> options = new ArrayList<>();
    private static final int OPTIONS_END = 86;
    private int pickerTop, appearanceClosed, appearanceOpen;
    /** The way back from the color picker where it stands alone in the panel, or null. */
    private VtpButton pickerBack;
    /** HUD settings on its way back to the Appearance panel it came from, or null. */
    private Return returning;
    private record Return(int x, int y, int height, Consumer<GuiGraphicsExtractor> hud, VtpMotion.Glide motion) {}

    public VtpSettingsScreen() { super(VtpText.text("mod")); }
    protected boolean singleplayer() { return Minecraft.getInstance().getSingleplayerServer() != null; }

    // ── Villager choice ──────────────────────────────────────────────────────

    private static Optional<String> trackedProfession() {
        return VillagerTracker.getLastVillagerData().map(data -> VillagerTracker.professionId(data.profession()))
                .filter(id -> id.startsWith("minecraft:")).map(id -> id.substring(10)).filter(List.of(PROFESSIONS)::contains);
    }
    private static Subject findSubject() {
        // A tracked villager of the picked profession is worth more than a general forecast: its own offers are known.
        var tracked = VillagerTracker.getLastVillagerData().orElse(null);
        if (tracked != null && (picked == null || trackedProfession().filter(picked::equals).isPresent()))
            return new Subject(tracked, VillagerTracker.getLastVillagerUuid());
        var mc = Minecraft.getInstance();
        if (picked == null || mc.level == null || mc.player == null) return null;
        var access = mc.level.registryAccess();
        var profession = access.lookupOrThrow(Registries.VILLAGER_PROFESSION).get(Identifier.fromNamespaceAndPath("minecraft", picked)).orElse(null);
        // The likeliest villager is one from around here.
        var type = access.lookupOrThrow(Registries.VILLAGER_TYPE).get(VillagerType.byBiome(mc.level.getBiome(mc.player.blockPosition()))).orElse(null);
        return profession == null || type == null ? null : new Subject(new VillagerData(type, profession, 1), null);
    }
    private void updateSubject() {
        subject = findSubject();
        // Also with a tracked villager: a picked profession stays predictable when that villager is gone.
        SingleplayerSequences.browse(picked != null && subject != null ? subject.data().profession() : null);
    }
    /** The profession whose targets and trades are shown, or null while no villager with a job is known. */
    private Holder<VillagerProfession> job() { return subject == null || !subject.employed() ? null : subject.data().profession(); }
    private void pick(String id) {
        if (Objects.equals(id, picked)) return;
        picked = id; query = "";
        if (id != null) professionId = id; else trackedProfession().ifPresent(tracked -> professionId = tracked);
        lists.clear(); scrolls.clear(); rebuildWidgets();
    }
    private void pickerEntries() {
        String follows = trackedProfession().map(id -> tr("picker.auto_now", VtpUi.profession(id))).orElseGet(() -> tr("picker.auto_hint"));
        List<VtpList.Entry> entries = new ArrayList<>();
        entries.add(VtpList.Entry.text(tr("picker.auto")).icon(VtpIcons.of(Items.VILLAGER_SPAWN_EGG)).action(() -> pick(null))
                .tooltip(follows)
                .mark(picked == null ? VtpList.Mark.SELECTED : VtpList.Mark.NONE));
        entries.addAll(professionRows(picked, this::pick));
        picker.entries(entries, picked == null ? 0 : 1 + List.of(PROFESSIONS).indexOf(picked));
    }
    private static List<VtpList.Entry> professionRows(String selected, Consumer<String> choose) {
        List<VtpList.Entry> entries = new ArrayList<>();
        for (String id : PROFESSIONS) entries.add(VtpList.Entry.text(VtpUi.profession(id)).icon(VtpIcons.profession(id))
                .mark(id.equals(selected) ? VtpList.Mark.SELECTED : VtpList.Mark.NONE).action(() -> choose.accept(id)));
        return entries;
    }

    // ── Frame and shared pieces ──────────────────────────────────────────────

    @Override protected void init() {
        lists.forEach((key, list) -> scrolls.put(key, list.offset()));
        lists.clear(); drawings.clear(); options.clear(); colorPicker = null; pickerBack = null;
        targetLevels = List.of(); observationLevels = List.of();
        addButton = null; matchButton = null; priceSlider = null; priceBox = null;

        full = Math.min(MAX_WIDTH, width - 12);
        int total = Math.min(MAX_HEIGHT, height - 12), y = (height - total) / 2;
        // The picker hangs beside the panels. A window without that much room has it start the tab strip instead.
        int aside = VtpProfessionPicker.SIZE + VtpUi.GAP;
        boolean beside = width - 12 >= full + aside;
        left = (width - full) / 2;
        if (beside) left = Math.max(left, 6 + aside);
        half = (full - VtpUi.GAP) / 2; right = left + full - half;
        top = y + TABS_HEIGHT + VtpUi.GAP; bottom = y + total - VtpUi.CONTROL - VtpUi.GAP;

        updateSubject();
        pickerEntries();
        if (beside) picker.place(left - aside, top, VtpProfessionPicker.SIZE, false, height);
        else picker.place(left, y, TABS_HEIGHT, true, height);
        addWidget(picker); // First in line for input; extractScreen draws it last.
        int strip = beside ? left : left + aside, stripWidth = left + full - strip;

        // Singleplayer is always aligned, so it has nothing to calibrate.
        List<Tab> tabs = new ArrayList<>(List.of(Tab.values()));
        if (singleplayer()) tabs.remove(Tab.CALIBRATE);
        if (!tabs.contains(tab)) tab = Tab.TARGETS;
        frame(strip, y, stripWidth, TABS_HEIGHT);
        boolean icons = stripWidth / tabs.size() >= 76;
        segments(strip + 2, y + 1, stripWidth - 4, TABS_HEIGHT - 2, tabs.size(), i -> {
            Tab target = tabs.get(i);
            return new VtpButton(target.label(), 0, 0, 0, () -> {
                tab = lastTab = target; say(""); rebuildWidgets();
            }).icon(icons ? target.icon : null).selected(target == tab);
        }).get(tabs.indexOf(tab)).active = false;

        switch (tab) {
            case TARGETS -> targets();
            case CALIBRATE -> calibration();
            case SEQUENCE -> sequence();
            case TRADES -> trades();
            case SETTINGS -> settings();
        }
        int doneX = left + (full - 100) / 2;
        help = addRenderableWidget(new VtpRerollHelp(left, bottom + VtpUi.GAP, Math.min(110, doneX - left - VtpUi.GAP), half));
        button(tr("done"), doneX, bottom + VtpUi.GAP, 100, this::onClose);
        viewRevision = PredictionEngine.revision();
    }

    private VtpButton button(String text, int x, int y, int w, Runnable action) {
        return addRenderableWidget(new VtpButton(text, x, y, w, action));
    }
    /** Equal flat choices that fill a width exactly, without rounding gaps at the end. */
    private List<VtpButton> segments(int x, int y, int w, int h, int count, IntFunction<VtpButton> create) {
        List<VtpButton> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int from = i * w / count, to = (i + 1) * w / count;
            VtpButton segment = create.apply(i).flat(h);
            segment.setPosition(x + from, y); segment.setWidth(to - from);
            result.add(addRenderableWidget(segment));
        }
        return result;
    }
    private EditBox input(String name, String value, String hint, int x, int y, int w, int h, Consumer<String> update) {
        EditBox box = new VtpEditBox(font, x, y, w, h, Component.literal(name));
        box.setMaxLength(80); box.setValue(value); box.setHint(Component.literal(hint)); box.setResponder(update);
        box.setTooltip(Tooltip.create(Component.literal(name)));
        return addRenderableWidget(box);
    }
    /** Fills a panel from {@code y} down to {@code end}, keeping the HUD's inner margins. */
    private VtpList list(String id, int panelX, int y, int panelWidth, int end, int rowHeight, String name) {
        VtpList list = addRenderableWidget(VtpList.inPanel(panelX, y, panelWidth, Math.max(rowHeight, end - LIST_BOTTOM - y), rowHeight, name));
        lists.put(id, list); return list;
    }
    private void rows(String id, List<VtpList.Entry> entries) {
        VtpList list = lists.get(id);
        list.entries(entries);
        if (scrolls.containsKey(id)) list.offset(scrolls.remove(id));
    }
    private void frame(int x, int y, int w, int h) { drawings.add((g, mx, my) -> VtpUi.frame(g, x, y, w, h)); }
    private void header(ItemStack icon, String title, int x, int y, int titleWidth) {
        drawings.add((g, mx, my) -> VtpUi.header(g, font, icon, title, x, y, titleWidth, mx, my));
    }
    /** For a title above rows with icons of their own: a bar and a line keep it from reading as the first row. */
    private void listHeader(ItemStack icon, String title, int x, int y, int panelWidth, int titleWidth) {
        drawings.add((g, mx, my) -> {
            g.fill(x + 2, y + 1, x + panelWidth - 2, y + 2, 0x14FFFFFF);
            g.fill(x + 1, y + 2, x + panelWidth - 1, y + LIST_TOP - 1, 0x14FFFFFF);
            g.fill(x + 1, y + LIST_TOP - 1, x + panelWidth - 1, y + LIST_TOP, 0xFF484848);
        });
        header(icon, title, x, y, titleWidth);
    }
    private void emerald(int x, int y) { drawings.add((g, mx, my) -> VtpUi.emerald(g, font, x, y, mx, my)); }
    private void label(String text, int x, int y, int w) {
        drawings.add((g, mx, my) -> VtpUi.text(g, font, text, x, y, w, VtpUi.MUTED, mx, my));
    }
    private void note(int x, int y, int w, int lines, Supplier<String> text, IntSupplier color) {
        drawings.add((g, mx, my) -> VtpUi.note(g, font, text.get(), x, y, w, lines, color.getAsInt(), mx, my));
    }
    private void say(String text) { message = text; warning = false; }
    private void warn(String text) { message = text; warning = true; }

    /** Profession tiers use the HUD's numerals; their names stay in tooltips and narration. */
    private void tierSegments(int x, int y, int w, int first, int selected, IntConsumer choose) {
        segments(x, y + 4, w, 18, 6 - first, i -> {
            int level = i + first;
            VtpButton tier = new VtpButton(level == 0 ? tr("tier.all_levels") : VtpText.level(level), 0, 0, 0, () -> choose.accept(level));
            tier.caption(level == 0 ? tr("tier.all") : HudView.numeral(level)).selected(level == selected);
            tier.active = level != selected;
            tier.setTooltip(Tooltip.create(tier.getMessage()));
            return tier;
        });
    }
    private List<VtpButton> levelSegments(int x, int y, int w, IntConsumer choose) {
        return segments(x, y, w, 18, 5, i -> new VtpButton(VillagerHudRenderer.fmtLvl(i + 1), 0, 0, 0, () -> choose.accept(i + 1)));
    }
    private static boolean availableLevel(Holder<Enchantment> enchantment, int level) {
        return enchantment != null && level >= 1 && level <= 5
                && level >= enchantment.value().getMinLevel() && level <= enchantment.value().getMaxLevel();
    }
    private static void refreshLevels(List<VtpButton> buttons, Holder<Enchantment> enchantment, int selected) {
        for (int i = 0; i < buttons.size(); i++) {
            VtpButton choice = buttons.get(i);
            choice.active = availableLevel(enchantment, i + 1);
            choice.selected(choice.active && selected == i + 1);
            choice.setTooltip(Tooltip.create(enchantment == null ? VtpText.text("enchantment.select")
                    : VtpText.text(choice.active ? "enchantment.level" : "enchantment.no_level", VillagerHudRenderer.fmtLvl(i + 1))));
        }
    }

    // ── Targets ──────────────────────────────────────────────────────────────

    private void targets() {
        frame(left, top, half, bottom - top);
        drawings.add((g, mx, my) -> g.item(VtpIcons.of(Items.SPYGLASS), left + 7, top + 5));
        // Books are chosen by enchantment; whoever sells none has a short list of trades instead.
        boolean books = job() == null || PredictionEngine.sellsBooks(job());
        String id = books ? "enchants" : "trackable";
        input(books ? tr("targets.search_enchantments") : tr("targets.search_trades"), query, tr("targets.search"), left + 25, top + 4, half - 33, 18, value -> {
            query = value; scrolls.remove(id); lists.get(id).offset(0);
            if (books) enchantRows(); else trackableRows();
        });
        if (books) {
            enchantments = new ArrayList<>(TradeDataLoader.getTradeableEnchantments());
            enchantments.sort(Comparator.comparing(h -> h.value().description().getString()));
            list(id, left, top + LIST_TOP, half, bottom, ROW, tr("targets.enchantments")).empty(tr("targets.no_enchantment"));
            enchantRows();
        } else {
            list(id, left, top + LIST_TOP, half, bottom, ROW, tr("targets.trackable")).empty(tr("targets.no_trade"));
            trackableRows();
        }

        // The composer only takes space once there is something to compose.
        int listTop = top;
        if (books && chosen != null) { composer(); listTop = top + 92 + VtpUi.GAP; }
        frame(right, listTop, half, bottom - listTop);
        listHeader(VtpIcons.of(Items.TARGET), tr("tab.targets"), right, listTop, half, half - 56);
        emerald(right + half - 24, listTop + 5);
        list("targets", right, listTop + LIST_TOP, half, bottom, ROW, tr("targets.saved"))
                .empty(books ? tr("targets.empty_books") : tr("targets.empty"));
        targetRows(null);
    }
    private void enchantRows() {
        String filter = query.toLowerCase(Locale.ROOT).trim();
        List<VtpList.Entry> entries = new ArrayList<>();
        for (var enchant : enchantments) {
            var key = enchant.unwrapKey().orElseThrow();
            var favorite = Favorites.of(key);
            // The star takes the level chosen on the right, or else the highest one.
            var target = favorite.orElseGet(() -> new EnchantmentTarget(key, enchant.equals(chosen) ? chosenLevel : enchant.value().getMaxLevel()));
            String name = favorite.isPresent() ? target.label() : enchant.value().description().getString();
            if (!name.toLowerCase(Locale.ROOT).contains(filter)) continue;
            entries.add(VtpList.Entry.text(name).mark(Objects.equals(enchant, chosen) ? VtpList.Mark.SELECTED : VtpList.Mark.NONE)
                    .star(favorite.isPresent(), target.label(), () -> toggleFavorite(target, "enchants", this::enchantRows))
                    .action(() -> { if (favorite.isPresent()) chosenLevel = target.minLevel(); choose(enchant); }));
        }
        rows("enchants", favoritesFirst(entries));
    }
    private void toggleFavorite(TradeTarget target, String id, Runnable refresh) {
        boolean added = Favorites.toggle(target);
        VtpPersistence.saveFavorites(); refresh.run();
        if (!added) return;
        // It moved to the top, which may be out of view.
        lists.get(id).offset(0);
        var rows = lists.get(id).rows();
        for (int i = 0; i < rows.size() && rows.get(i).starred(); i++)
            if (rows.get(i).text().equals(target.label())) { lists.get(id).select(i); return; }
    }
    /** Favorites on top, closed off by a line; both parts keep their order. */
    private static List<VtpList.Entry> favoritesFirst(List<VtpList.Entry> entries) {
        List<VtpList.Entry> result = new ArrayList<>(entries.stream().filter(VtpList.Entry::starred).toList());
        int favorites = result.size();
        for (var entry : entries) if (!entry.starred()) result.add(favorites > 0 && result.size() == favorites ? entry.startsGroup() : entry);
        return result;
    }
    private void trackableRows() {
        String filter = query.toLowerCase(Locale.ROOT).trim(), id = subject.id();
        var targets = VillagerHudRenderer.getTargets();
        Set<ItemTarget> seen = new HashSet<>();
        List<VtpList.Entry> entries = new ArrayList<>();
        for (int level = 1; level <= 5; level++) {
            var set = Optional.ofNullable(job().value().getTrades(level)).flatMap(TradeDataLoader::getTradeSet).orElse(null);
            if (set == null || !PredictionEngine.compatibilityProblem(job(), level).isEmpty()) continue;
            for (var holder : TradeDataLoader.getTradesFromSet(set)) {
                var target = ItemTarget.of(id, level, TradeSimulator.describe(set, holder));
                if (!target.label().toLowerCase(Locale.ROOT).contains(filter) || !seen.add(target)) continue;
                boolean tracked = targets.contains(target);
                entries.add(VtpList.Entry.text(target.label()).icon(target.icon()).note(HudView.numeral(level))
                        .mark(tracked ? VtpList.Mark.MATCH : VtpList.Mark.NONE)
                        .tooltip(tr("trade.at", VtpText.level(level)) + " " + click(tracked))
                        .star(Favorites.contains(target), target.label(), () -> toggleFavorite(target, "trackable", this::trackableRows))
                        .action(() -> { toggleTrade(target); trackableRows(); targetRows(target); })
                        .clear(tracked ? () -> { toggleTrade(target); trackableRows(); targetRows(null); } : null));
            }
        }
        rows("trackable", favoritesFirst(entries));
    }
    private void choose(Holder<Enchantment> enchant) {
        boolean opening = chosen == null;
        chosen = enchant;
        if (!availableLevel(chosen, chosenLevel))
            for (int i = 1; i <= 5; i++) if (availableLevel(chosen, i)) { chosenLevel = i; break; }
        if (opening) { rebuildWidgets(); return; }
        updateTargetControls(); enchantRows();
    }
    private void composer() {
        int x = right + VtpUi.PAD, w = half - 2 * VtpUi.PAD, priceY = top + 43;
        frame(right, top, half, 92);
        drawings.add((g, mx, my) -> VtpUi.header(g, font, VtpIcons.book(), chosen.value().description().getString(),
                right, top, half - 37, mx, my));
        targetLevels = levelSegments(x, top + VtpUi.HEADER, w, level -> { chosenLevel = level; updateTargetControls(); enchantRows(); });
        priceSlider = addRenderableWidget(new VtpSlider(x, priceY, w - 54, 0, 60, cheapestPrice ? 0 : pricePosition(),
                amount -> cheapestPrice ? tr("price.cheapest") : tr("price.max_value", targetPrice.isBlank() ? "64" : targetPrice),
                amount -> {
                    cheapestPrice = amount == 0;
                    targetPrice = cheapestPrice ? minimumPrice.isPresent() ? String.valueOf(minimumPrice.getAsInt()) : "" : String.valueOf(amount + 4);
                    refreshPrice();
                }).caption(amount -> tr(cheapestPrice ? "price.cheapest" : "price.max")));
        priceBox = input(tr("price.field"), targetPrice, "64", x + w - 46, priceY, 26, 20, value -> {
            if (updatingPrice) return;
            targetPrice = value; cheapestPrice = false;
            priceSlider.sync(pricePosition()); updateAddTarget();
        });
        priceBox.setMaxLength(2);
        emerald(right + half - 24, priceY + 2);
        addButton = button(tr("targets.add"), x, top + 67, w, () -> {
            Integer price = targetPriceValue();
            if (!availableLevel(chosen, chosenLevel) || price == null) return;
            var target = new EnchantmentTarget(chosen.unwrapKey().orElseThrow(), chosenLevel, price);
            VillagerHudRenderer.addTarget(target);
            VtpPersistence.saveCurrentWorldState();
            targetRows(target);
        });
        updateTargetControls();
    }
    private void updateTargetControls() {
        refreshLevels(targetLevels, chosen, chosenLevel);
        minimumPrice = TradePrices.cheapest(chosen, chosenLevel);
        if (cheapestPrice) targetPrice = minimumPrice.isPresent() ? String.valueOf(minimumPrice.getAsInt()) : "";
        refreshPrice();
    }
    private int pricePosition() {
        try { return Math.clamp(Integer.parseInt(targetPrice) - 4, 1, 60); }
        catch (NumberFormatException ignored) { return 60; }
    }
    private Integer targetPriceValue() {
        if (cheapestPrice) return minimumPrice.isPresent() ? (Integer) minimumPrice.getAsInt() : null;
        return targetPrice.isBlank() ? (Integer) 64 : price(targetPrice);
    }
    private static Integer price(String text) {
        try { int value = Integer.parseInt(text.trim()); if (value >= 1 && value <= 64) return value; }
        catch (NumberFormatException ignored) {}
        return null;
    }
    private void refreshPrice() {
        if (priceBox != null) { updatingPrice = true; priceBox.setValue(targetPrice); updatingPrice = false; }
        if (priceSlider != null) {
            priceSlider.sync(cheapestPrice ? 0 : pricePosition());
            priceSlider.setTooltip(Tooltip.create(minimumPrice.isPresent()
                    ? VtpText.text("price.cheapest_hint", minimumPrice.getAsInt()) : VtpText.text("price.cheapest_unknown")));
        }
        updateAddTarget();
    }
    private void updateAddTarget() {
        if (addButton == null) return;
        boolean valid = targetPriceValue() != null;
        addButton.active = availableLevel(chosen, chosenLevel) && valid;
        priceBox.setTextColor(valid ? VtpUi.TEXT : VtpUi.INVALID);
    }
    /** @param reveal target to mark and scroll to, such as one that was just added, or null */
    private void targetRows(TradeTarget reveal) {
        List<VtpList.Entry> entries = new ArrayList<>();
        var targets = VillagerHudRenderer.getTargets();
        var shown = targets.stream().filter(target -> job() == null || PredictionEngine.relevant(job(), target)).toList();
        // Books alone need no icons; next to other trades they tell the two kinds apart.
        boolean icons = shown.stream().anyMatch(ItemTarget.class::isInstance);
        for (var target : shown) {
            VtpList.Entry entry = switch (target) {
                case EnchantmentTarget book -> VtpList.Entry.of("", book.label(), book.maxPrice())
                        .tooltip(book.maxPrice() >= 0 ? tr("price.max_hint", book.maxPrice()) : tr("price.any"));
                case ItemTarget item -> VtpList.Entry.text(item.label()).note(HudView.numeral(item.tier()))
                        .tooltip(tr("targets.trade_at", VtpUi.profession(item.profession()), VtpText.level(item.tier())));
            };
            Runnable remove = () -> {
                VillagerHudRenderer.removeTarget(VillagerHudRenderer.getTargets().indexOf(target));
                VtpPersistence.saveCurrentWorldState(); targetRows(null);
                if (lists.containsKey("trackable")) trackableRows();
            };
            entries.add((icons ? entry.icon(target.icon()) : entry)
                    .mark(target.equals(reveal) ? VtpList.Mark.SELECTED : VtpList.Mark.NONE)
                    .remove(remove).clear(remove));
        }
        int others = targets.size() - shown.size();
        if (others > 0) entries.add(VtpList.Entry.text(tr(others == 1 ? "targets.other" : "targets.others", others)).mark(VtpList.Mark.HEADING));
        rows("targets", entries);
        if (shown.contains(reveal)) lists.get("targets").reveal(shown.indexOf(reveal));
    }

    // ── Calibrate (multiplayer) ──────────────────────────────────────────────

    private void calibration() {
        restoreObservationDraft();
        int w = half - 2 * VtpUi.PAD;
        observedRounds(left + VtpUi.PAD, w);
        if (listsBooks()) newRound(right + VtpUi.PAD, w); else captureHint(right + VtpUi.PAD, w);
        observationRows();
    }
    /** The manual form describes a round by its book, so it only fits villagers that sell any. */
    private static boolean listsBooks() {
        return VillagerTracker.getLastVillagerData().map(data -> data.profession().is(VillagerProfession.NONE)
                || PredictionEngine.sellsBooks(data.profession())).orElse(true);
    }
    private void captureHint(int x, int w) {
        frame(right, top, half, 93);
        header(VtpIcons.of(Items.WRITABLE_BOOK), tr("calibrate.new_round"), right, top, half - 37);
        note(x, top + VtpUi.HEADER + 4, w, 5, () -> tr("calibrate.capture_hint", tr("merchant.add")), () -> VtpUi.MUTED);
    }
    private void observedRounds(int x, int w) {
        int actions = bottom - 25, noteY = actions - 24;
        frame(left, top, half, bottom - top);
        drawings.add((g, mx, my) -> VtpUi.header(g, font, VtpIcons.of(Items.COMPASS),
                showingMatches ? tr("calibrate.possible") : tr("calibrate.observed"), left, top, half - 56, mx, my));
        emerald(left + half - 24, top + 5);
        list("observations", left, top + VtpUi.HEADER, half, noteY, VtpUi.ROW, tr("calibrate.list"))
                .empty(tr("calibrate.empty"));
        note(x, noteY, w, 2, this::calibrationStatus, () -> warning ? VtpUi.WARNING
                : calibrationStatus().equals(tr("calibrate.done")) ? VtpUi.accentText() : VtpUi.MUTED);
        matchButton = button(tr("calibrate.find"), x, actions, w - 44, () -> {
            if (showingMatches) { showingMatches = false; observationRows(); } else findMatches();
        });
        button(tr("calibrate.clear"), x + w - 38, actions, 38, () -> {
            CalibrationListStore.clear(); matches = List.of(); showingMatches = false; say(""); observationRows();
        }).flat(VtpUi.CONTROL);
    }
    private String calibrationStatus() {
        if (!message.isEmpty()) return message;
        String feedback = CalibrationListStore.feedback();
        return feedback.isEmpty() ? tr("calibrate.fastest", tr("merchant.add")) : feedback;
    }
    private void newRound(int x, int w) {
        frame(right, top, half, 138);
        header(VtpIcons.of(Items.WRITABLE_BOOK), tr("calibrate.new_round"), right, top, half - 37);
        String name = observationChosen == null ? tr("calibrate.choose") : observationChosen.value().description().getString();
        button(name, x, top + VtpUi.HEADER, w, () -> ClientCompat.setScreen(minecraft, new EnchantmentPickerScreen(this, value -> {
            observationChosen = value; observationLevel = Math.min(observationLevel, value.value().getMaxLevel());
        }))).row(name, ">");
        observationLevels = levelSegments(x, top + 43, w, level -> {
            observationLevel = level; refreshLevels(observationLevels, observationChosen, level);
        });
        refreshLevels(observationLevels, observationChosen, observationLevel);
        label(tr("calibrate.price"), x, top + 69, w - 54);
        input(tr("calibrate.price_field"), observationPrice, tr("calibrate.price_any"), x + w - 46, top + 63, 26, 20, value -> observationPrice = value)
                .setMaxLength(2);
        emerald(right + half - 24, top + 65);
        button(tr("calibrate.add"), x, top + 88, w, this::addObservation).active = observationChosen != null;
        button(tr("calibrate.add_none"), x, top + 112, w, () -> {
            if (CalibrationListStore.size() >= 100) { warn(tr("calibrate.maximum")); return; }
            CalibrationListStore.add(CalibrationListStore.Observation.missing());
            checkCalibration(false);
        }).setTooltip(Tooltip.create(VtpText.text("calibrate.add_none_hint")));
    }
    private void addObservation() {
        if (CalibrationListStore.size() >= 100) { warn(tr("calibrate.maximum")); return; }
        if (observationChosen == null) { warn(tr("enchantment.select")); return; }
        Integer price = observationPrice.isBlank() ? (Integer) (-1) : price(observationPrice);
        if (price == null) { warn(tr("calibrate.price_invalid")); return; }
        CalibrationListStore.add(CalibrationListStore.Observation.ofTrade(observationChosen.unwrapKey().orElseThrow(), observationLevel, price));
        checkCalibration(false);
    }
    private void restoreObservationDraft() {
        String scope = CalibrationListStore.currentBinding();
        if (scope.equals(observationBinding)) return;
        observationBinding = scope; observationChosen = null; observationLevel = 1; observationPrice = "";
        CalibrationDraftStore.get(scope).ifPresent(draft -> {
            observationChosen = TradeDataLoader.getTradeableEnchantments().stream()
                    .filter(e -> e.unwrapKey().orElseThrow().identifier().toString().equals(draft.enchantment())).findFirst().orElse(null);
            observationLevel = observationChosen == null ? 1 : Math.clamp(draft.level(), 1, observationChosen.value().getMaxLevel());
            observationPrice = draft.price();
        });
    }
    private void rememberObservationDraft() {
        if (observationBinding != null && (observationChosen != null || !observationPrice.isEmpty()))
            CalibrationDraftStore.save(observationBinding, new CalibrationDraftStore.Draft(
                    observationChosen == null ? "" : observationChosen.unwrapKey().orElseThrow().identifier().toString(),
                    observationLevel, observationPrice));
    }
    private void observationRows() {
        if (!lists.containsKey("observations")) return;
        if (matchButton != null) matchButton.setMessage(VtpText.text(showingMatches ? "back" : "calibrate.find"));
        List<VtpList.Entry> entries = new ArrayList<>();
        if (showingMatches) {
            for (int round : matches) entries.add(VtpList.Entry.text(tr("calibrate.round", round))
                    .tooltip(tr("calibrate.use_round", round)).action(() -> confirmRound(round)));
        } else {
            var observations = CalibrationListStore.getAll();
            for (int i = 0; i < observations.size(); i++) entries.add(observationRow(i, observations.get(i)));
        }
        rows("observations", entries);
    }
    private VtpList.Entry observationRow(int index, CalibrationListStore.Observation o) {
        if (!o.offers().isEmpty() && !listsBooks()) {
            var trades = o.offers().stream().map(TradeText::full).toList();
            return VtpList.Entry.of(String.valueOf(index + 1), String.join(", ", trades), -1).tooltip(String.join("\n", trades)).remove(() -> removeObservation(index));
        }
        long books = o.offers().stream().mapToLong(offer -> offer.books().size()).sum();
        String value = o.noTrade() ? "—" : books > 1 ? tr("calibrate.books", books)
                : VtpUi.enchantment(o.enchantment().identifier().toString()) + " " + VillagerHudRenderer.fmtLvl(o.enchantmentLevel());
        String contents = o.offers().stream().flatMap(offer -> offer.books().stream()
                        .map(book -> VtpUi.enchantment(book.key()) + " " + VillagerHudRenderer.fmtLvl(book.level()) + " · " + tr("emeralds", offer.basePrice())))
                .collect(java.util.stream.Collectors.joining("\n"));
        return VtpList.Entry.of(String.valueOf(index + 1), value, books <= 1 ? o.price() : -1)
                .tooltip(o.noTrade() ? tr("no_book") : books > 1 ? contents : "")
                .remove(() -> removeObservation(index));
    }
    private void removeObservation(int index) {
        CalibrationListStore.remove(index); CalibrationService.clear();
        matches = List.of(); say(""); observationRows();
    }
    private void confirmRound(int round) {
        var data = VillagerTracker.getLastVillagerData().orElse(null);
        boolean ok = data != null && CalibrationService.confirm(VillagerTracker.getLastVillagerUuid(), data, round);
        if (ok) say(tr("calibrate.done")); else warn(tr("calibrate.changed"));
        showingMatches = false; matches = List.of(); rebuildWidgets();
    }
    private void findMatches() {
        var data = VillagerTracker.getLastVillagerData().orElse(null);
        if (data == null) { warn(tr("calibrate.look")); return; }
        String problem = CalibrationService.problem(data);
        if (!problem.isEmpty()) { warn(problem); return; }
        if (CalibrationListStore.toSpecs().isEmpty()) { warn(tr("calibrate.add_first")); return; }
        checkCalibration(true);
    }
    private void checkCalibration(boolean showCandidates) {
        var result = CalibrationService.checkObservations(VillagerTracker.getLastVillagerUuid(),
                VillagerTracker.getLastVillagerData().orElse(null));
        matches = result.matches(); say(result.message());
        showingMatches = showCandidates && matches.size() > 1;
        observationRows();
    }

    // ── Sequence ─────────────────────────────────────────────────────────────

    private void sequence() {
        frame(left, top, full, bottom - top);
        int tiers = Math.min(150, full / 3), tiersX = left + full - 32 - tiers;
        if (job() == null) listHeader(VtpIcons.of(Items.LECTERN), tr("sequence.title", VtpText.level(sequenceLevel)), left, top, full, tiersX - left - 33);
        else listHeader(VtpIcons.profession(subject.id().substring(subject.id().indexOf(':') + 1)), VtpUi.profession(subject.id()) + " · " + VtpText.level(sequenceLevel),
                left, top, full, tiersX - left - 33);
        tierSegments(tiersX, top, tiers, 1, sequenceLevel, level -> { sequenceLevel = level; restart("sequence"); });
        emerald(left + full - 24, top + 5);
        list("sequence", left, top + LIST_TOP, full, bottom, ROW, tr("sequence.list"));
        sequenceRows();
    }
    private void sequenceRows() {
        var data = subject == null ? null : subject.data();
        if (data == null || !SeedProvider.hasSeed()) {
            lists.get("sequence").empty(data == null ? tr("sequence.look") : tr("sequence.no_seed"));
            rows("sequence", List.of());
            return;
        }
        long seed = SeedProvider.getSeed().orElseThrow();
        var future = PredictionEngine.getForecastRounds(seed, data, sequenceLevel, 50);
        List<VtpList.Entry> entries = new ArrayList<>();
        UUID uuid = subject.villager();
        // A picked profession has no current trades, only the ones its next villagers will get.
        boolean general = uuid == null, all = HudView.showsAll(data.profession());
        boolean sameLevel = !general && data.level() == sequenceLevel;
        boolean pending = sameLevel && VillagerTracker.isAwaitingOffers(uuid);
        if (sameLevel) {
            var actual = VillagerTracker.getCurrentOffers(uuid);
            var current = actual.orElseGet(() -> pending && !future.isEmpty() ? future.getFirst() : null);
            addRound(entries, ">", current, all, actual.isEmpty() ? tr("sequence.pending") : tr("sequence.current"));
        } else if (!general && sequenceLevel <= data.level()) {
            var trades = VillagerTracker.getSavedLevelTrades(uuid, sequenceLevel);
            if (trades.isPresent()) addRound(entries, ">", trades.get(), all, tr("sequence.observed_at", VtpText.level(sequenceLevel)));
            else if (VillagerTracker.hasSavedLevel(uuid, sequenceLevel)) {
                var saved = VillagerTracker.getSavedLevelOffers(uuid, sequenceLevel);
                String hint = tr("sequence.observed_at", VtpText.level(sequenceLevel));
                if (saved.isEmpty()) entries.add(VtpList.Entry.of(">", "—", -1).tooltip(hint));
                for (var offer : saved) entries.add(VtpList.Entry.of(">", VtpUi.enchantment(offer.enchantmentKey()) + " "
                        + VillagerHudRenderer.fmtLvl(offer.enchantmentLevel()), offer.additionalCost()).tooltip(hint));
            } else entries.add(VtpList.Entry.of(">", tr("not_observed"), -1).mark(VtpList.Mark.HEADING));
        }
        int first = pending ? 1 : 0;
        // Every villager gets the same trades from a fixed pool, so one round says it all.
        boolean fixed = PredictionEngine.alwaysOffersAll(data, sequenceLevel);
        String profession = VtpUi.profession(VillagerTracker.professionId(data.profession())), one = profession.toLowerCase(Locale.ROOT);
        int last = fixed ? Math.min(future.size(), entries.isEmpty() ? 1 : 0) : future.size();
        for (int r = first; r < last; r++)
            addRound(entries, fixed ? "" : "+" + (r - first + 1), future.get(r), all, fixed ? tr("sequence.always", one, profession)
                    : sequenceLevel > 1 ? HudView.tierText(profession, sequenceLevel, r) + "."
                    : r == first ? tr("sequence.forecast") : "");
        boolean unsupported = !PredictionEngine.compatibilityProblem(data.profession(), sequenceLevel).isEmpty();
        lists.get("sequence").empty(unsupported ? tr("trade.unsupported_tier")
                : general && singleplayer() && !SingleplayerSequences.browsed() ? tr("sequence.loading") : tr("sequence.unavailable"));
        // A list that stops after the current trades says why.
        if (!entries.isEmpty() && (unsupported || fixed)) entries.add(VtpList.Entry.text(unsupported ? tr("sequence.unsupported")
                : tr("sequence.fixed", one, profession)).mark(VtpList.Mark.HEADING).startsGroup());
        // Where the biome decides, a villager from elsewhere shifts everything after it.
        if (!entries.isEmpty() && !fixed && PredictionEngine.dependsOnBiome(data.profession(), sequenceLevel)) entries.addFirst(VtpList.Entry.text(
                tr(general ? "sequence.biome_here" : "sequence.biome_same", VtpUi.villagerType(biome(data)))).mark(VtpList.Mark.HEADING));
        // The HUD warns about this too, but here any profession can be picked, including ones never seen on this server.
        if (last > first && !fixed && !VillagerTracker.isSynchronized(data.profession(), sequenceLevel)) entries.addFirst(VtpList.Entry.text(
                tr("sequence.not_synced")).mark(VtpList.Mark.WARNING).tooltip(
                tr("sequence.not_synced_hint")));
        rows("sequence", entries);
    }
    private static String biome(VillagerData data) {
        return data.type().unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:plains");
    }
    private static void addRound(List<VtpList.Entry> entries, String prefix, List<TradeSimulator.SimulatedOffer> offers, boolean all, String hint) {
        boolean started = false;
        for (var row : HudView.rows(prefix, offers, true, all)) {
            var entry = VtpList.Entry.of(started && all ? "" : prefix, row.full(), row.price()).icon(row.icon()).tooltip(hint)
                    .mark(row.match() ? VtpList.Mark.MATCH : VtpList.Mark.NONE);
            entries.add(started ? entry : entry.startsGroup());
            started = true;
        }
    }

    // ── Trades ───────────────────────────────────────────────────────────────

    private void trades() {
        int side = Math.min(140, full * 36 / 100), tradeX = left + side + VtpUi.GAP, tradeW = full - side - VtpUi.GAP;
        frame(left, top, side, bottom - top);
        listHeader(VtpIcons.of(Items.VILLAGER_SPAWN_EGG), tr("trades.professions"), left, top, side, side - 37);
        list("professions", left, top + LIST_TOP, side, bottom, ROW, tr("trades.professions"));
        rows("professions", professionRows(professionId, id -> { professionId = id; restart("trades"); }));

        frame(tradeX, top, tradeW, bottom - top);
        int tiers = Math.min(132, tradeW - 40), tiersX = tradeX + tradeW - VtpUi.PAD - tiers, titleW = tiersX - tradeX - 33;
        // The profession is already marked on the left, so its title gives way first.
        String title = VtpUi.profession(professionId);
        listHeader(VtpIcons.profession(professionId), font.width(title) <= titleW ? title : "", tradeX, top, tradeW, titleW);
        tierSegments(tiersX, top, tiers, 0, tradeLevel, level -> { tradeLevel = level; restart("trades"); });
        list("trades", tradeX, top + LIST_TOP, tradeW, bottom, ROW, tr("trades.available"));
        rows("trades", tradeRows());
    }
    /** Rebuilds the page with one list back at its first row. */
    private void restart(String id) { scrolls.remove(id); lists.remove(id); rebuildWidgets(); }

    private List<VtpList.Entry> tradeRows() {
        List<VtpList.Entry> entries = new ArrayList<>();
        var mc = Minecraft.getInstance();
        if (mc.level == null) return entries;
        var profession = mc.level.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION)
                .get(Identifier.fromNamespaceAndPath("minecraft", professionId)).orElse(null);
        if (profession == null) return entries;
        // The villager in front of the player decides what its biome and world allow.
        var villager = VillagerTracker.getLastVillagerData().filter(data -> data.profession().equals(profession)).orElse(null);
        var targets = VillagerHudRenderer.getTargets();
        String job = VtpUi.profession(professionId), one = job.toLowerCase(Locale.ROOT), id = "minecraft:" + professionId;
        for (int level = 1; level <= 5; level++) {
            if (tradeLevel != 0 && tradeLevel != level) continue;
            var set = Optional.ofNullable(profession.value().getTrades(level)).flatMap(TradeDataLoader::getTradeSet).orElse(null);
            if (set == null) continue;
            String tierName = VtpText.level(level);
            boolean supported = PredictionEngine.compatibilityProblem(profession, level).isEmpty();
            var refused = villager == null ? Optional.<Set<Holder<net.minecraft.world.item.trading.VillagerTrade>>>empty() : PredictionEngine.refused(villager, level);
            // Without a villager of this profession, only tiers that are the same everywhere have a known chance.
            boolean known = refused.isPresent() || supported && !TradeSimulator.dependsOnBiome(set);
            Set<Holder<net.minecraft.world.item.trading.VillagerTrade>> never = refused.orElse(Set.of());
            boolean fixed = supported && known && TradeSimulator.alwaysOffersAll(set, never);
            if (tradeLevel == 0 || !supported) entries.add(VtpList.Entry.text(VtpText.level(level)).mark(VtpList.Mark.HEADING)
                    .note(supported ? "" : tr("trade.unsupported")));
            var trades = TradeDataLoader.getTradesFromSet(set);
            for (var holder : trades) {
                var trade = (VillagerTradeAccessor) holder.value();
                ItemStack result = new ItemStack(trade.vtp$getGives().item().value(), trade.vtp$getGives().count());
                // Gear is priced per villager, so the listed base price would be one nobody charges.
                int[] prices = supported ? TradeSimulator.gearPrices(holder) : null;
                ItemStack wants = prices == null ? cost(trade.vtp$getWants()) : new ItemStack(trade.vtp$getWants().item().value());
                var entry = VtpList.Entry.text(result.getHoverName().getString()).trade(wants,
                        trade.vtp$getAdditionalWants().map(VtpSettingsScreen::cost).orElse(ItemStack.EMPTY), result);
                if (TradeSimulator.sellsBooks(holder)) {
                    entries.add(entry.tooltip(tr("trade.choose_book")).action(() -> { tab = lastTab = Tab.TARGETS; rebuildWidgets(); }));
                    continue;
                }
                // An unsupported price may be rolled, so such a trade can be named but not described.
                if (!supported) {
                    entries.add(entry.label(TradeText.name(itemId(wants), itemId(result))).tooltip(tr("trade.unsupported_tier")));
                    continue;
                }
                var offer = TradeSimulator.describe(set, holder);
                entry = entry.label(TradeText.name(offer.costA(), offer.result(), offer.detail()));
                var target = ItemTarget.of(id, level, offer);
                boolean tracked = targets.contains(target);
                // Vanilla draws trades evenly, so the chance is the share of the pool each villager gets.
                int chance = Math.min(100, Math.round(100f * set.calculateNumberOfTrades(null) / Math.max(1, trades.size() - never.size())));
                var biomes = TradeSimulator.biomes(set, holder);
                Runnable toggle = () -> { toggleTrade(target); rows("trades", tradeRows()); };
                boolean elsewhere = villager != null && !biomes.isEmpty() && !biomes.contains(biome(villager));
                String where = biomes.isEmpty() ? "" : tr("trade.only_biomes", String.join(", ", biomes.stream().map(VtpUi::villagerType).toList())) + " ";
                entries.add(entry.note(!known ? tr("trade.by_biome") : never.contains(holder) ? tr(elsewhere ? "trade.other_biomes" : "trade.never") : fixed || chance == 100 ? tr("trade.always") : chance + "%")
                        .mark(tracked ? VtpList.Mark.MATCH : VtpList.Mark.NONE)
                        .tooltip(where + (!known ? tr("trade.by_biome_hint", tierName) : elsewhere ? tr("trade.elsewhere_hint", tierName) : never.contains(holder)
                                ? tr("trade.no_place_hint", tierName) : fixed || chance == 100 ? tr("trade.always_hint", one, tierName, job) : tr("trade.chance_hint", chance, one, tierName, job))
                                + (prices != null ? tr("trade.rolled", prices[0], prices[1]) : "") + ". " + click(tracked))
                        .action(toggle).clear(tracked ? toggle : null));
            }
        }
        return entries;
    }
    private static String click(boolean tracked) { return tr(tracked ? "trade.click_stop" : "trade.click_track"); }
    private static void toggleTrade(ItemTarget target) {
        int index = VillagerHudRenderer.getTargets().indexOf(target);
        if (index >= 0) VillagerHudRenderer.removeTarget(index); else VillagerHudRenderer.addTarget(target);
        VtpPersistence.saveCurrentWorldState();
    }
    private static String itemId(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    private static ItemStack cost(TradeCost cost) {
        int count = net.manaz.vtp.compat.TradeCompat.baseCostCount(cost);
        return new ItemStack(cost.item().value(), Math.max(1, count));
    }

    // ── Settings ─────────────────────────────────────────────────────────────

    private void settings() {
        int w = half - 2 * VtpUi.PAD;
        world(left + VtpUi.PAD, w);
        appearance(right + VtpUi.PAD, w);
    }
    /** Both settings panels end together; multiplayer adds the calibration reset and the choice of a world. */
    private int settingsHeight() { return singleplayer() ? 133 : 164; }
    private void world(int x, int w) {
        boolean remote = !singleplayer();
        int noteY = top + (remote ? 130 : 86);
        frame(left, top, half, settingsHeight());
        header(VtpIcons.of(Items.FILLED_MAP), tr("settings.world"), left, top, half - 37);
        label(tr(remote ? "settings.seed" : "settings.seed_auto"), x, top + 27, w);
        VtpSeedBox seed = addRenderableWidget(new VtpSeedBox(font, x, top + 37, w - 40));
        seed.setMaxLength(80); seed.setValue(seedText); seed.setHint(VtpText.text("settings.seed_enter"));
        seed.setResponder(this::updateSeed);
        seed.setTooltip(Tooltip.create(VtpText.text(remote ? "settings.seed_hint" : "settings.seed_auto_hint")));
        seed.active = remote;
        boolean visible = SeedProvider.isSeedVisible();
        Runnable toggleSeed = () -> { SeedProvider.setSeedVisible(!SeedProvider.isSeedVisible()); saveSettings(); rebuildWidgets(); };
        button(tr(visible ? "settings.seed_hide" : "settings.seed_show"), x + w - 36, top + 37, 36, toggleSeed).cycles(toggleSeed).flat(VtpUi.CONTROL).setTooltip(Tooltip.create(VtpText.text(visible ? "settings.seed_hide_hint" : "settings.seed_show_hint")));
        label(tr("settings.limit"), x, top + 67, w - 50);
        input(tr("settings.limit_field"), maxSearch, "500", x + w - 44, top + 61, 44, 20, value -> maxSearch = value)
                .setMaxLength(5);
        if (remote) {
            button(tr("settings.reset_calibration"), x, top + 85, w, () -> {
                VillagerTracker.resetCalibration(); VtpPersistence.saveCurrentWorldState(); say(tr("settings.calibration_reset"));
            });
            VtpButton worlds = button(tr("worlds.row"), x, top + 107, w, () -> ClientCompat.setScreen(minecraft, new ServerWorldScreen(this)))
                    .row(tr("worlds.row"), VtpUi.fit(font, ServerWorldScreen.label(ServerWorlds.selected()), w / 2) + " >");
            worlds.active = ServerWorlds.available();
            worlds.setTooltip(Tooltip.create(VtpText.text("worlds.hint")));
        }
        note(x, noteY, w, 3, () -> message.isEmpty() ? trackingStatus() : message,
                () -> warning || message.isEmpty() && trackingProblem() ? VtpUi.WARNING : VtpUi.MUTED);
    }
    private void appearance(int x, int w) {
        int closed = settingsHeight(), end = bottom - LIST_BOTTOM - 3;
        // The picker unfolds below the options, or takes their place where the window is too short for both.
        boolean room = VtpColorPicker.side(w, end - top - OPTIONS_END) >= 80;
        pickerTop = top + (room ? OPTIONS_END : VtpUi.HEADER + 3);
        int side = VtpColorPicker.side(w, end - pickerTop);
        int open = Math.max(closed, pickerTop + VtpColorPicker.height(side) + LIST_BOTTOM + 3 - top);
        boolean alone = customAccent && !room;
        appearanceClosed = closed; appearanceOpen = open;

        option(tr("hud.settings"), x, top + VtpUi.HEADER, w, () -> ClientCompat.setScreen(minecraft,
                new VtpHudSettingsScreen(this, right, top, appearanceHeight())))
                .row(tr("hud.settings"), (VillagerHudRenderer.isEnabled() ? HudSize.percent() + "%" : tr("off")) + " >");
        boolean roman = VillagerHudRenderer.isRomanNumerals();
        Runnable toggleLevels = () -> { VillagerHudRenderer.setRomanNumerals(!VillagerHudRenderer.isRomanNumerals()); saveSettings(); rebuildWidgets(); };
        option(tr("settings.levels_value", roman ? "I–V" : "123"), x, top + 43, w, toggleLevels).cycles(toggleLevels).row(tr("settings.levels"), roman ? "I II III" : "1 2 3")
                .setTooltip(Tooltip.create(VtpText.text("settings.levels_hint")));
        Runnable unfold = () -> { customAccent = !customAccent; rebuildWidgets(); };
        option(tr(customAccent ? "color.close_picker" : "color.custom"), x, top + 63, w, unfold).row(tr("color.accent"), customAccent ? tr("color.close") : tr("color.custom_short") + " >");
        if (alone) pickerBack = addWidget(new VtpButton(tr("color.close_picker"), right + half - VtpUi.PAD - 32, top + 4, 32, unfold).flat(18).caption(tr("back")));
        else options.forEach(this::addWidget);
        colorPicker = new VtpColorPicker(font, x, w, top + 88, pickerTop, side, customAccent, this::addWidget);
    }
    private VtpButton option(String text, int x, int y, int w, Runnable action) {
        VtpButton option = new VtpButton(text, x, y, w, action);
        options.add(option);
        return option;
    }
    private int appearanceHeight() { return VtpMotion.lerp(accentOpen, appearanceClosed, appearanceOpen); }
    /** Plays the way into HUD settings backwards. @param hud draws the HUD preview that leaves the screen */
    void returnFrom(int x, int y, int height, Consumer<GuiGraphicsExtractor> hud) {
        returning = new Return(x, y, height, hud, new VtpMotion.Glide(0.28));
    }
    /** @param t how far the panel is back from HUD settings, from 0 to 1 */
    private void extractAppearance(GuiGraphicsExtractor g, float t, int mx, int my, float delta) {
        if (t == 1) { extractAppearance(g, appearanceHeight(), mx, my, delta); return; }
        // It passes over the other panels.
        g.nextStratum();
        int shown = VtpMotion.lerp(t, returning.height(), appearanceHeight());
        g.pose().pushMatrix();
        g.pose().translate(Math.round((1 - t) * (returning.x() - right)), Math.round((1 - t) * (returning.y() - top)));
        g.enableScissor(right, top, right + half, top + shown);
        extractAppearance(g, shown, t > 0.95f ? mx : -1, t > 0.95f ? my : -1, delta);
        g.disableScissor();
        g.pose().popMatrix();
    }
    private void extractAppearance(GuiGraphicsExtractor g, int height, int mx, int my, float delta) {
        VtpUi.panel(g, right, top, half, height, 0.88f);
        VtpUi.header(g, font, VtpIcons.of(Items.PAINTING), tr(pickerBack != null ? "color.accent" : "settings.appearance"), right, top,
                half - (pickerBack != null ? 72 : 37), mx, my);
        if (pickerBack != null) extractWidget(pickerBack, g, mx, my, delta);
        int from = VtpMotion.lerp(accentOpen, top + OPTIONS_END, pickerTop);
        if (from > top + VtpUi.HEADER + 3) {
            // Without room for both, the options slide up behind the header.
            g.enableScissor(right, top + VtpUi.HEADER - 1, right + half, from);
            g.pose().pushMatrix(); g.pose().translate(0, from - top - OPTIONS_END);
            for (var option : options) extractWidget(option, g, mx, my, delta);
            g.pose().popMatrix();
            g.disableScissor();
        }
        colorPicker.extract(g, accentOpen, from, mx, my, delta);
    }
    /** A pasted seed applies at once; a typed one when the typing stops or the page closes. */
    private void updateSeed(String value) {
        boolean typed = Math.abs(value.length() - seedText.length()) <= 1;
        seedText = value; typedSeed = null;
        if (singleplayer()) return;
        try {
            typedSeed = Long.parseLong(value.trim()); typedAt = System.nanoTime(); typedEpoch = VtpPersistence.epoch();
            if (typed) say(""); else applySeed();
        } catch (NumberFormatException e) { warn(tr("settings.seed_invalid")); }
    }
    private void applySeed() {
        if (typedSeed == null) return;
        long seed = typedSeed;
        typedSeed = null;
        // The session it was typed for is over.
        if (typedEpoch != VtpPersistence.epoch()) return;
        VtpPersistence.changeSeed(seed); say(tr("settings.seed_saved"));
    }
    private String trackingStatus() {
        return VillagerTracker.getLastVillagerData().map(d -> VillagerTracker.status(VillagerTracker.getLastVillagerUuid(), d))
                .orElse(tr("settings.look"));
    }

    /** The same two states the HUD warns about. */
    private boolean trackingProblem() {
        return VillagerTracker.getLastVillagerData().filter(data -> VillagerTracker.needsAttention(data)).isPresent();
    }

    // ── Screen lifecycle ─────────────────────────────────────────────────────

    @Override public void tick() {
        if (typedSeed != null && System.nanoTime() - typedAt > TYPING_PAUSE) applySeed();
        var before = job();
        updateSubject();
        if ((tab == Tab.TARGETS || tab == Tab.SEQUENCE) && !Objects.equals(before, job())) { rebuildWidgets(); return; }
        if (tab == Tab.CALIBRATE && observationBinding != null && !observationBinding.equals(CalibrationListStore.currentBinding())) {
            say(""); matches = List.of(); showingMatches = false; rebuildWidgets();
        }
        if (tab == Tab.SEQUENCE && viewRevision != PredictionEngine.revision()) {
            sequenceRows(); viewRevision = PredictionEngine.revision();
        }
    }
    @Override protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) {
        // Whatever the open menu covers must not light up or show tooltips through it.
        boolean covered = picker.covers(mx, my);
        accentOpen = accentMotion.sample(customAccent ? 1 : 0);
        float t = returning == null ? 1 : returning.motion().sample(1);
        if (t < 1) {
            g.pose().pushMatrix(); g.pose().translate(0, Math.round(-t * height));
            returning.hud().accept(g);
            g.pose().popMatrix();
            g.nextStratum();
        } else returning = null;
        for (var drawing : drawings) drawing.draw(g, covered ? -1 : mx, covered ? -1 : my);
        if (covered) extractWidgetsWithoutMouse(g, delta); else extractWidgets(g, mx, my, delta);
        if (colorPicker != null) extractAppearance(g, t, covered ? -1 : mx, covered ? -1 : my, delta);
        g.nextStratum();
        help.extractPanel(g, covered);
        extractWidget(picker, g, mx, my, delta);
    }
    @Override public void removed() { applySeed(); SingleplayerSequences.browse(null); rememberObservationDraft(); saveSettings(); super.removed(); }
    private void saveSettings() { VtpPersistence.saveGlobalSettings(); }
    @Override public void onClose() {
        try {
            // An empty field means the default its hint shows.
            int max = maxSearch.isBlank() ? 500 : Integer.parseInt(maxSearch.trim());
            if (max < 1 || max > 10000) throw new NumberFormatException();
            if (max != PredictionEngine.getMaxRerolls()) PredictionEngine.setMaxRerolls(max);
        } catch (NumberFormatException e) {
            warn(tr("settings.limit_invalid")); tab = Tab.SETTINGS; rebuildWidgets(); return;
        }
        saveSettings(); VtpPersistence.saveCurrentWorldState(); super.onClose();
    }
    @Override public boolean isPauseScreen() { return false; }
}
