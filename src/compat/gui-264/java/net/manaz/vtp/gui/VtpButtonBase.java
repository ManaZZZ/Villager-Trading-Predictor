package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** 26.4 button render adapter: mouse position and partial tick come from the extractor. */
public abstract class VtpButtonBase extends Button {
    protected VtpButtonBase(int x, int y, int w, int h, Component message, OnPress onPress) {
        super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
    }
    @Override protected final void extractContents(GuiGraphicsExtractor g) { extractButton(g, g.mouseX(), g.mouseY(), g.partialTicks()); }
    protected abstract void extractButton(GuiGraphicsExtractor g, int mx, int my, float delta);
    protected boolean hoveredOrFocused() { return isHovered() || isFocused(); }
}
