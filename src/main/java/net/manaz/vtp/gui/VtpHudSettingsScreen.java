package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;

import net.manaz.vtp.VtpPersistence;
import net.manaz.vtp.render.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import java.util.EnumMap;

import static net.manaz.vtp.VtpText.tr;

/**
 * Draft HUD options beside a live, unblurred preview. The panel takes the free space under the HUD's target panel,
 * so it reads as one more HUD panel and covers none of the others at normal sizes. It arrives there from the
 * Appearance panel it was opened from, while the preview comes down from the top edge.
 */
public final class VtpHudSettingsScreen extends VtpMenuScreen {
    public static final int HEIGHT = 167;
    private static final int MARGIN = 6;
    private final Screen parent;
    private boolean enabled = VillagerHudRenderer.isEnabled(), levels = VillagerHudRenderer.isShowLevels(),
            all = VillagerHudRenderer.isAllTrades(), resizing, cleared;
    private int percent = HudSize.percent();
    private HudVisibility.Mode mode = HudVisibility.mode();
    private String seconds = String.valueOf(HudVisibility.seconds()), range = String.valueOf(HudVisibility.range());
    private final EnumMap<HudVisibility.Mode, VtpButton> choices = new EnumMap<>(HudVisibility.Mode.class);
    private VtpEditBox timeBox, rangeBox;
    private VtpButton toggle, preview, trades, apply;
    private VtpSlider size;
    private int x, y, w;
    private final VtpMotion.Glide arrival = new VtpMotion.Glide(0.28);
    private final int fromX, fromY, fromHeight;
    /** @param fromX position and height of the panel this one grows out of */
    VtpHudSettingsScreen(Screen parent, int fromX, int fromY, int fromHeight) {
        super(VtpText.text("hud.settings")); this.parent = parent;
        this.fromX = fromX; this.fromY = fromY; this.fromHeight = fromHeight;
    }
    public int previewPercent() { return percent; }
    public boolean isResizing() { return resizing; }

    @Override protected void init() {
        w = Math.min(VtpUi.PANEL, (width - 20) / 2); x = MARGIN; y = height - HEIGHT - MARGIN;
        choices.clear(); resizing = cleared = false;
        int inner = w - 2 * VtpUi.PAD, start = x + VtpUi.PAD, half = (inner - 4) / 2;
        size = addRenderableWidget(new VtpSlider(start, y + VtpUi.HEADER, inner - 40, HudSize.MIN, HudSize.MAX, percent,
                amount -> tr("hud.size_value", amount), amount -> percent = amount) {
            @Override public void onClick(MouseButtonEvent event, boolean twice) {
                resizing = true; super.onClick(event, twice);
            }
            @Override public void onRelease(MouseButtonEvent event) { resizing = cleared = false; super.onRelease(event); }
        }).caption(amount -> tr("hud.size_short", amount));
        size.setTooltip(Tooltip.create(VtpText.text("hud.size_hint")));
        addRenderableWidget(new VtpButton(tr("hud.reset_size"), start + inner - 34, y + VtpUi.HEADER, 34,
                () -> { percent = HudSize.DEFAULT; size.sync(percent); }).flat(VtpUi.CONTROL).caption(tr("reset")))
                .setTooltip(Tooltip.create(VtpText.text("hud.reset_size_hint")));
        toggle = addRenderableWidget(new VtpButton("", start, y + 43, inner, () -> { enabled = !enabled; update(); }));
        preview = addRenderableWidget(new VtpButton("", start, y + 59, inner, () -> { levels = !levels; update(); }));
        trades = addRenderableWidget(new VtpButton("", start, y + 75, inner, () -> { all = !all; update(); }));
        // With only two choices, the previous one is also the next.
        toggle.cycles(() -> { enabled = !enabled; update(); });
        preview.cycles(() -> { levels = !levels; update(); });
        trades.cycles(() -> { all = !all; update(); });
        for (var row : new VtpButton[]{toggle, preview, trades}) row.setHeight(VtpUi.ROW);
        preview.setTooltip(Tooltip.create(VtpText.text("hud.levels_hint")));
        trades.setTooltip(Tooltip.create(VtpText.text("hud.librarian_hint")));
        for (var choice : HudVisibility.Mode.values()) {
            int index = choice.ordinal(), count = HudVisibility.Mode.values().length;
            int from = index * inner / count, to = (index + 1) * inner / count;
            VtpButton option = addRenderableWidget(new VtpButton(choice.label(), start + from, y + 103, to - from,
                    () -> { mode = choice; update(); }).flat(VtpUi.ROW).caption(tr("hide." + choice.id() + "_short")));
            option.setTooltip(Tooltip.create(VtpText.text("hide." + choice.id() + "_hint")));
            choices.put(choice, option);
        }
        // Both fields share one slot: only the selected rule's value is shown.
        timeBox = addRenderableWidget(new VtpEditBox(font, start + font.width(tr("hide.time_label")) + 6, y + 119, 34, 20, VtpText.text("hide.time_field")));
        timeBox.setMaxLength(4); timeBox.setValue(seconds); timeBox.setResponder(value -> { seconds = value; update(); });
        timeBox.setTooltip(Tooltip.create(VtpText.text("hide.time_field_hint")));
        rangeBox = addRenderableWidget(new VtpEditBox(font, start + font.width(tr("hide.range_label")) + 6, y + 119, 28, 20, VtpText.text("hide.range_field")));
        rangeBox.setMaxLength(3); rangeBox.setValue(range); rangeBox.setResponder(value -> { range = value; update(); });
        rangeBox.setTooltip(Tooltip.create(VtpText.text("hide.range_field_hint")));
        addRenderableWidget(new VtpButton(tr("cancel"), start, y + 141, half, this::leave));
        apply = addRenderableWidget(new VtpButton(tr("apply"), start + inner - half, y + 141, half, () -> { if (valid()) onClose(); }));
        update();
    }
    private static boolean number(String value, int min, int max) {
        try { int n = Integer.parseInt(value); return n >= min && n <= max; }
        catch (NumberFormatException ignored) { return false; }
    }
    private boolean valid() {
        return (mode != HudVisibility.Mode.TIME || number(seconds, 1, 3600))
                && (mode != HudVisibility.Mode.RANGE || number(range, 1, 256));
    }
    private void update() {
        choices.forEach((choice, button) -> button.selected(mode == choice));
        if (toggle != null) {
            toggle.setMessage(VtpText.text(enabled ? "hud.enabled_on" : "hud.enabled_off"));
            toggle.row(tr("hud.show"), tr(enabled ? "on" : "off"));
        }
        if (preview != null) {
            preview.setMessage(VtpText.text(levels ? "hud.levels_on" : "hud.levels_off"));
            preview.row(tr("hud.level_preview"), tr(levels ? "on" : "off"));
        }
        if (trades != null) {
            trades.setMessage(VtpText.text(all ? "hud.librarian_all" : "hud.librarian_books"));
            trades.row(tr("hud.librarian"), tr(all ? "hud.all" : "hud.books"));
        }
        HudView.previewAllTrades(all);
        gate(timeBox, mode == HudVisibility.Mode.TIME, number(seconds, 1, 3600));
        gate(rangeBox, mode == HudVisibility.Mode.RANGE, number(range, 1, 256));
        if (apply != null) apply.active = valid();
    }
    private static void gate(VtpEditBox box, boolean used, boolean valid) {
        if (box == null) return;
        box.active = used; box.show(used);
        box.setTextColor(valid ? VtpUi.TEXT : VtpUi.INVALID);
    }
    @Override protected boolean hasBackground() { return false; }
    @Override protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) {
        float t = arrival.sample(1);
        // The menu's dark background clears up instead of disappearing at once.
        if (t < 1) g.fill(0, 0, width, height, VtpUi.alpha(0xFF000000, 0.5f * (1 - t)));
        // Preview ignores the visibility rule and toggle so size can always be adjusted.
        g.pose().pushMatrix();
        g.pose().translate(0, Math.round((t - 1) * height));
        VillagerHudRenderer.renderPreview(g, percent, levels, all);
        g.pose().popMatrix();
        boolean covering = VillagerHudRenderer.previewTargetBottom(width, height, percent, levels) > y;
        // Step aside only when the HUD grows into this panel, and stay aside until that drag ends.
        cleared |= resizing && covering;
        if (cleared) {
            VtpUi.frame(g, x, size.getY() - 4, w, 28);
            extractWidget(size, g, mx, my, delta);
            return;
        }
        if (t == 1) { extractPanel(g, HEIGHT, covering, mx, my, delta); return; }
        int shown = VtpMotion.lerp(t, fromHeight, HEIGHT);
        g.pose().pushMatrix();
        g.pose().translate(Math.round((1 - t) * (fromX - x)), Math.round((1 - t) * (fromY - y)));
        extractPanel(g, shown, covering, t > 0.95f ? mx : -1, t > 0.95f ? my : -1, delta);
        g.pose().popMatrix();
    }
    /** @param shown how much of the panel's height is there yet */
    private void extractPanel(GuiGraphicsExtractor g, int shown, boolean covering, int mx, int my, float delta) {
        VtpUi.panel(g, x, y, w, shown, covering ? 0.96f : 0.88f);
        if (shown < HEIGHT) g.enableScissor(x + 1, y + 1, x + w - 1, y + shown - 1);
        VtpUi.header(g, font, VtpIcons.of(Items.ENDER_EYE), getTitle().getString(), x, y, w - 37, mx, my);
        if (HudView.current() == null) sample(g, mx, my);
        g.text(font, tr("hide.title"), x + VtpUi.PAD, y + 94, VtpUi.MUTED);
        switch (mode) {
            case NEVER -> rule(g, tr("hide.never_rule"), mx, my);
            case LOOKING -> rule(g, tr("hide.looking_rule"), mx, my);
            case TIME -> { rule(g, tr("hide.time_label"), mx, my); unit(g, timeBox, tr("hide.seconds"), mx, my); }
            case RANGE -> { rule(g, tr("hide.range_label"), mx, my); unit(g, rangeBox, tr("hide.blocks"), mx, my); }
        }
        if (mx < 0) extractWidgetsWithoutMouse(g, delta); else extractWidgets(g, mx, my, delta);
        if (shown < HEIGHT) g.disableScissor();
    }
    private void sample(GuiGraphicsExtractor g, int mx, int my) {
        int start = x + w - VtpUi.PAD - font.width(tr("hud.sample"));
        g.text(font, tr("hud.sample"), start, y + 9, VtpUi.MUTED);
        if (mx >= start && mx < x + w - VtpUi.PAD && my >= y + 5 && my < y + 21)
            VtpUi.tooltip(g, font, tr("hud.sample_hint"), mx, my);
    }
    private void rule(GuiGraphicsExtractor g, String text, int mx, int my) {
        VtpUi.text(g, font, text, x + VtpUi.PAD, y + 125, w - 2 * VtpUi.PAD, VtpUi.MUTED, mx, my);
    }
    private void unit(GuiGraphicsExtractor g, EditBox box, String text, int mx, int my) {
        int start = box.getX() + box.getWidth() + 6;
        VtpUi.text(g, font, text, start, y + 125, x + w - VtpUi.PAD - start, VtpUi.MUTED, mx, my);
    }
    @Override public void removed() { HudView.previewAllTrades(null); super.removed(); }
    /** Every way out keeps the changes, except for Cancel. A number that is not valid leaves the old one in place. */
    @Override public void onClose() {
        VillagerHudRenderer.setEnabled(enabled); VillagerHudRenderer.setShowLevels(levels);
        VillagerHudRenderer.setAllTrades(all); HudSize.set(percent);
        HudVisibility.configure(mode, number(seconds, 1, 3600) ? Integer.parseInt(seconds) : HudVisibility.seconds(),
                number(range, 1, 256) ? Integer.parseInt(range) : HudVisibility.range());
        VtpPersistence.saveGlobalSettings();
        leave();
    }
    private void leave() {
        if (parent instanceof VtpSettingsScreen settings) settings.returnFrom(x, y, HEIGHT, g -> VillagerHudRenderer.renderPreview(g, percent, levels, all));
        ClientCompat.setScreen(minecraft, parent);
    }
    @Override protected void closeMenu() { onClose(); if (parent instanceof VtpMenuScreen menu) menu.closeMenu(); }
    @Override public boolean isPauseScreen() { return false; }
}