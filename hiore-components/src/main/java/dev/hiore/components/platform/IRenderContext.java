package dev.hiore.components.platform;

import dev.hiore.core.geom.Rect2f;
import dev.hiore.components.SvgDocument;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.TextEffects;
import dev.hiore.theme.TypeRole;

public interface IRenderContext {
    void begin();

    void end();

    void submitPixelRect(Rect2f rect, int argb);

    /** A positive border draws just the inner stroke. Zero draws the fill. */
    void submitSdfRect(Rect2f rect, int argb, float radius, float border);

    /** Add premultiplied panel samples into an isolated layer, then composite once. */
    default void pushPanelBlend() { }
    default void popPanelBlend() { }

    /** Adapters may opt in to a window-space modal backdrop. */
    default boolean submitWindowBackdrop(int argb) { return false; }

    /** One material stack, clipped to a common silhouette. Border and shadow may be absent. */
    default void submitPanel(Rect2f rect, float radius, MaterialKey material, BorderKey border, ShadowKey shadow) {
    }

    void submitText(IText text, float x, float y, TypeRole role, ColorRole color);

    default void submitSvg(SvgDocument svg, Rect2f rect, int currentColor) {
    }

    /**
     * Submits text with an explicit ARGB colour (E4). Used for dynamic semantic colours (e.g. a
     * red/green item count) without polluting the themed {@link ColorRole} set. The default falls
     * back to the primary text colour so non-rewriting backends still render.
     */
    default void submitTextArgb(IText text, float x, float y, TypeRole role, int argb) {
        submitText(text, x, y, role, ColorRole.TEXT_PRIMARY);
    }

    default void submitText(IText text, float x, float y, TypeRole role, ColorRole color, boolean shadow) {
        submitText(text, x, y, role, color);
    }

    /** Decorations are optional on older backends. Preserve their explicit colour path. */
    default void submitTextArgb(IText text, float x, float y, TypeRole role, int argb, TextEffects effects) {
        submitTextArgb(text, x, y, role, argb);
    }

    default void submitText(IText text, float x, float y, TypeRole role, ColorRole color, TextEffects effects) {
        submitText(text, x, y, role, color);
    }

    default void submitTextClipped(IText text, float x, float y, TypeRole role, ColorRole color,
                                   Rect2f clip) {
        if (clip == null || clip.isEmpty()) {
            return;
        }
        pushClip(clip);
        try {
            submitText(text, x, y, role, color);
        } finally {
            popClip();
        }
    }

    void pushClip(Rect2f rect);

    void popClip();

    void pushTransform(float translateX, float translateY, float scale);

    void popTransform();

    void pushOpacity(float alpha);

    /** Logical size of a physical pixel under the current fit and GUI transforms. */
    default float pixelSize() { return 1f; }

    default boolean supportsLayerComposition() { return false; }

    /** Group compositing includes native items and pictures. Headless implementations keep opacity. */
    default void pushLayer(dev.hiore.core.geom.SceneProjection projection, float alpha) {
        pushOpacity(alpha);
    }

    default void popLayer() {
        popOpacity();
    }

    /** Identify the host projection so a direct window turn can wrap it. */
    default void pushSceneLayer(dev.hiore.core.geom.SceneProjection projection, float alpha) {
        pushLayer(projection, alpha);
    }

    /** A unit-window projection. The page contents still use the current scene pose. */
    default void pushWindowPage(dev.hiore.core.geom.SceneProjection projection) {
        pushLayer(projection, 1f);
    }

    default void popWindowPage() {
        popLayer();
    }

    default void blurBackdrop(float progress) {
    }

    void popOpacity();

    /**
     * Draws an external texture (e.g. {@code "example:textures/gui/icon.png"})
     * into {@code rect}, tinted by {@code tintArgb} (E5). Missing/invalid textures must degrade
     * silently to a placeholder or no-op with a rate-limited log, never throw and abort the frame.
     */
    default void submitTexture(String textureId, Rect2f rect, int tintArgb) {
        // no-op default
    }

    /** Submits an anti-aliased polyline. Invalid or empty input is ignored by implementations. */
    default void submitPolyline(float[] xs, float[] ys, int count, int argb, float thickness,
                                float dashLen, float gapLen) {
        // no-op default keeps old adapters and headless stubs source and binary compatible
    }

    default void submitStroke(float[] xs, float[] ys, int count, int argb, float width,
                              float dash, float gap, float phase, boolean round, float miterLimit, boolean closed) {
        submitPolyline(xs, ys, count, argb, width, dash, gap);
    }

    /** Submits a vertical gradient between a polyline and a baseline. */
    default void submitAreaGradient(float[] xs, float[] ys, int count, float baselineY,
                                    int topArgb, int bottomArgb) {
        // no-op default
    }

    /** Submits a filled and optionally stroked polygon. */
    default void submitPolygon(float[] xs, float[] ys, int count, int fillArgb, int strokeArgb,
                               float strokeWidth) {
        // no-op default
    }

    /** Submits an anti-aliased circle or ring. */
    default void submitCircle(float cx, float cy, float radius, int fillArgb, int strokeArgb,
                              float strokeWidth) {
        // no-op default
    }

    /** Submits a circular arc. Angles are expressed in degrees. */
    default void submitArc(float cx, float cy, float radius, float startDeg, float sweepDeg,
                           int argb, float thickness, boolean roundedCaps) {
        // no-op default
    }
}
