package net.manaz.vtp.render;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 26.1–26.3 HUD element adapter: Fabric passes the delta tracker separately. */
public abstract class VtpHudElementBase implements HudElement {
    @Override public final void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) { extractHud(g); }
    protected abstract void extractHud(GuiGraphicsExtractor g);
}
