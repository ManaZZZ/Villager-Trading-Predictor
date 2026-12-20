package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 26.4 screen render adapter: mouse position and partial tick come from the extractor. */
public abstract class VtpScreenBase extends Screen {
    protected VtpScreenBase(Component title) { super(title); }
    @Override public final void extractRenderState(GuiGraphicsExtractor g) { extractScreen(g, g.mouseX(), g.mouseY(), g.partialTicks()); }
    /** Draws the screen; call {@link #extractWidgets} for the native widget pass. */
    protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) { extractWidgets(g, mx, my, delta); }
    protected final void extractWidgets(GuiGraphicsExtractor g, int mx, int my, float delta) { super.extractRenderState(g); }
    /** The same pass without hover effects or tooltips, for widgets under an open menu. */
    protected final void extractWidgetsWithoutMouse(GuiGraphicsExtractor g, float delta) { g.extractWithoutMouse(() -> super.extractRenderState(g)); }
    protected static void extractWidget(AbstractWidget widget, GuiGraphicsExtractor g, int mx, int my, float delta) {
        widget.extractRenderState(g);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        if (hasBackground()) super.extractBackground(g);
    }
    protected boolean hasBackground() { return true; }
}
