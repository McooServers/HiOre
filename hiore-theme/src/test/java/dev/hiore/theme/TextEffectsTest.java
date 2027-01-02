package dev.hiore.theme;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEffectsTest {
    @Test
    void layersCanBeDisabledIndependently() {
        assertFalse(TextEffects.NONE.hasOutline());
        assertFalse(TextEffects.NONE.hasShadow());
        var shadow = new TextEffects(-1, 0, 0x01000000, -1.5f, 0);
        assertTrue(shadow.hasShadow());
        assertFalse(shadow.hasOutline());
        assertEquals(-1.5f, shadow.shadowDxPx());
        var outline = new TextEffects(-1, 4, 0x00123456, 4, 3);
        assertTrue(outline.hasOutline());
        assertFalse(outline.hasShadow());
        assertFalse(new TextEffects(0x00123456, 2, 0, 0, 0).hasOutline());
        assertEquals(new TextEffects(0xC007121E, 1.25f, 0x7807121E, 0, 1.5f), OreTokens.HUD_TEXT);
        assertThrows(NullPointerException.class, () -> new TextPaint(-1, null));
    }

    @Test
    void rejectsNonFiniteOrOutOfRangeGeometryBeforeRendering() {
        for (float value : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -32768, 32768}) {
            assertThrows(IllegalArgumentException.class, () -> new TextEffects(0, value, 0, 0, 0));
            assertThrows(IllegalArgumentException.class, () -> new TextEffects(0, 0, 0, value, 0));
            assertThrows(IllegalArgumentException.class, () -> new TextEffects(0, 0, 0, 0, value));
        }
        assertThrows(IllegalArgumentException.class, () -> new TextEffects(-1, -0.1f, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new TextEffects(-1, 4.01f, 0, 0, 0));
    }
}
