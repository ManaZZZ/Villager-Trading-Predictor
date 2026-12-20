package net.manaz.vtp.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Keeps vanilla editing, selection, IME and caret placement; replaces the box with a flat underlined field. */
public class VtpEditBox extends VtpEditBoxBase {
    private final VtpMotion.Glide focus = new VtpMotion.Glide(0.18);
    public VtpEditBox(Font font, int x, int y, int w, int h, Component label) {
        super(font, x, y, w, h, label);
        setTextColor(VtpUi.TEXT); setTextColorUneditable(VtpUi.MUTED); setTextShadow(true);
    }
    /** Only suppresses the vanilla sprite: text placement reads the private field, which stays bordered. */
    @Override public boolean isBordered() { return false; }
    @Override public int getInnerWidth() { return width - 8; }

    /** A right click empties the field and leaves the cursor in it, like vanilla's creative search. */
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return super.mouseClicked(event, doubleClick);
        if (!isActive() || !isMouseOver(event.x(), event.y())) return false;
        setValue("");
        return true;
    }

    /** Version-neutral: the visibility setter moved between 26.3 and 26.4. */
    public void show(boolean shown) { visible = shown; }

    @Override protected void extractField(GuiGraphicsExtractor g) {
        if (!visible) return;
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        g.fill(x, y + 1, x + w, y + h - 1, 0x60000000);
        g.fill(x, y + h - 2, x + w, y + h - 1, active ? 0xFF606060 : VtpUi.EDGE);
        float glow = focus.sample(active && isFocused() ? 1 : 0);
        int length = Math.round(w * glow), start = x + (w - length) / 2;
        if (length > 0) g.fill(start, y + h - 2, start + length, y + h - 1, VtpUi.alpha(VtpUi.accent(), glow));
    }
}
