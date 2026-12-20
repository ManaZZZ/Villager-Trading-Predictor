package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** 26.1–26.3 button render adapter: the game passes mouse position and partial tick. */
public abstract class VtpButtonBase extends Button {
    protected VtpButtonBase(int x, int y, int w, int h, Component message, OnPress onPress) {
        super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
    }
    @Override protected final void extractContents(GuiGraphicsExtractor g, int mx, int my, float delta) { extractButton(g, mx, my, delta); }
    protected abstract void extractButton(GuiGraphicsExtractor g, int mx, int my, float delta);
    protected boolean hoveredOrFocused() { return isHoveredOrFocused(); }
}
