package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** 26.4 widget render adapter: mouse position and partial tick come from the extractor. */
public abstract class VtpWidgetBase extends AbstractWidget {
    protected VtpWidgetBase(int x, int y, int w, int h, Component message) { super(x, y, w, h, message); }
    @Override protected final void extractWidgetRenderState(GuiGraphicsExtractor g) { extractWidget(g, g.mouseX(), g.mouseY(), g.partialTicks()); }
    protected abstract void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta);
}
