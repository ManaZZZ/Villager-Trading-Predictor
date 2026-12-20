package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 26.1–26.3 screen render adapter: the game passes mouse position and partial tick. */
public abstract class VtpScreenBase extends Screen {
    protected VtpScreenBase(Component title) { super(title); }
    @Override public final void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) { extractScreen(g, mx, my, delta); }
    /** Draws the screen; call {@link #extractWidgets} for the native widget pass. */
    protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) { extractWidgets(g, mx, my, delta); }
    protected final void extractWidgets(GuiGraphicsExtractor g, int mx, int my, float delta) { super.extractRenderState(g, mx, my, delta); }
    /** The same pass without hover effects or tooltips, for widgets under an open menu. */
    protected final void extractWidgetsWithoutMouse(GuiGraphicsExtractor g, float delta) { super.extractRenderState(g, -1, -1, delta); }
    protected static void extractWidget(AbstractWidget widget, GuiGraphicsExtractor g, int mx, int my, float delta) {
        widget.extractRenderState(g, mx, my, delta);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (hasBackground()) super.extractBackground(g, mx, my, delta);
    }
    protected boolean hasBackground() { return true; }
}
