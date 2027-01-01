package dev.hiore.core.anim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EasingsTest {
    @Test
    void symmetricPowerCurvesAreMonotonicAndMeetAtHalfTime() {
        for (Easing curve : new Easing[] { Easings.EASE_IN_OUT_CUBIC, Easings.EASE_IN_OUT_QUINT }) {
            assertEquals(0f, curve.apply(-1f));
            assertEquals(0f, curve.apply(0f));
            assertEquals(0.5f, curve.apply(0.5f));
            assertEquals(1f, curve.apply(1f));
            assertEquals(1f, curve.apply(2f));
            float previous = 0;
            for (int i = 0; i <= 1000; i++) {
                float t = i / 1000f;
                float current = curve.apply(t);
                assertTrue(current >= previous);
                assertEquals(1f - current, curve.apply(1f - t), 0.000001f);
                previous = current;
            }
        }
        assertEquals(0.0625f, Easings.EASE_IN_OUT_CUBIC.apply(0.25f));
        assertEquals(0.015625f, Easings.EASE_IN_OUT_QUINT.apply(0.25f));
    }

    @Test
    void standardEasingHitsEndpoints() {
        assertEquals(0f, Easings.ORE_STANDARD.apply(0f), 0.0001f);
        assertEquals(1f, Easings.ORE_STANDARD.apply(1f), 0.0001f);
        assertEquals(0f, Easings.ORE_STANDARD.apply(-1f), 0.0001f);
        assertEquals(1f, Easings.ORE_STANDARD.apply(2f), 0.0001f);
    }

    @Test
    void standardEasingIsMonotonic() {
        float previous = 0f;
        for (int i = 0; i <= 100; i++) {
            float value = Easings.ORE_STANDARD.apply(i / 100f);
            assertTrue(value + 0.0001f >= previous);
            previous = value;
        }
    }

    @Test
    void allPresetsStayInsideUnitRange() {
        for (int i = 0; i <= 100; i++) {
            float t = i / 100f;
            float standard = Easings.ORE_STANDARD.apply(t);
            float enter = Easings.ORE_ENTER.apply(t);
            float exit = Easings.ORE_EXIT.apply(t);
            assertTrue(standard >= 0f && standard <= 1f);
            assertTrue(enter >= 0f && enter <= 1f);
            assertTrue(exit >= 0f && exit <= 1f);
        }
    }

    @Test
    void invalidControlPointsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Easings.cubicBezier(-0.1f, 0f, 0f, 1f));
        assertThrows(IllegalArgumentException.class, () -> Easings.cubicBezier(0f, 0f, 1.1f, 1f));
    }
}