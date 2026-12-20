package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.*;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.List;

import static net.manaz.vtp.VtpText.tr;

/**
 * The one thing players most often get wrong, on every page: a button that unfolds its explanation upwards while
 * hovered or focused. The screen draws the panel itself, because it covers other widgets.
 */
final class VtpRerollHelp extends VtpWidgetBase {
    private final List<String> paragraphs = List.of(tr("help_rerolls.novice"), tr("help_rerolls.levels"), tr("help_rerolls.others"));
    private static final int PARAGRAPH = 5;
    private final VtpMotion.Value hover = new VtpMotion.Value();
    private final VtpMotion.Glide motion = new VtpMotion.Glide(0.24);
    private final int panelWidth;

    VtpRerollHelp(int x, int y, int w, int panelWidth) {
        super(x, y, w, VtpUi.CONTROL, VtpText.text("help_rerolls.title"));
        this.panelWidth = panelWidth;
    }
    @Override protected void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta) {
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY();
        float glow = hover.sample(isHovered() || isFocused() ? 1 : 0);
        VtpUi.panel(g, x, y, width, height, 1);
        if (glow > 0) g.fill(x + 1, y + 1, x + width - 1, y + height - 1, VtpUi.alpha(0xFFFFFFFF, glow * 0.10f));
        String label = VtpUi.fit(font, getMessage().getString(), width - 4);
        g.text(font, label, x + (width - font.width(label)) / 2, y + (height - 8) / 2, VtpUi.TEXT, true);
    }
    /** @param covered the villager menu is open under the cursor, so nothing below it is hovered */
    void extractPanel(GuiGraphicsExtractor g, boolean covered) {
        float t = motion.sample(!covered && isHovered() || isFocused() ? 1 : 0);
        if (t == 0) return;
        var font = Minecraft.getInstance().font;
        int w = panelWidth - 2 * VtpUi.PAD, h = 2 * VtpUi.PAD - 2 - PARAGRAPH;
        for (String text : paragraphs) h += font.split(Component.literal(text), w).size() * 10 + PARAGRAPH;
        int x = getX(), end = getY() - 2, top = end - Math.round(h * t);
        if (end - top < 5) return;
        VtpUi.panel(g, x, top, panelWidth, end - top, 1);
        // The text stays put while the panel's upper edge uncovers it.
        g.enableScissor(x + 1, top + 2, x + panelWidth - 1, end - 2);
        int y = end - h + VtpUi.PAD;
        for (int i = 0; i < paragraphs.size(); i++) {
            for (var line : font.split(Component.literal(paragraphs.get(i)), w)) {
                g.text(font, line, x + VtpUi.PAD, y, i == 0 ? VtpUi.TEXT : VtpUi.MUTED, true);
                y += 10;
            }
            y += PARAGRAPH;
        }
        g.disableScissor();
    }
    /** Hovering already shows everything. */
    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {}
    @Override public boolean shouldTakeFocusAfterInteraction() { return false; }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        output.add(NarratedElementType.USAGE, String.join(" ", paragraphs));
    }
}
