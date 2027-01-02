package dev.hiore.adapter262;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

public final class Fabric26Pipelines {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("hiore", "core/ore_sdf");
    private static final Identifier LOCATION = Identifier.fromNamespaceAndPath("hiore", "sdf_ui");
    public static final RenderPipeline SDF = build(LOCATION, SHADER, null);
    static final RenderPipeline PANEL = build(id("sdf_panel"), SHADER, "PANEL_MATERIAL");
    static final RenderPipeline PANEL_BLEND = build(id("sdf_panel_blend"), SHADER, "PANEL_MATERIAL");
    static final RenderPipeline STROKE = build(id("stroke"), id("core/ore_stroke"), "STROKE_PATH");
    static final RenderPipeline ARC = build(id("arc"), id("core/ore_stroke"), null);
    static final RenderPipeline TEXT_EFFECT = build(id("text_effect"), id("core/ore_text_effect"), "TEXT_EFFECT");

    static final RenderPipeline BACKDROP = RenderPipeline.builder()
            .withLocation(id("window_backdrop"))
            .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
            .withFragmentShader(id("core/ore_backdrop"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms", com.mojang.blaze3d.shaders.UniformType.UNIFORM_BUFFER).build())
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withPrimitiveTopology(com.mojang.blaze3d.PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(Optional.empty())
            .withCull(false).build();

    static final RenderPipeline COMPOSITE = RenderPipeline.builder()
            .withLocation(id("scene_composite"))
            .withVertexShader(Identifier.withDefaultNamespace("core/screenquad"))
            .withFragmentShader(id("core/ore_composite"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("DynamicTransforms", com.mojang.blaze3d.shaders.UniformType.UNIFORM_BUFFER)
                    .withSampler("InSampler").build())
            .withColorTargetState(new com.mojang.blaze3d.pipeline.ColorTargetState(
                    com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withPrimitiveTopology(com.mojang.blaze3d.PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(Optional.empty())
            .withCull(false)
            .build();

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("hiore", path);
    }

    private Fabric26Pipelines() {
    }

    public static void initialize() {
        LOG.info("[hiore] sdf pipeline sortKey={}", SDF.getSortKey());
    }

    private static RenderPipeline build(Identifier location, Identifier shader, String variant) {
        var format = VertexFormat.builder(0)
                .addAttribute("Position", GpuFormat.RGB32_FLOAT)
                .addAttribute("Color", GpuFormat.RGBA8_UNORM)
                .addAttribute("UV0", GpuFormat.RG32_FLOAT)
                .addAttribute("UV1", GpuFormat.RG16_SINT)
                .addAttribute("UV2", GpuFormat.RG16_SINT);
        if ("TEXT_EFFECT".equals(variant)) format.addAttribute("LineWidth", GpuFormat.R32_FLOAT);

        RenderPipeline base = RenderPipelines.GUI;
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(location)
                .withVertexShader(shader)
                .withFragmentShader(shader)
                .withVertexBinding(0, format.build())
                .withColorTargetState(base.getColorTargetState())
                .withDepthStencilState(Optional.ofNullable(base.getDepthStencilState()))
                .withCull(base.isCull())
                .withPolygonMode(base.getPolygonMode())
                .withPrimitiveTopology(base.getPrimitiveTopology());
        for (BindGroupLayout layout : base.getBindGroupLayouts()) {
            builder.withBindGroupLayout(layout);
        }
        // Each SDF sample emits straight RGB and its weighted alpha. Sum premultiplied samples
        // on transparent pixels so overlapping translucent gradients and shadows do not darken.
        if (location.equals(id("sdf_panel_blend"))) {
            builder.withColorTargetState(new ColorTargetState(new BlendFunction(
                    BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE)));
        }
        if ("STROKE_PATH".equals(variant)) {
            builder.withShaderDefine(variant).withBindGroupLayout(BindGroupLayout.builder().withSampler("Sampler0").build());
        } else if (variant != null) {
            builder.withShaderDefine(variant)
                    .withBindGroupLayout(BindGroupLayout.builder()
                            .withSampler("Sampler0").withSampler("Sampler1").build());
        }
        return builder.build();
    }
}
