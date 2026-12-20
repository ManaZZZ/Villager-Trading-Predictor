package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** 26.1–26.3 widget render adapter: the game passes mouse position and partial tick. */
public abstract class VtpWidgetBase extends AbstractWidget {
    protected VtpWidgetBase(int x, int y, int w, int h, Component message) { super(x, y, w, h, message); }
    @Override protected final void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) { extractWidget(g, mx, my, delta); }
    protected abstract void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta);
}
