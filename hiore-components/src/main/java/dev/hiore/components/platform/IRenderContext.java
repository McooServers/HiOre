package dev.hiore.components.platform;

import dev.hiore.core.geom.Rect2f;
import dev.hiore.components.SvgDocument;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;

public interface IRenderContext {
    void begin();

    void end();

    void submitPixelRect(Rect2f rect, int argb);

    void submitSdfRect(Rect2f rect, int argb, float radius, float border);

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

    void popOpacity();

    /**
     * Draws an external texture (e.g. {@code "example:textures/gui/icon.png"})
     * into {@code rect}, tinted by {@code tintArgb} (E5). Missing/invalid textures must degrade
     * silently to a placeholder or no-op with a rate-limited log, never throw and abort the frame.
     */
    default void submitTexture(String textureId, Rect2f rect, int tintArgb) {
        // no-op default
    }
}