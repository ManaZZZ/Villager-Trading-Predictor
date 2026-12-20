package net.manaz.vtp.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Implemented on MerchantScreen by VTP's shared mixin; called from Fabric's screen events and MerchantScreenHookMixin. */
public interface MerchantScreenHost {
    /** After the screen opened or was resized. */
    void vtp$initControls();
    /** After every tick of the screen. */
    void vtp$tickControls();
    /** After the merchant contents are drawn. */
    void vtp$extractPrediction(GuiGraphicsExtractor g, int mx, int my);
}
