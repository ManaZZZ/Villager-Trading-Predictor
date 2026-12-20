package net.manaz.vtp.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Discrete native mouse/keyboard slider: a caption above a thin track, without a surrounding box. */
class VtpSlider extends VtpSliderBase {
    private final int min, max;
    private final IntFunction<String> label;
    private final IntConsumer change;
    private IntFunction<String> caption;

    VtpSlider(int x, int y, int width, int min, int max, int initial,
              IntFunction<String> label, IntConsumer change) {
        super(x, y, width, VtpUi.CONTROL, Component.empty(), (Math.clamp(initial, min, max) - min) / (double) (max - min));
        this.min = min; this.max = max; this.label = label; this.change = change;
        updateMessage();
    }
    /** Drawn instead of the label when a neighbouring field already shows the number. */
    VtpSlider caption(IntFunction<String> value) { caption = value; return this; }
    int amount() { return min + (int) Math.round(value * (max - min)); }
    void sync(int amount) {
        value = (Math.clamp(amount, min, max) - min) / (double) (max - min);
        updateMessage();
    }
    @Override protected void applyValue() { change.accept(amount()); }
    @Override protected void updateMessage() { setMessage(Component.literal(label.apply(amount()))); }
    @Override protected void extractSlider(GuiGraphicsExtractor g, int mx, int my, float delta) {
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY(), track = y + height - 6;
        boolean hot = active && hoveredOrFocused();
        String text = caption == null ? getMessage().getString() : caption.apply(amount());
        g.text(font, VtpUi.fit(font, text, width), x, y + 2, hot ? VtpUi.TEXT : VtpUi.MUTED, true);
        int handle = x + (int) Math.round((width - 4) * value);
        g.fill(x, track, x + width, track + 2, 0xFF505050);
        g.fill(x, track, handle, track + 2, VtpUi.accent());
        g.fill(handle, track - 2, handle + 4, track + 4, hot ? VtpUi.TEXT : 0xFFD0D0D0);
        if (hot) handleCursor(g);
    }
}
