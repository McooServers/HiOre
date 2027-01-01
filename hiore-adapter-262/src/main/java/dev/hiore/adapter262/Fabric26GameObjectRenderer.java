package dev.hiore.adapter262;

import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.components.scene.SceneItems;
import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Fabric26GameObjectRenderer implements IGameObjectRenderer {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");
    // Unsupported handles (e.g. showcase preview handles) are reported once per concrete type;
    // warning on every frame for every slot flooded the log and allocated strings on the render
    // thread (issue 13, page 7).
    private static final Set<Class<?>> WARNED_ITEMS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> WARNED_FLUIDS = ConcurrentHashMap.newKeySet();
    private static final Set<Class<?>> WARNED_ENTITIES = ConcurrentHashMap.newKeySet();
    private static final float UNIT_SCALE = 1f;
    private static final float GUI_ENTITY_SCALE = 30f;
    private static final float PI = (float) Math.PI;
    private static final float DEG_TO_RAD = (float) Math.PI / 180f;
    private static final AtomicBoolean MODEL_FAILURE_LOGGED = new AtomicBoolean();

    private final Rect2f fitRect = new Rect2f();
    private GuiGraphicsExtractor extractor;
    private IModelPreviewRenderer modelPreviewRenderer;
    private float partialTick;

    void setModelPreviewRenderer(IModelPreviewRenderer renderer) {
        this.modelPreviewRenderer = renderer;
    }

    private Rect2f mapFit(Rect2f rect) {
        // Picture-in-picture states ignore the GUI pose. Include scroll translations and fit once.
        var pose = extractor.pose();
        float gui = OreGuiScale.renderScale();
        return mapFit(rect, pose.m20() / gui, pose.m21() / gui, pose.m00() / gui, fitRect);
    }

    /**
     * Maps a HiOre-local rect into HiOre viewport space using the fit transform. Identity transform
     * returns the source rect untouched (so {@link #submitItem}, which relies on the pose, and the
     * no-fit path pay no allocation). Package-private for unit testing.
     */
    static Rect2f mapFit(Rect2f rect, float offsetX, float offsetY, float scale, Rect2f out) {
        if (scale == 1f && offsetX == 0f && offsetY == 0f) {
            return rect;
        }
        out.set(offsetX + rect.x() * scale, offsetY + rect.y() * scale,
                rect.width() * scale, rect.height() * scale);
        return out;
    }

    void bind(GuiGraphicsExtractor extractor, float partialTick) {
        this.extractor = extractor;
        this.partialTick = partialTick;
    }

    void unbind() {
        this.extractor = null;
        this.partialTick = 0f;
    }

    @Override
    public void submitItem(IItemHandle handle, Rect2f rect, float scale) {
        if (extractor == null || handle == null || rect.isEmpty()) {
            return;
        }
        if (!(handle instanceof Fabric26ItemHandle item)) {
            warnUnsupported(WARNED_ITEMS, handle, "item");
            return;
        }
        GuiGraphicsExtractor target = extractor;
        if (item.isEmpty()) {
            return;
        }
        drawItem(target.pose(), rect, scale, target, item.stack());
    }

    static void drawItem(Matrix3x2fStack pose, Rect2f rect, float scale,
                         GuiGraphicsExtractor target, ItemStack item) {
        pose.pushMatrix();
        try {
            pose.translate(rect.x(), rect.y());
            if (scale != UNIT_SCALE) {
                pose.scale(scale, scale);
            }
            target.item(item, 0, 0);
        } finally {
            pose.popMatrix();
        }
    }

    @Override
    public void submitFluid(IFluidHandle handle, Rect2f rect) {
        if (extractor == null || handle == null || rect.isEmpty()) {
            return;
        }
        if (!(handle instanceof Fabric26FluidHandle fluid)) {
            warnUnsupported(WARNED_FLUIDS, handle, "fluid");
            return;
        }
        TextureAtlasSprite sprite = fluid.sprite();
        if (sprite == null || !fluid.stillTexture().equals(sprite.contents().name())) {
            return;
        }
        extractor.blitSprite(RenderPipelines.GUI_TEXTURED, sprite,
                Math.round(rect.x()), Math.round(rect.y()),
                Math.round(rect.width()), Math.round(rect.height()), fluid.tint());
    }

    @Override
    public void submitEntity(IEntityHandle handle, Rect2f rect, float yaw, float pitch) {
        if (extractor == null || handle == null || rect.isEmpty()) {
            return;
        }
        if (!(handle instanceof Fabric26EntityHandle entityHandle)) {
            warnUnsupported(WARNED_ENTITIES, handle, "entity");
            return;
        }
        if (rect.width() < 1f || rect.height() < 1f) {
            return;
        }
        GuiGraphicsExtractor target = extractor;
        Entity entity = entityHandle.entity();
        if (entity == null || entity.isRemoved()) {
            return;
        }
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderer<? super Entity, ?> renderer = dispatcher.getRenderer(entity);
        EntityRenderState state = renderer.createRenderState(entity, 1f);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        state.scoreText = null;
        state.leashStates = null;
        state.passengerOffset = null;
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;

        if (state instanceof LivingEntityRenderState living) {
            float bodyRotation = 180f - yaw * 20f;
            living.bodyRot = bodyRotation;
            living.yRot = 0f;
            living.xRot = -pitch * 20f;
            float modelScale = living.scale > 0f ? living.scale : 1f;
            living.boundingBoxWidth /= modelScale;
            living.boundingBoxHeight /= modelScale;
            living.eyeHeight /= modelScale;
            living.scale = 1f;
        }

        Rect2f mapped = mapFit(rect);
        float oreScale = OreGuiScale.renderScale();
        int left = Math.round(mapped.x() * oreScale);
        int top = Math.round(mapped.y() * oreScale);
        int right = left + Math.round(mapped.width() * oreScale);
        int bottom = top + Math.round(mapped.height() * oreScale);
        float scale = entityScale(rect.width(), rect.height(), state.boundingBoxWidth, state.boundingBoxHeight);
        if (right <= left || bottom <= top) return;
        PipPlacement placement = PipPlacement.begin(target, mapped, oreScale);
        try {
            // Vanilla retains the quaternion and translation references until PIP preparation.
            var pose = placement.nextEntity();
            pose.origin.set(0f, state.boundingBoxHeight * 0.5f, 0f);
            pose.pitch.identity().rotateX(pitch * 20f * DEG_TO_RAD);
            pose.rotation.identity().rotateZ(PI).mul(pose.pitch);
            target.entity(state, scale * target.pose().m00(), pose.origin, pose.rotation, pose.pitch,
                    left, top, right, bottom);
        } finally {
            placement.end();
        }
    }

    static float entityScale(float width, float height, float bodyWidth, float bodyHeight) {
        float scale = GUI_ENTITY_SCALE;
        if (bodyWidth > 0f) {
            scale = Math.min(scale, width * 0.9f / bodyWidth);
        }
        if (bodyHeight > 0f) {
            scale = Math.min(scale, height * 0.9f / bodyHeight);
        }
        return scale;
    }

    @Override
    public void submitModel(IModelPreviewHandle handle, Rect2f rect, float yaw, float pitch,
                            float zoom, boolean orthographic) {
        if (modelPreviewRenderer == null || extractor == null || handle == null) {
            return;
        }
        if (rect.width() < 1f || rect.height() < 1f) {
            return;
        }
        Rect2f mapped = mapFit(rect);
        PipPlacement placement = PipPlacement.begin(extractor, mapped, OreGuiScale.renderScale());
        try {
            dispatch(modelPreviewRenderer, extractor, handle, mapped, yaw, pitch, zoom, orthographic,
                    partialTick);
        } finally {
            placement.end();
        }
    }

    static void dispatch(IModelPreviewRenderer renderer, GuiGraphicsExtractor extractor,
                         IModelPreviewHandle handle, Rect2f rect, float yaw, float pitch, float zoom,
                         boolean orthographic, float partialTick) {
        try {
            renderer.submit(handle, extractor, rect, yaw, pitch, zoom, orthographic, partialTick);
        } catch (Throwable throwable) {
            if (MODEL_FAILURE_LOGGED.compareAndSet(false, true)) {
                LOG.error("[hiore] model preview renderer failed", throwable);
            }
        }
    }

    private static void warnUnsupported(Set<Class<?>> warned, Object handle, String kind) {
        if (!SceneItems.isPlaceholder(handle) && warned.add(handle.getClass())) {
            LOG.warn("[hiore] unsupported {} handle: {}", kind, handle.getClass().getName());
        }
    }
}
