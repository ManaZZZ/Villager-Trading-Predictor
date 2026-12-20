package net.manaz.vtp.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** 26.4 edit box adapter: VTP's flat field first, then vanilla text, caret and selection. */
public abstract class VtpEditBoxBase extends EditBox {
    protected VtpEditBoxBase(Font font, int x, int y, int w, int h, Component label) { super(font, x, y, w, h, label); }
    @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
        extractField(g);
        super.extractWidgetRenderState(g);
    }
    protected abstract void extractField(GuiGraphicsExtractor g);
}
