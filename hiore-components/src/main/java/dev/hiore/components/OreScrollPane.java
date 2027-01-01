package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.anim.ScrollPhysics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.core.geom.SceneProjection;
import dev.hiore.layout.LayoutEngine;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;

/**
 * Scroll container. Supports auto height/width content, draggable thumb, PageUp/PageDown and a
 * 600 ms idle fade-out for the AUTO policy (P26-7B).
 */
public final class OreScrollPane extends OreWidget {
    private static final float IDLE_SECONDS = Motion.SCROLLBAR_IDLE.millis() / 1000f;
    private static final float FADE_SECONDS = Motion.BASE.millis() / 1000f;
    private static final float SCROLLBAR_TRACK_W = SizeToken.SCROLLBAR_W.value();
    private static final float SCROLLBAR_MIN_THUMB = SizeToken.SCROLLBAR_MIN_THUMB.value();
    private static final float WHEEL_STEP = Space.XL.value() * Border.THICK.value();

    private final OreWidget content;
    private final ScrollBarPolicy policy;
    private final Rect2f thumb = new Rect2f();
    private final LayoutEngine contentEngine = new LayoutEngine();
    private final ScrollPhysics physics = new ScrollPhysics();
    private boolean contentEngineReady;
    private float lastMaxScroll;
    private float idle = IDLE_SECONDS + FADE_SECONDS;
    private boolean draggingThumb;
    private boolean focused;
    private float dragOffset;
    private boolean backgroundVisible = true;
    private boolean smoothCompositing;
    private final SceneProjection remainder = new SceneProjection();
    private final Rect2f sourceClip = new Rect2f();

    public OreScrollPane(ComponentContext context, OreWidget content, ScrollBarPolicy policy) {
        super(context);
        this.content = content;
        this.policy = policy;
        style().direction(LayoutStyle.Direction.COLUMN).height(SizeToken.SCROLL_HEIGHT.value());
        addChild(content);
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        if (!contentEngineReady) {
            contentEngine.setRoot(content.layoutNode());
            contentEngineReady = true;
        }
        float target;
        float explicit = content.style().height();
        if (!Float.isNaN(explicit)) {
            // Explicit content height still gets locked via minHeight so a flex parent cannot
            // shrink it (preserves fixed-height scroll content).
            target = explicit;
        } else {
            float width = bounds().width();
            if (!(width > 0f)) {
                width = style().width();
            }
            if (!(width > 0f)) {
                // Layout frame not computed yet (first pass). Measuring at a bogus width would
                // poison minHeight, so defer until the width is stable (P50).
                return;
            }
            float previousMin = content.style().minHeight();
            content.style().minHeight(0f); // measure natural height, ignoring any imposed minimum
            float natural;
            try {
                natural = contentEngine.measureHeight(width);
            } finally {
                content.style().minHeight(previousMin);
            }
            target = natural > 0f ? natural : previousMin;
        }
        if (target > 0f && content.style().minHeight() != target) {
            content.style().minHeight(target);
            markDirty();
        }
        float max = maxScroll();
        if (max <= 0f) {
            physics.stopAt(0f);
        } else if (physics.position() > max && max < lastMaxScroll) {
            physics.clampBounds(max);
        }
        lastMaxScroll = max;
        syncOffset();
    }

    @Override
    public boolean isFocused() {
        return focused;
    }

    @Override
    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    public OreWidget content() {
        return content;
    }

    public float scrollY() {
        return physics.position();
    }

    @Override
    public boolean isFocusable() {
        return true;
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        // The content spans the full width and would otherwise swallow clicks on the track, so a
        // press on the scrollbar column must resolve to the scroll pane itself for thumb dragging.
        if (scrollbarVisible() && contains(x, y)
                && x >= bounds().right() - SCROLLBAR_TRACK_W - Border.HAIRLINE.value()) {
            return this;
        }
        return super.hitTest(x, y);
    }

    public void scrollBy(float delta) {
        scrollTo(physics.position() + delta);
    }

    public void scrollTo(float targetY) {
        float max = maxScroll();
        float next = Math.max(0f, Math.min(max, targetY));
        boolean changed = next != physics.position() || physics.isActive(max);
        physics.stopAt(next);
        syncOffset();
        if (changed) {
            wake();
        }
    }

    @Override
    public boolean wheel(int delta) {
        if (delta == 0) {
            return false;
        }
        float max = maxScroll();
        if (max <= 0f) {
            return false;
        }
        float step = -delta * WHEEL_STEP;
        if (context.theme().reducedMotion()) {
            float before = physics.position();
            scrollTo(before + step);
            return physics.position() != before;
        }
        physics.impulse(step, max, overscrollLimit());
        wake();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int modifiers) {
        float page = Math.max(Border.HAIRLINE.value(), bounds().height());
        if (key == KeyCodes.PAGE_UP) {
            scrollBy(-page);
            return true;
        }
        if (key == KeyCodes.PAGE_DOWN) {
            scrollBy(page);
            return true;
        }
        return false;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!bounds().contains(x, y)) {
            return false;
        }
        updateThumb();
        if (thumb.contains(x, y)) {
            draggingThumb = true;
            dragOffset = y - thumb.y();
        } else if (scrollbarVisible() && x >= bounds().right() - SCROLLBAR_TRACK_W - Border.HAIRLINE.value()) {
            scrollThumbTo(y - thumb.height() * 0.5f);
            draggingThumb = true;
            dragOffset = thumb.height() * 0.5f;
        } else {
            return false;
        }
        wake();
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!draggingThumb) {
            return false;
        }
        scrollThumbTo(y - dragOffset);
        wake();
        return true;
    }

    @Override
    void cancelPress() {
        draggingThumb = false;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!draggingThumb) {
            return false;
        }
        draggingThumb = false;
        return true;
    }

    @Override
    public void update(float deltaSeconds) {
        float max = maxScroll();
        if (!draggingThumb) {
            if (max <= 0f || context.theme().reducedMotion()) {
                if (physics.isActive(max)) {
                    physics.stopAt(Math.max(0f, Math.min(max, physics.position())));
                }
            } else if (physics.isActive(max)) {
                physics.advance(deltaSeconds, max, overscrollLimit());
                wake();
            }
        }
        if (!draggingThumb && !physics.isActive(max)) {
            idle += deltaSeconds;
        }
        syncOffset();
        super.update(deltaSeconds);
    }

    public OreScrollPane setBackgroundVisible(boolean visible) {
        this.backgroundVisible = visible;
        return this;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (bounds().width() <= 0f || bounds().height() <= 0f) {
            return;
        }
        FormAppearance form = context.theme().formAppearance();
        if (backgroundVisible) {
            if (form == FormAppearance.ROUNDED) {
                fillForm(ctx, ColorRole.SURFACE_SUNKEN, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height(), Radius.LG);
            } else {
                fill(ctx, ColorRole.SURFACE_SUNKEN, bounds().x(), bounds().y(), bounds().width(), bounds().height());
                outline(ctx, ColorRole.BORDER_OUTER, bounds().x(), bounds().y(), bounds().width(), bounds().height(), Border.HAIRLINE.value());
            }
        }
        if (smoothCompositing && ctx.supportsLayerComposition()) {
            float pixel = ctx.pixelSize();
            float integral = Math.round(physics.position() / pixel) * pixel;
            if (integral == physics.position()) {
                drawContent(ctx, bounds(), integral, true, true);
            } else {
                remainder.set(0, 0, 0, integral - physics.position(), 1);
                float pad = Math.max(Border.HAIRLINE.value(), pixel);
                sourceClip.set(bounds().x(), bounds().y() - pad, bounds().width(), bounds().height() + pad * 2);
                // The destination clip is fixed. Only the source gets a guard band for linear sampling.
                ctx.pushClip(bounds());
                try {
                    ctx.pushLayer(remainder, 1f);
                } finally {
                    ctx.popClip();
                }
                try {
                    drawContent(ctx, sourceClip, integral, true, true);
                } finally {
                    ctx.popLayer();
                }
            }
        } else {
            drawContent(ctx, bounds(), physics.position(), true, false);
        }
        float alpha = scrollbarAlpha();
        if (alpha <= 0f) {
            return;
        }
        ctx.pushOpacity(alpha);
        try {
            float trackX = bounds().x() + bounds().width() - SCROLLBAR_TRACK_W - Border.HAIRLINE.value();
            ColorRole thumbRole = draggingThumb || focused ? ColorRole.SCROLL_THUMB_HOVER : ColorRole.SCROLL_THUMB;
            if (form == FormAppearance.ROUNDED) {
                float r = SCROLLBAR_TRACK_W * 0.5f;
                fillRounded(ctx, ColorRole.SCROLL_TRACK, trackX, bounds().y() + Border.HAIRLINE.value(),
                        SCROLLBAR_TRACK_W, bounds().height() - Border.THICK.value(), r);
                fillRounded(ctx, thumbRole, thumb.x(), thumb.y(), thumb.width(), thumb.height(),
                        Math.min(thumb.width(), thumb.height()) * 0.5f);
            } else {
                fill(ctx, ColorRole.SCROLL_TRACK, trackX, bounds().y() + Border.HAIRLINE.value(),
                        SCROLLBAR_TRACK_W, bounds().height() - Border.THICK.value());
                fill(ctx, thumbRole, thumb.x(), thumb.y(), thumb.width(), thumb.height());
            }
        } finally {
            ctx.popOpacity();
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (bounds().width() <= 0f || bounds().height() <= 0f) {
            return;
        }
        if (!smoothCompositing || !ctx.supportsLayerComposition()) {
            drawContent(ctx, bounds(), physics.position(), false, true);
        }
    }

    /** Optionally composite both content passes together, keeping the viewport and rail fixed. */
    public OreScrollPane setSmoothCompositing(boolean enabled) {
        smoothCompositing = enabled;
        syncOffset();
        return this;
    }

    private void syncOffset() {
        float y = physics.position();
        content.setInputOffsetY(y);
        updateThumb();
    }

    private void drawContent(IRenderContext ctx, Rect2f clip, float offset, boolean background, boolean foreground) {
        if (content.isQuarantined()) return;
        ctx.pushClip(clip);
        try {
            ctx.pushTransform(0f, -offset, 1f);
            try {
                if (background) content.renderBackground(ctx);
                if (foreground) content.renderForeground(ctx);
            } finally {
                ctx.popTransform();
            }
        } finally {
            ctx.popClip();
        }
    }

    private void wake() {
        idle = 0f;
    }

    private float scrollbarAlpha() {
        if (policy == ScrollBarPolicy.ALWAYS) {
            return Border.HAIRLINE.value();
        }
        if (policy == ScrollBarPolicy.HIDDEN || !scrollable()) {
            return 0f;
        }
        float remaining = IDLE_SECONDS + FADE_SECONDS - idle;
        return Math.max(0f, Math.min(Border.HAIRLINE.value(), remaining / FADE_SECONDS));
    }

    private boolean scrollbarVisible() {
        return policy != ScrollBarPolicy.HIDDEN && scrollable();
    }

    boolean scrollable() {
        return contentHeight() > bounds().height() + 0.5f;
    }

    private float maxScroll() {
        return Math.max(0f, contentHeight() - bounds().height());
    }

    private float overscrollLimit() {
        return ScrollPhysics.defaultOverscrollLimit(bounds().height());
    }

    private float contentHeight() {
        return Math.max(finite(content.bounds().height()), finite(content.style().height()));
    }

    private static float finite(float value) {
        return Float.isNaN(value) || value <= 0f ? 0f : value;
    }

    private void updateThumb() {
        float trackX = bounds().x() + bounds().width() - SCROLLBAR_TRACK_W - Border.HAIRLINE.value();
        float trackTop = bounds().y() + Border.HAIRLINE.value();
        float trackHeight = Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value());
        float contentHeight = contentHeight();
        float ratio = contentHeight <= bounds().height() ? Border.HAIRLINE.value() : bounds().height() / contentHeight;
        float baseThumbHeight = Math.max(SCROLLBAR_MIN_THUMB, trackHeight * ratio);
        float rawMax = Math.max(0f, contentHeight - bounds().height());
        float overscroll = physics.overscroll(rawMax);
        float thumbHeight;
        float thumbY;
        if (overscroll != 0f) {
            float limit = overscrollLimit();
            float stretch = Math.abs(overscroll);
            thumbHeight = Math.max(Math.min(baseThumbHeight, SCROLLBAR_MIN_THUMB * 0.5f),
                    baseThumbHeight / (1f + stretch / Math.max(1f, limit * 0.75f)));
            thumbY = overscroll < 0f ? trackTop : trackTop + trackHeight - thumbHeight;
        } else {
            thumbHeight = baseThumbHeight;
            float maxScroll = Math.max(Border.HAIRLINE.value(), rawMax);
            float clamped = Math.max(0f, Math.min(rawMax, physics.position()));
            thumbY = trackTop + (trackHeight - thumbHeight) * (clamped / maxScroll);
        }
        thumb.set(trackX, thumbY, SCROLLBAR_TRACK_W, thumbHeight);
    }

    private void scrollThumbTo(float thumbTop) {
        updateThumb();
        float trackTop = bounds().y() + Border.HAIRLINE.value();
        float trackHeight = Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value());
        float contentHeight = contentHeight();
        float maxScroll = Math.max(Border.HAIRLINE.value(), contentHeight - bounds().height());
        float travel = Math.max(Border.HAIRLINE.value(), trackHeight - thumb.height());
        float ratio = Math.max(0f, Math.min(Border.HAIRLINE.value(), (thumbTop - trackTop) / travel));
        physics.stopAt(ratio * maxScroll);
        syncOffset();
    }
}