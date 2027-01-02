package dev.hiore.components.render;

import dev.hiore.components.IconKey;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TextEffects;
import dev.hiore.theme.TextPaint;
import dev.hiore.theme.TypeRole;
import dev.hiore.theme.StrokeStyle;

/**
 * Restricted primitive surface handed to {@link OreCustomRender}. It exposes submitted primitives
 * and token lookups only; it never exposes the raw {@code IRenderContext}.
 */
public interface CustomRenderContext {
    Rect2f bounds();

    int color(ColorRole role);

    float space(Space space);

    float size(SizeToken token);

    float radius(Radius radius);

    void rect(Rect2f rect, ColorRole role);

    void roundedRect(Rect2f rect, ColorRole role, Radius radius);

    void roundedOutline(Rect2f rect, ColorRole role, Radius radius, Border thickness);

    /** Paint the same themed material stack as a surface. An omitted background is transparent. */
    void panel(Rect2f rect, PanelStyle style);

    void outline(Rect2f rect, ColorRole role, Border thickness);

    /** Plot operations (polyline, arc, areaGradient) use coordinates relative to the widget origin. */
    void polyline(float[] xs, float[] ys, int count, ColorRole color, StrokeStyle stroke);

    /** Radius and centre are plot coordinates. Positive sweep is clockwise in GUI space. */
    void arc(float cx, float cy, float radius, float startDegrees, float sweepDegrees,
             ColorRole color, Border width, StrokeStyle.Cap cap);

    void areaGradient(float[] xs, float[] ys, int count, float baseline, ColorRole top, ColorRole bottom);

    void text(Rect2f box, IText text, TypeRole role, ColorRole color);

    /** Same text box and baseline as text(). Decorations extend to the enclosing clip. */
    default void text(Rect2f box, IText text, TypeRole role, ColorRole color, TextEffects effects) {
        text(box, text, role, color);
    }

    /** A reusable explicit-colour readout. A legacy view falls back to its primary text. */
    default void textArgb(Rect2f box, IText text, TypeRole role, TextPaint paint) {
        text(box, text, role, ColorRole.TEXT_PRIMARY);
    }

    void icon(Rect2f box, IconKey key, ColorRole role);
}
