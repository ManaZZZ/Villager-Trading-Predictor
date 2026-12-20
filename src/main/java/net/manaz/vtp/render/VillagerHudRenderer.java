package net.manaz.vtp.render;

import net.manaz.vtp.compat.ClientCompat;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.manaz.vtp.gui.*;
import net.manaz.vtp.prediction.TradeTarget;
import net.manaz.vtp.prediction.PredictionEngine;
import net.manaz.vtp.trade.TradeText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

public class VillagerHudRenderer extends VtpHudElementBase {
    private static boolean enabled = true, romanNumerals, showLevels = true, allTrades;
    private static final List<TradeTarget> targets = new ArrayList<>();
    private static final String[] ROMAN = {"I","II","III","IV","V","VI","VII","VIII","IX","X"};
    private static ItemStack emerald;
    private final HudFade fade = new HudFade();
    private Object world;
    private long lastFrame;
    private static ItemStack emerald() {
        if (emerald == null) emerald = new ItemStack(Items.EMERALD);
        return emerald;
    }
    public static boolean isRomanNumerals() { return romanNumerals; }
    public static void setRomanNumerals(boolean roman) { romanNumerals = roman; }
    public static boolean isShowLevels() { return showLevels; }
    public static void setShowLevels(boolean show) { showLevels = show; }
    public static boolean isAllTrades() { return allTrades; }
    public static void setAllTrades(boolean all) { allTrades = all; }
    public static String fmtLvl(int level) {
        return romanNumerals && level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level);
    }
    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("villager-trading-predictor", "hud_overlay"), new VillagerHudRenderer());
    }
    public static void setEnabled(boolean value) { enabled = value; }
    public static boolean isEnabled() { return enabled; }
    public static void addTarget(TradeTarget target) {
        if (!targets.contains(target)) targets.add(target);
        PredictionEngine.clearCache();
    }
    public static void removeTarget(int index) {
        if (index >= 0 && index < targets.size()) { targets.remove(index); PredictionEngine.clearCache(); }
    }
    public static void clearTargets() { targets.clear(); PredictionEngine.clearCache(); }
    public static List<TradeTarget> getTargets() { return List.copyOf(targets); }
    public static void setTargets(List<? extends TradeTarget> list) { targets.clear(); targets.addAll(list); PredictionEngine.clearCache(); }
    public static void setTarget(TradeTarget target) { setTargets(List.of(target)); }

    public static String rowMarker(HudView.Row row) { return row.label().equals("Current") ? ">" : row.label(); }

    @Override protected void extractHud(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || ClientCompat.hudHidden(mc) || ClientCompat.screen(mc) != null) {
            resetFade(); return;
        }
        HudView view = HudView.current();
        if (view == null) { resetFade(); return; }
        if (world != mc.level) { resetFade(); world = mc.level; }
        long now = System.nanoTime();
        double elapsed = lastFrame == 0 ? 0 : (now - lastFrame) / 1.0e9;
        lastFrame = now;
        float opacity = fade.advance(enabled && HudVisibility.visible(view.uuid()), elapsed);
        // Avoid legacy font alpha normalization turning nearly transparent text opaque.
        if (opacity < 4f / 255) return;
        render(g, view, opacity, HudSize.percent(), showLevels);
    }

    /** The selected villager, or sample data that the HUD settings screen labels as such. */
    private static HudView previewView(boolean all) {
        var view = HudView.current();
        if (view == null) {
            view = new HudView(new UUID(0, 0), "minecraft:librarian", VtpIcons.book(), book("mending", 1), tr("hud.rerolls", 2), 10, true, "",
                    all ? sampleAll() :
                    List.of(new HudView.Row("Current", book("unbreaking", 3), 17, false, false),
                            new HudView.Row("+1", book("efficiency", 4), 24, false, true),
                            new HudView.Row("+2", book("mending", 1), 10, true, true),
                            new HudView.Row("+3", book("sharpness", 5), 23, false, true)),
                    List.of(new HudView.Row("II", book("protection", 4), 22, false, true),
                            new HudView.Row("III", "—", -1, false, true),
                            new HudView.Row("IV", "—", -1, false, true)), false, true);
        }
        return view;
    }
    private static String book(String enchantment, int level) { return VtpUi.enchantment("minecraft:" + enchantment) + " " + fmtLvl(level); }
    private static List<HudView.Row> sampleAll() {
        String paper = TradeText.name("minecraft:paper", "minecraft:emerald") + " ×24", shelf = TradeText.name("minecraft:emerald", "minecraft:bookshelf");
        return List.of(
            sample("Current", book("unbreaking", 3), 17, false, Items.ENCHANTED_BOOK), sample("Current", paper, 1, false, Items.PAPER),
            sample("+1", shelf, 9, false, Items.BOOKSHELF), sample("+1", book("efficiency", 4), 24, false, Items.ENCHANTED_BOOK),
            sample("+2", book("mending", 1), 10, true, Items.ENCHANTED_BOOK), sample("+2", shelf, 9, false, Items.BOOKSHELF));
    }
    private static HudView.Row sample(String label, String text, int price, boolean match, net.minecraft.world.item.Item icon) {
        return new HudView.Row(label, text, price, match, true, VtpIcons.of(icon));
    }
    public static void renderPreview(GuiGraphicsExtractor g, int percent, boolean levels, boolean all) {
        render(g, previewView(all), 1, percent, levels);
    }
    /** Bottom edge of the previewed target panel; the rest of the HUD's left column is always free. */
    public static int previewTargetBottom(int screenWidth, int screenHeight, int percent, boolean levels) {
        var view = previewView(allTrades);
        var layout = layout(view, screenWidth, screenHeight, percent, levels);
        return (int) Math.ceil((layout.top() + targetHeight(view)) * layout.scale());
    }

    public static int rowsHeight(List<HudView.Row> rows) { return 26 + rows.size() * 16; }

    public static HudSize.Layout layout(HudView view, int screenWidth, int screenHeight, int percent, boolean levels) {
        int rightHeight = rowsHeight(view.trades());
        if (view.locked() && levels && !view.levels().isEmpty()) rightHeight += 6 + rowsHeight(view.levels());
        return HudSize.layout(screenWidth, screenHeight, Math.max(targetHeight(view), rightHeight), percent);
    }

    private static void render(GuiGraphicsExtractor g, HudView view, float opacity, int percent, boolean levels) {
        var mc = Minecraft.getInstance();
        var layout = layout(view, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), percent, levels);
        g.pose().pushMatrix();
        try {
            g.pose().scale(layout.scale(), layout.scale());
            renderTarget(g, mc.font, view, layout.left(), layout.top(), layout.panelWidth(), opacity);
            if (view.trades().isEmpty()) return;
            int bottom = renderRows(g, mc.font, layout.right(), layout.top(), layout.panelWidth(),
                    tr(view.locked() ? "hud.locked_trades" : "hud.trades"), view.trades(),
                    VtpIcons.profession(view.profession().substring(view.profession().indexOf(':') + 1)), opacity);
            int levelHeight = rowsHeight(view.levels());
            if (levels && !view.levels().isEmpty() && bottom + 6 + levelHeight <= layout.bottom())
                renderRows(g, mc.font, layout.right(), bottom + 6, layout.panelWidth(),
                        tr(view.locked() ? "hud.predicted" : "hud.level_preview"), view.levels(), VtpIcons.of(Items.EXPERIENCE_BOTTLE), opacity);
        } finally {
            g.pose().popMatrix();
        }
    }

    private void resetFade() { fade.reset(); world = null; lastFrame = 0; }
    private static int targetHeight(HudView view) { return view.warning().isEmpty() ? 61 : 75; }
    private static void text(GuiGraphicsExtractor g, Font font, String value, int x, int y, int color, float opacity) {
        g.text(font, value, x, y, VtpUi.alpha(color, opacity));
    }

    public static void renderTarget(GuiGraphicsExtractor g, Font font, HudView view, int x, int y, int width) {
        renderTarget(g, font, view, x, y, width, 1);
    }

    public static void renderTarget(GuiGraphicsExtractor g, Font font, HudView view, int x, int y, int width, float opacity) {
        if (opacity < 4f / 255) return;
        VtpUi.panel(g, x, y, width, targetHeight(view), 0.7f * opacity);
        HudItems.render(g, view.icon(), x + 7, y + 5, opacity);
        text(g, font, tr("hud.target"), x + 29, y + 9, VtpUi.HUD_TEXT, opacity);
        text(g, font, VtpUi.fitBook(font, view.target(), width - 16), x + 8, y + 27, VtpUi.HUD_TEXT, opacity);
        text(g, font, VtpUi.fit(font, view.result(), width - (view.price() >= 0 ? 55 : 16)),
                x + 8, y + 43, view.found() ? VtpUi.accentText() : VtpUi.HUD_MUTED, opacity);
        if (view.price() >= 0) {
            String price = String.valueOf(view.price());
            text(g, font, price, x + width - 27 - font.width(price), y + 43, VtpUi.HUD_TEXT, opacity);
            HudItems.render(g, emerald(), x + width - 24, y + 38, opacity);
        }
        if (!view.warning().isEmpty())
            text(g, font, VtpUi.fit(font, view.warning(), width - 16), x + 8, y + 59, 0xFFFFCC66, opacity);
    }

    private static int renderRows(GuiGraphicsExtractor g, Font font, int x, int y, int width,
                                  String title, List<HudView.Row> rows, ItemStack icon, float opacity) {
        int height = rowsHeight(rows);
        VtpUi.panel(g, x, y, width, height, 0.7f * opacity);
        HudItems.render(g, icon, x + 7, y + 5, opacity);
        text(g, font, VtpUi.fit(font, title, width - 56), x + 29, y + 9, VtpUi.HUD_TEXT, opacity);
        HudItems.render(g, emerald(), x + width - 24, y + 5, opacity);
        int nameX = rows.stream().anyMatch(row -> !row.label().isEmpty()) ? 27 : 8;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            int ry = y + 27 + i * 16;
            if (row.match()) g.fill(x + 3, ry - 3, x + 4, ry + 10, VtpUi.alpha(VtpUi.accent(), 0.7f * opacity));
            // Trades of one round share its marker, so each round reads as a group.
            if (i == 0 || !row.label().equals(rows.get(i - 1).label()))
                text(g, font, rowMarker(row), x + 8, ry, VtpUi.HUD_MUTED, opacity);
            int inset = row.icon().isEmpty() ? 0 : 19;
            if (inset > 0) HudItems.render(g, row.icon(), x + nameX - 1, ry - 4, opacity);
            text(g, font, VtpUi.fitEnchantments(font, row.text(), width - nameX - inset - 25), x + nameX + inset, ry,
                    row.match() ? VtpUi.accentText() : row.unavailable() ? VtpUi.HUD_MUTED : VtpUi.HUD_TEXT, opacity);
            if (row.price() >= 0) {
                String price = String.valueOf(row.price());
                text(g, font, price, x + width - 10 - font.width(price), ry, VtpUi.HUD_MUTED, opacity);
            }
        }
        return y + height;
    }
}