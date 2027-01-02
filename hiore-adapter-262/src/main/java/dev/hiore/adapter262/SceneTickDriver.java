package dev.hiore.adapter262;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.platform.ITimeSource;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.core.geom.SceneTransform;
import dev.hiore.components.LayerProgress;
import dev.hiore.components.ComponentTree;
import dev.hiore.components.OreWidget;
import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.theme.LayerTransition;
import dev.hiore.theme.OreTheme;

/**
 * Per-frame driver shared by {@link HiOreHost}: updates the scene before resolving this frame’s layout and
 * forwards the platform delta unchanged. {@link FitPolicy#NONE} keeps the original 1:1 centred
 * behaviour; {@link FitPolicy#CONTAIN} uniformly scales the base canvas to fit the viewport while
 * always laying the tree out at its logical size (never shrinking sceneWidth/sceneHeight, which
 * would collapse internal layout).
 */
final class SceneTickDriver {
    private final ITimeSource timeSource;
    private final LayoutSink layoutSink;
    private final UpdateSink updateSink;
    private final FitPolicy fitPolicy;
    private final float minFitScale;
    private final float maxFitScale;
    private final float fitMargin;
    private final Rect2f viewport = new Rect2f();
    final SceneProjection projection = new SceneProjection();
    final LayerProgress progress = new LayerProgress(true);
    private SceneTransform transform = SceneTransform.IDENTITY;
    private LayerTransition transition;
    private float opacity = 1;
    OreFonts.Family fontFamily;
    private float delta;
    private boolean inside;
    private Runnable leave;
    private Runnable exited;
    private float offsetX;
    private float offsetY;
    private float scale = 1f;

    SceneTickDriver(ITimeSource timeSource, LayoutSink layoutSink, UpdateSink updateSink) {
        this(timeSource, layoutSink, updateSink, FitPolicy.NONE, 0.25f, 1f, 8f);
    }

    SceneTickDriver(ITimeSource timeSource, LayoutSink layoutSink, UpdateSink updateSink,
                    FitPolicy fitPolicy, float minFitScale, float maxFitScale, float fitMargin) {
        if (timeSource == null || layoutSink == null || updateSink == null) {
            throw new NullPointerException("scene tick dependency");
        }
        this.timeSource = timeSource;
        this.layoutSink = layoutSink;
        this.updateSink = updateSink;
        this.fitPolicy = fitPolicy == null ? FitPolicy.NONE : fitPolicy;
        this.minFitScale = minFitScale;
        this.maxFitScale = maxFitScale;
        this.fitMargin = fitMargin;
    }

    static void sizeRoot(OreWidget root, int width, int height) {
        var style = root.style();
        if (style.width() == width && style.height() == height) return;
        style.width(width).height(height);
        root.markDirty();
    }

    void tick(float viewportWidth, float viewportHeight, float sceneWidth, float sceneHeight) {
        delta = timeSource.deltaSeconds();
        updateSink.update(delta);
        layout(viewportWidth, viewportHeight, sceneWidth, sceneHeight);
    }

    void layout(float viewportWidth, float viewportHeight, float sceneWidth, float sceneHeight) {
        if (fitPolicy == FitPolicy.CONTAIN) {
            scale = SceneProjection.fitScale(viewportWidth, viewportHeight, sceneWidth, sceneHeight,
                    fitMargin, minFitScale, maxFitScale);
            offsetX = (viewportWidth - sceneWidth * scale) * 0.5f;
            offsetY = (viewportHeight - sceneHeight * scale) * 0.5f;
            // Lay the tree out at its logical size; the fit transform is applied only at render time.
            viewport.set(0f, 0f, sceneWidth, sceneHeight);
        } else {
            scale = 1f;
            offsetX = (viewportWidth - sceneWidth) * 0.5f;
            offsetY = (viewportHeight - sceneHeight) * 0.5f;
            viewport.set(offsetX, offsetY, sceneWidth, sceneHeight);
        }
        layoutSink.layout(viewport);
    }

    void transform(SceneTransform value, OreTheme theme) {
        project(value, theme);
        transform = value;
    }

    void opacity(float value) { opacity = LayerProgress.unit(value); }
    void onLeave(Runnable callback) { leave = callback; }

    void cancelPointer(ComponentTree tree) {
        tree.cancelPointer();
        pointerInside(false);
    }

    private void pointerInside(boolean hit) {
        boolean left = inside && !hit;
        inside = hit;
        if (left && leave != null) leave.run();
    }

    void transition(LayerTransition style, OreTheme theme) {
        transition = style;
        progress.snap(style == null);
        visible(true, theme, null);
    }

    void visible(boolean show, OreTheme theme, Runnable completion) {
        exited = show ? null : completion;
        progress.target(show, transition, theme);
        refresh(theme, false);
    }

    void refresh(OreTheme theme, boolean advance) {
        if (advance) progress.advance(delta, transition, theme);
        project(transform, theme);
        if (progress.hidden() && exited != null) {
            Runnable completion = exited;
            exited = null;
            completion.run();
        }
    }

    private void project(SceneTransform value, OreTheme theme) {
        float p = progress.value();
        boolean animate = transition != null && !theme.reducedMotion();
        projection.set(viewport, theme.reducedMotion() ? SceneTransform.IDENTITY : value,
                animate ? transition.scale(p) : 1, animate ? transition.offset(theme, p) : 0);
    }

    private boolean fit() { return fitPolicy == FitPolicy.CONTAIN; }

    float screenX(float x, float y) {
        return (fit() ? offsetX : 0) + scale * projection.x(x + viewport.x(), y + viewport.y());
    }

    float screenY(float x, float y) {
        return (fit() ? offsetY : 0) + scale * projection.y(x + viewport.x(), y + viewport.y());
    }

    float sceneX(float x, float y) {
        return projection.inverseX(fit() ? (x - offsetX) / scale : x, fit() ? (y - offsetY) / scale : y) - viewport.x();
    }

    float sceneY(float x, float y) {
        return projection.inverseY(fit() ? (x - offsetX) / scale : x, fit() ? (y - offsetY) / scale : y) - viewport.y();
    }

    boolean dispatch(ComponentTree tree, IInputEvent event) {
        OreFonts.Family previous = OreFonts.pushScope(fontFamily);
        try {
            return input(tree, event);
        } finally {
            OreFonts.popScope(previous);
        }
    }

    private boolean input(ComponentTree tree, IInputEvent event) {
        if (event == null || progress.hidden()) return false;
        if (!progress.visible()) return true;
        switch (event.kind()) {
            case POINTER_DOWN, POINTER_MOVE, POINTER_UP, WHEEL -> {
                float x = sceneX(event.x(), event.y()), y = sceneY(event.x(), event.y());
                boolean hit = x >= 0 && y >= 0 && x < viewport.width() && y < viewport.height();
                pointerInside(hit);
                if (fit() || !projection.identity()) {
                    return tree.dispatch(new InputEvent(event.kind(), x + viewport.x(), y + viewport.y(),
                            event.code(), event.modifiers(), event.character()));
                }
            }
            default -> { }
        }
        return tree.dispatch(event);
    }

    void render(ComponentTree tree, IRenderContext ctx) {
        float alpha = progress.value() * opacity;
        if (alpha <= 0) return;
        OreFonts.Family previous = OreFonts.pushScope(fontFamily);
        try {
            renderGroup(tree, ctx, alpha);
        } finally {
            OreFonts.popScope(previous);
        }
    }

    private void renderGroup(ComponentTree tree, IRenderContext ctx, float alpha) {
        boolean layer = alpha < 1 || !projection.identity();
        if (fit()) ctx.pushTransform(offsetX, offsetY, scale);
        try {
            if (layer) ctx.pushSceneLayer(projection, alpha);
            try {
                tree.renderBackground(ctx);
                tree.renderForeground(ctx);
            } finally {
                if (layer) ctx.popLayer();
            }
        } finally {
            if (fit()) ctx.popTransform();
        }
    }

    Rect2f viewport() {
        return viewport;
    }

    float offsetX() {
        return offsetX;
    }

    float offsetY() {
        return offsetY;
    }

    float scale() {
        return scale;
    }

    FitTransform transform() {
        return new FitTransform(offsetX, offsetY, scale);
    }

    record FitTransform(float offsetX, float offsetY, float scale) {
    }

    @FunctionalInterface
    interface LayoutSink {
        void layout(Rect2f viewport);
    }

    @FunctionalInterface
    interface UpdateSink {
        void update(float deltaSeconds);
    }
}
