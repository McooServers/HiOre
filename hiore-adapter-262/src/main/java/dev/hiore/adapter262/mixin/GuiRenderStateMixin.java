package dev.hiore.adapter262.mixin;

import dev.hiore.adapter262.PipPlacement;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderState.class)
abstract class GuiRenderStateMixin implements PipPlacement.Owner {
    @Unique private final PipPlacement hiore$offsets = new PipPlacement();

    @Override
    public PipPlacement hiore$placement() { return hiore$offsets; }

    @Inject(method = "addPicturesInPictureState", at = @At("HEAD"))
    private void hiore$capture(PictureInPictureRenderState picture, CallbackInfo ci) {
        hiore$offsets.submitted(picture);
    }

    @Inject(method = "reset", at = @At("HEAD"))
    private void hiore$clear(CallbackInfo ci) {
        hiore$offsets.reset();
    }
}
