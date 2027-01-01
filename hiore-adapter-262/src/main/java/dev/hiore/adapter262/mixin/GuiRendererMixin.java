package dev.hiore.adapter262.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.hiore.adapter262.SceneCompositor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {
    @Shadow @Final private List<?> draws;
    @Shadow private StagedVertexBuffer.Draw previousDraw;
    @Shadow private int firstDrawIndexAfterBlur;
    @Unique private final SceneCompositor hiore$layers = new SceneCompositor(this::hiore$drawRange);

    @Invoker("executeDrawRange")
    public abstract void hiore$drawRange(Supplier<String> name, RenderTarget target, GpuBufferSlice transforms,
                                         int start, int end);

    @Inject(method = "render", at = @At("HEAD"))
    private void hiore$reset(CallbackInfo ci) {
        hiore$layers.reset();
    }

    @Inject(method = "addElementToMesh", at = @At("HEAD"), cancellable = true)
    private void hiore$mark(GuiElementRenderState element, CallbackInfo ci) {
        if (hiore$layers.mark(element, draws.size())) {
            previousDraw = null;
            ci.cancel();
        }
    }

    @Inject(method = "executeDrawRange", at = @At("HEAD"), cancellable = true)
    private void hiore$compose(Supplier<String> name, RenderTarget target, GpuBufferSlice transforms,
                               int start, int end, CallbackInfo ci) {
        if (hiore$layers.execute(name, target, transforms, start, end, firstDrawIndexAfterBlur < draws.size())) {
            ci.cancel();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void hiore$release(CallbackInfo ci) {
        hiore$layers.close();
    }
}
