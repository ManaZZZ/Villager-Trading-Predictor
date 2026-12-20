package net.manaz.vtp.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.manaz.vtp.render.HudFade;
import net.manaz.vtp.render.HudItemOpacity;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Only VTP's explicitly tagged icon draws get tinted; inventory/hotbar items keep native opacity.
 * Other mods may change the same draw. The fade is cosmetic, so it gives way instead of stopping the game.
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @ModifyExpressionValue(method = "submitBlitFromItemAtlas", at = @At(value = "CONSTANT", args = "intValue=-1"), require = 0)
    private int vtp$fadeHudIcon(int color, @Local(argsOnly = true) GuiItemRenderState item) {
        float opacity = ((HudItemOpacity) (Object) item).vtp$getOpacity();
        return opacity < 1 ? HudFade.itemTint(color, opacity) : color;
    }
}
