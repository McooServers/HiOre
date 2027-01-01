package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Easing;
import dev.hiore.core.anim.Easings;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.theme.LayerTransition;
import dev.hiore.theme.Motion;
import dev.hiore.theme.PageTransition;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;

import java.util.Objects;

/**
 * Two adjoining projected faces. Only the destination is attached. The previous page is a
 * frozen render source, released on completion. Keep navigation controls outside the turn.
 */
public final class OrePageTurn extends OreWidget {
    public enum Direction { FORWARD, BACKWARD }

    public enum ViewportMode { COMPONENT, WINDOW }

    private static final Rect2f WINDOW = new Rect2f(0, 0, 1, 1);
    private ViewportMode viewportMode = ViewportMode.COMPONENT;
    private Easing easing = Easings.SMOOTH_STEP;
    private float visual;
    private final SceneProjection first = new SceneProjection();
    private final SceneProjection second = new SceneProjection();
    private final LayerProgress timeline = new LayerProgress(true);
    private final PageTransition transition;
    private final LayerTransition timing;
    private OreWidget current;
    // Only current is attached. A third request lets the two visible faces finish first.
    private OreWidget outgoing;
    private OreWidget incoming;
    private OreWidget previous;
    private int requestedSign;
    private int sign;

    public OrePageTurn(ComponentContext context) {
        this(context, PageTransition.DEFAULT);
    }

    public OrePageTurn(ComponentContext context, PageTransition transition) {
        super(context);
        this.transition = Objects.requireNonNull(transition);
        timing = new LayerTransition(transition.duration(), Motion.INSTANT, 1f, Space.NONE);
        style().width(SizeToken.TABVIEW_DEFAULT_WIDTH.value()).height(SizeToken.TOAST_WIDTH.value());
    }

    public OreWidget current() { return current; }
    public boolean turning() { return outgoing != null; }

    /** WINDOW moves the whole fitted page through the physical output, independent of its bounds. */
    public OrePageTurn setViewportMode(ViewportMode mode) {
        viewportMode = Objects.requireNonNull(mode);
        project();
        return this;
    }

    /** One sample drives both faces. The default is smoothstep. */
    public OrePageTurn setEasing(Easing curve) {
        easing = Objects.requireNonNull(curve);
        sample();
        return this;
    }

    /** Visual progress toward the latest request. A waiting destination is still off screen. */
    public float progress() {
        if (!turning()) return 1f;
        if (current != incoming) return 0f;
        return timeline.visible() ? visual : 1f - visual;
    }

    public OrePageTurn show(OreWidget page, Direction direction) {
        Objects.requireNonNull(page);
        Objects.requireNonNull(direction);
        if (page == current) return this;
        return request(page, direction == Direction.FORWARD ? 1 : -1);
    }

    /** Return to the last requested page, including cancellation of a waiting turn. */
    public boolean reverse() {
        if (previous == null) return false;
        request(previous, -requestedSign);
        return true;
    }

    private OrePageTurn request(OreWidget page, int direction) {
        if (page.parent() != null || page.context != context) {
            throw new IllegalArgumentException("Page must be detached and use this context");
        }
        for (OreWidget parent = this; parent != null; parent = parent.parent()) {
            if (parent == page) throw new IllegalArgumentException("Page cycle");
        }
        previous = current;
        requestedSign = direction;
        if (current != null) {
            removeChild(current);
            current.setOverlayManager(null);
        }
        current = page;
        addChild(page);
        if (overlayManager() != null) overlayManager().pageChanged();

        if (previous == null || bounds().isEmpty() || instant()) {
            finish();
        } else if (!turning()) {
            start(previous);
        } else if (page == outgoing) {
            timeline.target(!timeline.visible(), timing, context.theme());
            outgoing = incoming;
            incoming = page;
            if (complete()) finish();
        } else if (page != incoming && (incoming.bounds().isEmpty() || timeline.fraction() == 0f)) {
            // Several clicks before the first layout must never turn a blank intermediate page.
            start(outgoing);
        }
        return this;
    }

    private boolean instant() {
        return context.theme().reducedMotion() || context.theme().motion(transition.duration()) <= 0;
    }

    private void start(OreWidget from) {
        outgoing = from;
        incoming = current;
        sign = requestedSign;
        timeline.snap(false);
        timeline.target(true, timing, context.theme());
        visual = 0f;
        project();
    }

    private void finish() {
        outgoing = incoming = previous = null;
    }

    private boolean complete() {
        return timeline.fraction() == (timeline.visible() ? 1f : 0f);
    }

    @Override
    public void update(float dt) {
        if (turning()) advance(dt);
        super.update(dt);
    }

    private void advance(float dt) {
        if (instant()) {
            finish();
            return;
        }
        float remaining = timeline.visible() ? 1f - timeline.fraction() : timeline.fraction();
        timeline.advance(dt, timing, context.theme());
        if (complete() && incoming != current) {
            float rest = dt - remaining * context.theme().motion(transition.duration()) / 1000f;
            start(incoming);
            timeline.advance(rest, timing, context.theme());
        }
        if (complete()) finish();
        else sample();
    }

    private void sample() {
        if (!turning()) return;
        float time = timeline.fraction();
        float value = time == 0 || time == 1 ? time : easing.apply(time);
        visual = Float.isFinite(value) ? LayerProgress.unit(value) : time;
        project();
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        project();
    }

    private void project() {
        if (!turning()) return;
        boolean axisX = transition.axis() == PageTransition.Axis.X;
        Rect2f box = viewportMode == ViewportMode.WINDOW ? WINDOW : bounds();
        float edge = sign * (axisX ? box.height() : box.width()) * (0.5f - visual);
        first.setPageTurn(box, axisX, edge, sign, visual, transition.degrees(), transition.perspective());
        second.setPageTurn(box, axisX, edge, -sign, 1f - visual, transition.degrees(), transition.perspective());
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        if (turning()) return contains(x, y) ? this : null;
        return super.hitTest(x, y);
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (!turning() || !ctx.supportsLayerComposition()) {
            super.renderBackground(ctx);
            return;
        }
        boolean clip = viewportMode == ViewportMode.COMPONENT;
        if (clip) ctx.pushClip(bounds());
        try {
            if (visual < 1f) face(ctx, timeline.visible() ? outgoing : incoming, first);
            if (visual > 0f) face(ctx, timeline.visible() ? incoming : outgoing, second);
        } finally {
            if (clip) ctx.popClip();
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (!turning() || !ctx.supportsLayerComposition()) super.renderForeground(ctx);
    }

    private void face(IRenderContext ctx, OreWidget page, SceneProjection transform) {
        if (page.isQuarantined()) return;
        boolean window = viewportMode == ViewportMode.WINDOW;
        if (window) ctx.pushWindowPage(transform);
        else ctx.pushLayer(transform, 1f);
        try {
            page.renderBackground(ctx);
            page.renderForeground(ctx);
        } catch (Throwable failure) {
            page.quarantine("pageRender", failure);
        } finally {
            if (window) ctx.popWindowPage();
            else ctx.popLayer();
        }
    }
}
