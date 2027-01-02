package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.components.render.CustomRenderContext;
import dev.hiore.components.render.OreCustomRender;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutNode;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TextEffects;
import dev.hiore.theme.TextPaint;
import dev.hiore.theme.TypeRole;
import dev.hiore.theme.StrokeStyle;

import java.util.ArrayList;
import java.util.List;

public abstract class OreWidget {
    protected final ComponentContext context;
    private final LayoutNode layout = new LayoutNode();
    private final Rect2f bounds = new Rect2f();
    private final Rect2f scratch = new Rect2f();
    private final List<OreWidget> children = new ArrayList<>();
    private OreWidget parent;
    private OverlayManager overlayManager;
    private WidgetFailure failure;
    private RenderView customView;
    private float inputOffsetY;

    protected OreWidget(ComponentContext context) {
        this.context = context;
    }

    public LayoutNode layoutNode() {
        return layout;
    }

    public LayoutStyle style() {
        return layout.style();
    }

    public Rect2f bounds() {
        return bounds;
    }

    /**
     * Vertical offset that maps this widget's parent input space into its local space. Scroll
     * containers set it on their content so hit-testing and pointer events follow the same
     * translation the renderer applies (P46). Non-scrolling widgets keep the default 0.
     */
    float inputOffsetY() {
        return inputOffsetY;
    }

    void setInputOffsetY(float offsetY) {
        this.inputOffsetY = offsetY;
    }

    public List<OreWidget> children() {
        return children;
    }

    public OreWidget parent() {
        return parent;
    }

    public boolean isQuarantined() {
        return failure != null;
    }

    public WidgetFailure failure() {
        return failure;
    }

    void quarantine(String phase, Throwable cause) {
        if (failure == null) {
            failure = new WidgetFailure(this, phase, cause);
        }
    }

    public OreWidget addChild(OreWidget child) {
        return child.parent == this ? this : insertBefore(child, null);
    }

    /** Insert or move an existing child. A null anchor means the end of the list. */
    OreWidget insertBefore(OreWidget child, OreWidget anchor) {
        if (anchor != null && anchor.parent != this) {
            throw new IllegalArgumentException("anchor must be a direct child");
        }
        long stamp = layout.structureStamp();
        layout.insertBefore(child.layout, anchor == null ? null : anchor.layout);
        if (stamp == layout.structureStamp()) {
            return this;
        }
        if (child.parent != null) {
            child.parent.children.remove(child);
        }
        child.parent = this;
        int index = anchor == null ? children.size() : children.indexOf(anchor);
        children.add(index, child);
        if (child.overlayManager != overlayManager) {
            child.setOverlayManager(overlayManager);
        }
        return this;
    }

    public boolean removeChild(OreWidget child) {
        if (child.parent != this) {
            return false;
        }
        children.remove(child);
        child.parent = null;
        layout.removeChild(child.layout);
        return true;
    }

    public void syncFrames() {
        if (isQuarantined()) {
            return;
        }
        bounds.set(layout.frame());
        for (int i = 0; i < children.size(); i++) {
            OreWidget child = children.get(i);
            if (child.isQuarantined()) {
                continue;
            }
            try {
                child.syncFrames();
            } catch (Throwable throwable) {
                child.quarantine("layout", throwable);
            }
        }
    }

    public void update(float deltaSeconds) {
        if (isQuarantined()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            OreWidget child = children.get(i);
            if (child.isQuarantined()) {
                continue;
            }
            try {
                child.update(deltaSeconds);
            } catch (Throwable throwable) {
                child.quarantine("update", throwable);
            }
        }
    }

    public void renderBackground(IRenderContext ctx) {
        if (isQuarantined()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            OreWidget child = children.get(i);
            if (child.isQuarantined()) {
                continue;
            }
            try {
                child.renderBackground(ctx);
            } catch (Throwable throwable) {
                child.quarantine("renderBackground", throwable);
            }
        }
    }

    public void renderForeground(IRenderContext ctx) {
        if (isQuarantined()) {
            return;
        }
        for (int i = 0; i < children.size(); i++) {
            OreWidget child = children.get(i);
            if (child.isQuarantined()) {
                continue;
            }
            try {
                child.renderForeground(ctx);
            } catch (Throwable throwable) {
                child.quarantine("renderForeground", throwable);
            }
        }
    }

    public OreWidget hitTest(float x, float y) {
        if (isQuarantined()) {
            return null;
        }
        for (int i = children.size() - 1; i >= 0; i--) {
            OreWidget child = children.get(i);
            if (child.isQuarantined()) {
                continue;
            }
            try {
                // Descend into the child's local space so a scrolled content subtree is probed with
                // the same translation the renderer used (P46).
                float childY = y + child.inputOffsetY();
                if (child.contains(x, childY)) {
                    OreWidget hit = child.hitTest(x, childY);
                    if (hit != null) {
                        return hit;
                    }
                }
            } catch (Throwable throwable) {
                child.quarantine("hitTest", throwable);
            }
        }
        return contains(x, y) ? this : null;
    }

    public boolean contains(float x, float y) {
        if (isQuarantined()) {
            return false;
        }
        try {
            return !bounds.isEmpty() && x >= bounds.x() && x < bounds.right()
                    && y >= bounds.y() && y < bounds.bottom();
        } catch (Throwable throwable) {
            quarantine("contains", throwable);
            return false;
        }
    }

    public boolean isFocusable() {
        return false;
    }

    public boolean isFocused() {
        return false;
    }

    public void setFocused(boolean focused) {
    }

    public void setHovered(boolean hovered) {
    }

    /** End a captured gesture without firing the release action or changing keyboard focus. */
    void cancelPress() {
    }

    public boolean pointerDown(float x, float y) {
        return false;
    }

    public boolean pointerMove(float x, float y) {
        return false;
    }

    public boolean pointerUp(float x, float y) {
        return false;
    }

    /**
     * Called by {@link OverlayManager} when a pointer-down lands outside this overlay. Popups use it
     * to dismiss on a blank click without a full-screen transparent container (P7-4).
     */
    boolean pointerDownOutside(float x, float y) {
        return false;
    }

    public boolean keyPressed(int key, int modifiers) {
        return false;
    }

    public boolean charTyped(int codepoint) {
        return false;
    }

    public boolean wheel(int delta) {
        return false;
    }

    public void markDirty() {
        layout.markDirty();
    }

    public void setOverlayManager(OverlayManager overlayManager) {
        this.overlayManager = overlayManager;
        for (OreWidget child : children) {
            child.setOverlayManager(overlayManager);
        }
    }

    public OverlayManager overlayManager() {
        return overlayManager;
    }

    protected int color(ColorRole role) {
        return context.theme().color(role);
    }

    protected void fill(IRenderContext ctx, ColorRole role, float x, float y, float width, float height) {
        if (width <= 0f || height <= 0f) {
            return;
        }
        scratch.set(x, y, width, height);
        ctx.submitPixelRect(scratch, color(role));
    }

    protected final void fillForm(IRenderContext ctx, ColorRole role, float x, float y,
                                  float width, float height, Radius radius) {
        float r = resolvedRadius(radius, width, height);
        if (r >= Radius.SM.value()) {
            fillRounded(ctx, role, x, y, width, height, r);
        } else {
            fill(ctx, role, x, y, width, height);
        }
    }

    protected final float resolvedRadius(Radius radius, float width, float height) {
        return Math.max(0f, Math.min(context.theme().radius(radius), Math.min(width, height) * 0.5f));
    }

    protected final boolean panelPart(IRenderContext ctx, PanelStyle style, float x, float y, float w, float h) {
        if (style == null) return false;
        panel(ctx, scratch.set(x, y, w, h), style, MaterialKey.NONE);
        return true;
    }

    protected final void weightedPanel(IRenderContext ctx, PanelStyle style, float weight,
                                       float x, float y, float w, float h) {
        if (weight <= 0f || style == null) return;
        ctx.pushOpacity(weight);
        try {
            panelPart(ctx, style, x, y, w, h);
        } finally {
            ctx.popOpacity();
        }
    }

    protected final void panel(IRenderContext ctx, Rect2f rect, PanelStyle style, MaterialKey fallback) {
        if (rect.isEmpty()) return;
        Radius radius = style.radius();
        if (radius == null) {
            radius = context.theme().formAppearance() == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE;
        }
        ctx.submitPanel(rect, resolvedRadius(radius, rect.width(), rect.height()),
                style.background() == null ? fallback : style.background(), style.border(), style.shadow());
    }

    protected void fillRounded(IRenderContext ctx, ColorRole role, float x, float y,
                               float width, float height, float radius) {
        if (width <= 0f || height <= 0f) {
            return;
        }
        scratch.set(x, y, width, height);
        ctx.submitSdfRect(scratch, color(role), radius, 0f);
    }

    protected void outline(IRenderContext ctx, ColorRole role, float x, float y,
                           float width, float height, float thickness) {
        if (thickness <= 0f || width <= 0f || height <= 0f) return;
        float inset = thickness + thickness;
        if (inset >= Math.min(width, height)) {
            fill(ctx, role, x, y, width, height);
            return;
        }
        fill(ctx, role, x, y, width, thickness);
        fill(ctx, role, x, y + height - thickness, width, thickness);
        fill(ctx, role, x, y + thickness, thickness, height - inset);
        fill(ctx, role, x + width - thickness, y + thickness, thickness, height - inset);
    }

    protected void icon(IRenderContext ctx, IconKey key, float x, float y, int size, ColorRole role) {
        if (key == null || size <= 0) {
            return;
        }
        SvgDocument svg = IconRegistry.getSvg(key);
        if (svg != null) {
            scratch.set(x, y, size, size);
            ctx.submitSvg(svg, scratch, color(role));
            return;
        }
        IconSpec spec = IconRegistry.require(key);
        int argb = color(role);
        if (size < spec.grid()) {
            drawIconDownsampled(ctx, spec, x, y, size, argb);
        } else {
            drawIconScaled(ctx, spec, x, y, size, argb);
        }
    }

    /**
     * Integer-multiple upscale: one rect per horizontal run, so 8/16/32 grids scale without
     * non-integer cell widths (P28).
     */
    private void drawIconScaled(IRenderContext ctx, IconSpec spec, float x, float y, int size,
                                int argb) {
        int grid = spec.grid();
        int cell = size / grid;
        float iconSize = (float) cell * grid;
        float originX = Math.round(x + (size - iconSize) * 0.5f);
        float originY = Math.round(y + (size - iconSize) * 0.5f);
        for (int row = 0; row < grid; row++) {
            int bits = spec.row(row);
            if (bits == 0) {
                continue;
            }
            int col = 0;
            while (col < grid) {
                if (((bits >> (grid - 1 - col)) & 1) == 0) {
                    col++;
                    continue;
                }
                int start = col;
                while (col < grid && ((bits >> (grid - 1 - col)) & 1) == 1) {
                    col++;
                }
                scratch.set(originX + start * cell, originY + row * cell,
                        (col - start) * cell, cell);
                ctx.submitPixelRect(scratch, argb);
            }
        }
    }

    /**
     * Nearest-neighbour downsample for display sizes smaller than the grid (P28).
     */
    private void drawIconDownsampled(IRenderContext ctx, IconSpec spec, float x, float y,
                                     int size, int argb) {
        int grid = spec.grid();
        float originX = Math.round(x);
        float originY = Math.round(y);
        for (int py = 0; py < size; py++) {
            int sourceRow = py * grid / size;
            int bits = spec.row(sourceRow);
            for (int px = 0; px < size; px++) {
                int sourceCol = px * grid / size;
                if (((bits >> (grid - 1 - sourceCol)) & 1) != 0) {
                    scratch.set(originX + px, originY + py, 1f, 1f);
                    ctx.submitPixelRect(scratch, argb);
                }
            }
        }
    }

    protected void text(IRenderContext ctx, IText text, float x, float y, TypeRole role, ColorRole color) {
        ctx.submitText(text, x, y, role, color);
    }

    protected void textClipped(IRenderContext ctx, IText text, float x, float y, TypeRole role,
                               ColorRole color, Rect2f clip) {
        ctx.submitTextClipped(text, x, y, role, color, clip);
    }

    /**
     * Returns the renderer y (line top) that places the measured ink box at the vertical center
     * of {@code [top, top + height]}.
     */
    protected float textCenterY(float top, float height, TextMetrics metrics) {
        int inkHeight = metrics.inkHeight();
        if (inkHeight <= 0) {
            return Math.round(top + (height - metrics.glyphHeight()) * 0.5f);
        }
        float inkTop = top + (height - inkHeight) * 0.5f;
        return Math.round(inkTop) - metrics.inkTop();
    }

    protected final void configureCustomRender(OreCustomRender render) {
        customView = render == null ? null : new RenderView(render);
    }

    protected final void customRender(IRenderContext ctx) {
        RenderView view = customView;
        if (view == null) return;
        view.ctx = ctx;
        try {
            view.render.render(view);
        } finally {
            view.ctx = null;
        }
    }

    private final class RenderView implements CustomRenderContext {

        private final OreCustomRender render;
        private IRenderContext ctx;

        private RenderView(OreCustomRender render) {
            this.render = render;
        }

        @Override
        public Rect2f bounds() {
            return OreWidget.this.bounds();
        }

        @Override
        public int color(ColorRole role) {
            return OreWidget.this.color(role);
        }

        @Override
        public float space(Space space) {
            return context.theme().space(space);
        }

        @Override
        public float size(SizeToken token) {
            return context.theme().size(token);
        }

        @Override
        public float radius(Radius radius) {
            return context.theme().radius(radius);
        }

        @Override
        public void rect(Rect2f rect, ColorRole role) {
            fill(ctx, role, rect.x(), rect.y(), rect.width(), rect.height());
        }

        @Override
        public void roundedRect(Rect2f rect, ColorRole role, Radius radius) {
            fillForm(ctx, role, rect.x(), rect.y(), rect.width(), rect.height(), radius);
        }

        @Override
        public void roundedOutline(Rect2f rect, ColorRole role, Radius radius, Border thickness) {
            float width = context.theme().border(thickness);
            if (width <= 0f || rect.isEmpty()) return;
            ctx.submitSdfRect(rect, color(role), resolvedRadius(radius, rect.width(), rect.height()), width);
        }

        @Override
        public void panel(Rect2f rect, PanelStyle style) {
            OreWidget.this.panel(ctx, rect, style, MaterialKey.NONE);
        }

        @Override
        public void outline(Rect2f rect, ColorRole role, Border thickness) {
            OreWidget.this.outline(ctx, role, rect.x(), rect.y(), rect.width(), rect.height(),
                    context.theme().border(thickness));
        }

        @Override
        public void polyline(float[] xs, float[] ys, int count, ColorRole role, StrokeStyle style) {
            var theme = context.theme();
            ctx.pushTransform(bounds().x(), bounds().y(), 1f);
            try {
                ctx.submitStroke(xs, ys, count, color(role), theme.border(style.width()),
                        theme.space(style.dash()), theme.space(style.gap()), style.phase(),
                        style.cap() == StrokeStyle.Cap.ROUND,
                        style.join() == StrokeStyle.Join.MITER ? style.miterLimit() : 0f, false);
            } finally {
                ctx.popTransform();
            }
        }

        @Override
        public void arc(float cx, float cy, float radius, float start, float sweep, ColorRole role,
                        Border width, StrokeStyle.Cap cap) {
            ctx.pushTransform(bounds().x(), bounds().y(), 1f);
            try {
                ctx.submitArc(cx, cy, radius, start, sweep, color(role), context.theme().border(width),
                        cap == StrokeStyle.Cap.ROUND);
            } finally {
                ctx.popTransform();
            }
        }

        @Override
        public void areaGradient(float[] xs, float[] ys, int count, float baseline, ColorRole top, ColorRole bottom) {
            ctx.pushTransform(bounds().x(), bounds().y(), 1f);
            try {
                ctx.submitAreaGradient(xs, ys, count, baseline, color(top), color(bottom));
            } finally {
                ctx.popTransform();
            }
        }

        @Override
        public void text(Rect2f box, IText text, TypeRole role, ColorRole color) {
            OreWidget.this.text(ctx, text, box.x(), textY(box, text, role), role, color);
        }

        @Override
        public void text(Rect2f box, IText text, TypeRole role, ColorRole color, TextEffects effects) {
            ctx.submitText(text, box.x(), textY(box, text, role), role, color, effects);
        }

        @Override
        public void textArgb(Rect2f box, IText text, TypeRole role, TextPaint paint) {
            ctx.submitTextArgb(text, box.x(), textY(box, text, role), role, paint.argb(), paint.effects());
        }

        private float textY(Rect2f box, IText text, TypeRole role) {
            TextMetrics metrics = context.textMeasurer().measure(text, role, box.width());
            return textCenterY(box.y(), box.height(), metrics);
        }

        @Override
        public void icon(Rect2f box, IconKey key, ColorRole role) {
            int size = (int) Math.min(box.width(), box.height());
            OreWidget.this.icon(ctx, key, box.x(), box.y(), size, role);
        }

    }
}
