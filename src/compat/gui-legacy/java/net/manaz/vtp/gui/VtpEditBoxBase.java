package net.manaz.vtp.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** 26.1–26.3 edit box adapter: VTP's flat field first, then vanilla text, caret and selection. */
public abstract class VtpEditBoxBase extends EditBox {
    protected VtpEditBoxBase(Font font, int x, int y, int w, int h, Component label) { super(font, x, y, w, h, label); }
    @Override public void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        extractField(g);
        super.extractWidgetRenderState(g, mx, my, delta);
    }
    protected abstract void extractField(GuiGraphicsExtractor g);
}
