package net.manaz.vtp.mixin;

import net.manaz.vtp.gui.MerchantScreenHost;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1–26.3 merchant hook: render methods receive the mouse position. */
@Mixin(MerchantScreen.class)
public abstract class MerchantScreenHookMixin {
    @Inject(method = "extractContents", at = @At("RETURN"))
    private void vtp$extractContents(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
        ((MerchantScreenHost) this).vtp$extractPrediction(g, mx, my);
    }
}
