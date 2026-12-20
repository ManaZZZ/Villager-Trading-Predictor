package net.manaz.vtp.render;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 26.4 HUD element adapter: the delta tracker lives on the extractor. */
public abstract class VtpHudElementBase implements HudElement {
    @Override public final void extractRenderState(GuiGraphicsExtractor g) { extractHud(g); }
    protected abstract void extractHud(GuiGraphicsExtractor g);
}
