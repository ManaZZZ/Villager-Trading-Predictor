package net.manaz.vtp.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/**
 * Native button input, sound and narration in three weights: framed for actions, flat for tabs and segments,
 * and a label/value row for options. Accent color only marks a selected choice or a confirmed result.
 */
public final class VtpButton extends VtpButtonBase {
    private enum Style { FRAMED, FLAT, ROW }
    /** How far an option row reaches past its text, so that the highlight surrounds it as in a list. */
    public static final int ROW_INSET = 5;
    private final VtpMotion.Value hover = new VtpMotion.Value();
    private Style style = Style.FRAMED;
    private Item icon;
    private String caption, value = "";
    private boolean selected;
    private Runnable previous;

    public VtpButton(String label, int x, int y, int width, Runnable action) {
        super(x, y, width, VtpUi.CONTROL, Component.literal(label), ignored -> action.run());
    }
    public void show(boolean shown) { visible = shown; }
    public VtpButton icon(Item item) { icon = item; return this; }
    public VtpButton selected(boolean state) { selected = state; return this; }
    public boolean isSelected() { return selected; }
    public VtpButton flat(int rowHeight) { style = Style.FLAT; height = rowHeight; return this; }
    /** Short drawn text; the full label still reaches narration. */
    public VtpButton caption(String text) { caption = text; return this; }
    /** Created at the width of its text column; the row itself reaches further on both sides. */
    public VtpButton row(String label, String current) {
        if (style != Style.ROW) { setX(getX() - ROW_INSET); setWidth(width + 2 * ROW_INSET); }
        style = Style.ROW; caption = label; value = current; return this;
    }
    /** For a setting that steps through its choices: a right click steps back. */
    public VtpButton cycles(Runnable back) { previous = back; return this; }
    @Override protected boolean isValidClickButton(MouseButtonInfo info) {
        return super.isValidClickButton(info) || previous != null && info.button() == InputConstants.MOUSE_BUTTON_RIGHT;
    }
    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) previous.run(); else super.onClick(event, doubleClick);
    }

    @Override protected void extractButton(GuiGraphicsExtractor g, int mx, int my, float delta) {
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY(), textY = y + (height - 8) / 2;
        boolean hot = active && hoveredOrFocused();
        float glow = hover.sample(hot ? 1 : 0);
        if (style == Style.FRAMED) VtpUi.panel(g, x, y, width, height, 1);
        int edge = style == Style.ROW ? 0 : 1;
        if (glow > 0) g.fill(x + edge, y + 1, x + width - edge, y + height - 1, VtpUi.alpha(0xFFFFFFFF, glow * 0.10f));
        if (selected) g.fill(x + 3, y + height - 2, x + width - 3, y + height - 1, VtpUi.accent());

        String label = caption == null ? getMessage().getString() : caption;
        boolean emphasized = selected || active && (style != Style.FLAT || hot);
        // A framed button is only selected to confirm success, such as Calibrated on the merchant screen.
        int color = selected && style == Style.FRAMED ? VtpUi.accentText() : emphasized ? VtpUi.TEXT : active ? VtpUi.MUTED : VtpUi.DISABLED;
        if (style == Style.ROW) {
            int inset = ROW_INSET + (icon == null ? 0 : 20), valueX = x + width - ROW_INSET - 2 - font.width(value);
            if (icon != null) g.item(VtpIcons.of(icon), x + ROW_INSET, y + (height - 16) / 2);
            VtpUi.text(g, font, label, x + inset, textY, valueX - x - inset - 4, color, mx, my);
            g.text(font, value, valueX, textY, hot ? VtpUi.TEXT : VtpUi.MUTED, true);
            return;
        }
        boolean showIcon = icon != null && width >= font.width(label) + 24;
        String fitted = VtpUi.fit(font, label, width - (showIcon ? 22 : 2));
        int start = x + (width - font.width(fitted) - (showIcon ? 19 : 0)) / 2;
        if (showIcon) { g.item(VtpIcons.of(icon), start, y + (height - 16) / 2); start += 19; }
        g.text(font, fitted, start, textY, color, true);
        if (isHovered() && !fitted.equals(label)) VtpUi.tooltip(g, font, label, mx, my);
    }
}
