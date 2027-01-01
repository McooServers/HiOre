package dev.hiore.components;

import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IModelPreviewHandle;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Motion;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Generic 3D model preview. The widget owns interaction, layout, the sunken well and the PIP submit
 * point; the actual model rendering is delegated to the platform through
 * {@link IGameObjectRenderer#submitModel}. It never parses a model format or holds native model
 * types, so a mod adapter can plug in any model source.
 */
public final class OreModelPreview extends OreWidget {
    public static final WidgetKey<OreModelPreview> KEY = WidgetKey.of("model_preview");

    private static final float DAMPING = 0.15f;
    private static final float DRAG_SENSITIVITY = 0.5f;
    private static final float PITCH_LIMIT = 89f;
    private static final float ZOOM_MIN = 0.5f;
    private static final float ZOOM_MAX = 2f;
    private static final float ZOOM_STEP = 0.1f;
    private static final float DEFAULT_PITCH = 15f;
    private static final float ORBIT_PITCH = 25f;
    private static final float BORDER = Border.HAIRLINE.value();
    private static final float FULL_TURN = 360f;
    private static final float HALF = 0.5f;

    private final Rect2f modelRect = new Rect2f();
    private final Rect2f textClip = new Rect2f();
    private final float orbitSeconds;

    private IModelPreviewHandle model;
    private ModelPreviewMode mode = ModelPreviewMode.FREE_ORBIT;
    private IText placeholder;
    private float yaw;
    private float pitch = DEFAULT_PITCH;
    private float targetYaw;
    private float targetPitch = DEFAULT_PITCH;
    private float zoom = 1f;
    private boolean orthographic;
    private boolean chromeVisible = true;
    private boolean dragging;
    private boolean ready;
    private float lastX;
    private float lastY;

    public OreModelPreview(ComponentContext context) {
        super(context);
        style().width(SizeToken.MODEL_PREVIEW.value()).height(SizeToken.MODEL_PREVIEW.value());
        this.orbitSeconds = Motion.MODEL_ORBIT_PERIOD.millis() / 1000f;
    }

    public IModelPreviewHandle model() {
        return model;
    }

    public void setModel(IModelPreviewHandle handle) {
        this.model = handle;
        this.ready = handle != null && isReady(handle);
    }

    public void clearModel() {
        this.model = null;
        this.ready = false;
        this.dragging = false;
    }

    public ModelPreviewMode mode() {
        return mode;
    }

    public void setMode(ModelPreviewMode next) {
        if (next == null) {
            throw new NullPointerException("mode");
        }
        if (mode == next) {
            return;
        }
        mode = next;
        dragging = false;
        if (next == ModelPreviewMode.AUTO_ORBIT) {
            pitch = ORBIT_PITCH;
            targetPitch = ORBIT_PITCH;
            targetYaw = yaw;
        } else {
            targetYaw = yaw;
            targetPitch = pitch;
        }
    }

    public void setView(float yaw, float pitch) {
        this.yaw = yaw;
        this.targetYaw = yaw;
        this.pitch = clampPitch(pitch);
        this.targetPitch = this.pitch;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public void setZoom(float zoom) {
        this.zoom = clampZoom(zoom);
    }

    public float zoom() {
        return zoom;
    }

    public void setOrthographic(boolean orthographic) {
        this.orthographic = orthographic;
    }

    public boolean isOrthographic() {
        return orthographic;
    }

    public void setAutoRotate(boolean auto) {
        if (auto) {
            setMode(ModelPreviewMode.AUTO_ORBIT);
        } else if (mode == ModelPreviewMode.AUTO_ORBIT) {
            setMode(ModelPreviewMode.FIXED);
        }
    }

    public boolean isAutoRotate() {
        return mode == ModelPreviewMode.AUTO_ORBIT;
    }

    public void setInteractive(boolean interactive) {
        if (interactive) {
            setMode(ModelPreviewMode.FREE_ORBIT);
        } else if (mode == ModelPreviewMode.FREE_ORBIT) {
            setMode(ModelPreviewMode.FIXED);
        }
    }

    public boolean isInteractive() {
        return mode == ModelPreviewMode.FREE_ORBIT;
    }

    public void setPlaceholderText(IText placeholder) {
        this.placeholder = placeholder;
    }

    /**
     * {@code true} draws the WELL/border chrome used by {@link OreEntityPreview}; {@code false}
     * hides background and border and submits only the model into the full bounds.
     */
    public void setChromeVisible(boolean visible) {
        this.chromeVisible = visible;
    }

    public boolean isChromeVisible() {
        return chromeVisible;
    }

    public boolean isReady() {
        return ready;
    }

    public boolean isDragging() {
        return dragging;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (mode != ModelPreviewMode.FREE_ORBIT || !contains(x, y)) {
            return false;
        }
        dragging = true;
        lastX = x;
        lastY = y;
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!dragging || mode != ModelPreviewMode.FREE_ORBIT) {
            return false;
        }
        targetYaw += (x - lastX) * DRAG_SENSITIVITY;
        targetPitch = clampPitch(targetPitch - (y - lastY) * DRAG_SENSITIVITY);
        lastX = x;
        lastY = y;
        return true;
    }

    @Override
    void cancelPress() {
        dragging = false;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        return true;
    }

    @Override
    public boolean wheel(int delta) {
        if (mode != ModelPreviewMode.FREE_ORBIT) {
            return false;
        }
        setZoom(zoom + delta * ZOOM_STEP);
        return true;
    }

    @Override
    public void update(float deltaSeconds) {
        if (model != null) {
            ready = isReady(model);
        }
        switch (mode) {
            case FREE_ORBIT -> {
                float factor = dampingFactor(deltaSeconds);
                yaw += (targetYaw - yaw) * factor;
                pitch += (targetPitch - pitch) * factor;
            }
            case AUTO_ORBIT -> {
                if (orbitSeconds > 0f) {
                    yaw = wrapYaw(yaw + FULL_TURN * deltaSeconds / orbitSeconds);
                }
            }
            case FIXED -> {
            }
        }
        super.update(deltaSeconds);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        if (chromeVisible) {
            fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
            fill(ctx, ColorRole.WELL_SHADOW, x, y, w, Border.THICK.value());
            fill(ctx, ColorRole.WELL_RIM, x, y + h - BORDER, w, BORDER);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
        }

        IGameObjectRenderer renderer = context.gameObjectRenderer();
        if (renderer != null && model != null && ready) {
            if (chromeVisible) {
                modelRect.set(x + BORDER, y + BORDER, w - BORDER * Border.THICK.value(),
                        h - BORDER * Border.THICK.value());
            } else {
                modelRect.set(x, y, w, h);
            }
            try {
                renderer.submitModel(model, modelRect, yaw, pitch, zoom, orthographic);
                return;
            } catch (Throwable ignored) {
                // Platform failures stay local to this widget: the well is already drawn and the
                // placeholder below is the visible fallback. Rendering must not mutate state or
                // interrupt the rest of the frame.
            }
        }
        if (chromeVisible) {
            drawPlaceholder(ctx);
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (placeholder != null && (model == null || !ready)) {
            float pad = Space.XS.value();
            textClip.set(bounds().x() + pad, bounds().y(), bounds().width() - pad * Border.THICK.value(),
                    bounds().height());
            float textY = bounds().bottom() - TypeRole.CAPTION.lineHeight() - Space.XXS.value();
            textClipped(ctx, placeholder, bounds().x() + pad, textY,
                    TypeRole.CAPTION, ColorRole.TEXT_MUTED, textClip);
        }
    }

    private void drawPlaceholder(IRenderContext ctx) {
        float arm = Space.SM.value();
        float centerX = Math.round(bounds().x() + bounds().width() * HALF);
        float centerY = Math.round(bounds().y() + bounds().height() * HALF);
        fill(ctx, ColorRole.WELL_RIM, centerX - arm, centerY, arm * Border.THICK.value(), BORDER);
        fill(ctx, ColorRole.WELL_RIM, centerX, centerY - arm, BORDER, arm * Border.THICK.value());
    }

    private static boolean isReady(IModelPreviewHandle handle) {
        try {
            return handle.isReady();
        } catch (Throwable throwable) {
            return false;
        }
    }

    private static float dampingFactor(float deltaSeconds) {
        double factor = 1d - Math.pow(1d - DAMPING, deltaSeconds * 60d);
        return (float) Math.max(0d, Math.min(1d, factor));
    }

    private static float clampPitch(float value) {
        return Math.max(-PITCH_LIMIT, Math.min(PITCH_LIMIT, value));
    }

    private static float clampZoom(float value) {
        return Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, value));
    }

    private static float wrapYaw(float value) {
        float wrapped = value % FULL_TURN;
        return wrapped < 0f ? wrapped + FULL_TURN : wrapped;
    }
}