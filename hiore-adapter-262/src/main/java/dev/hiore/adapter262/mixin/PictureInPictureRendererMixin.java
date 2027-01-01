package dev.hiore.adapter262.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.hiore.adapter262.PipPlacement;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PictureInPictureRenderer.class)
abstract class PictureInPictureRendererMixin {
    @ModifyExpressionValue(method = "blitTexture", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/state/gui/pip/PictureInPictureRenderState;pose()Lorg/joml/Matrix3x2fc;"))
    private Matrix3x2fc hiore$place(Matrix3x2fc original, PictureInPictureRenderState picture, GuiRenderState gui) {
        return ((PipPlacement.Owner) (Object) gui).hiore$placement().pose(picture, original);
    }
}
