package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.Easings;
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

    private final SceneProjection first = new SceneProjection();
    private final SceneProjection second = new SceneProjection();
    private final LayerProgress timeline = new LayerProgress(true);
    private final PageTransition transition;
    private final LayerTransition timing;
    private OreWidget current;
    private OreWidget outgoing;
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

    /** Progress toward the current destination. Reversing swaps the two faces in place. */
    public float progress() {
        if (!turning()) return 1f;
        float p = Easings.SMOOTH_STEP.apply(timeline.fraction());
        return timeline.visible() ? p : 1f - p;
    }

    public OrePageTurn show(OreWidget page, Direction direction) {
        Objects.requireNonNull(page);
        Objects.requireNonNull(direction);
        if (page == current) return this;
        if (page == outgoing) {
            reverse();
            return this;
        }
        if (page.parent() != null || page.context != context) {
            throw new IllegalArgumentException("Page must be detached and use this context");
        }
        for (OreWidget parent = this; parent != null; parent = parent.parent()) {
            if (parent == page) throw new IllegalArgumentException("Page cycle");
        }
        sign = direction == Direction.FORWARD ? 1 : -1;
        timeline.snap(current == null || bounds().isEmpty());
        timeline.target(true, timing, context.theme());
        attach(page);
        project();
        return this;
    }

    public boolean reverse() {
        if (outgoing == null) return false;
        timeline.target(!timeline.visible(), timing, context.theme());
        attach(outgoing);
        project();
        return true;
    }

    private void attach(OreWidget page) {
        if (current != null) {
            removeChild(current);
            current.setOverlayManager(null);
        }
        outgoing = current;
        current = page;
        addChild(page);
        if (overlayManager() != null) overlayManager().pageChanged();
    }

    @Override
    public void update(float dt) {
        if (turning()) {
            timeline.advance(dt, timing, context.theme());
            project();
        }
        super.update(dt);
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        project();
    }

    private void project() {
        if (!turning()) return;
        if (timeline.fraction() == (timeline.visible() ? 1f : 0f)) {
            outgoing = null;
            return;
        }
        boolean axisX = transition.axis() == PageTransition.Axis.X;
        float p = Easings.SMOOTH_STEP.apply(timeline.fraction());
        float edge = sign * (axisX ? bounds().height() : bounds().width()) * (0.5f - p);
        first.setPageTurn(bounds(), axisX, edge, sign, p, transition.degrees(), transition.perspective());
        second.setPageTurn(bounds(), axisX, edge, -sign, 1f - p, transition.degrees(), transition.perspective());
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
        ctx.pushClip(bounds());
        try {
            if (timeline.fraction() < 1f) face(ctx, timeline.visible() ? outgoing : current, first);
            if (timeline.fraction() > 0f) face(ctx, timeline.visible() ? current : outgoing, second);
        } finally {
            ctx.popClip();
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (!turning() || !ctx.supportsLayerComposition()) super.renderForeground(ctx);
    }

    private static void face(IRenderContext ctx, OreWidget page, SceneProjection transform) {
        if (page.isQuarantined()) return;
        ctx.pushLayer(transform, 1f);
        try {
            page.renderBackground(ctx);
            page.renderForeground(ctx);
        } catch (Throwable failure) {
            page.quarantine("pageRender", failure);
        } finally {
            ctx.popLayer();
        }
    }
}
