package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** 26.4 slider render adapter: mouse position and partial tick come from the extractor. */
public abstract class VtpSliderBase extends AbstractSliderButton {
    protected VtpSliderBase(int x, int y, int w, int h, Component message, double value) { super(x, y, w, h, message, value); }
    @Override public final void extractWidgetRenderState(GuiGraphicsExtractor g) { extractSlider(g, g.mouseX(), g.mouseY(), g.partialTicks()); }
    protected abstract void extractSlider(GuiGraphicsExtractor g, int mx, int my, float delta);
    protected boolean hoveredOrFocused() { return isHovered() || isFocused(); }
}
