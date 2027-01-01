package dev.hiore.core.geom;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StrokePathTest {
    private final StrokePath path = new StrokePath();

    @Test
    void carriesPhaseOverShortSegmentsAndDuplicates() {
        float[] x = new float[64], y = new float[64];
        for (int i = 0; i < x.length; ++i) x[i] = i;
        x[30] = x[29];
        assertTrue(path.build(x, y, 64, false, 8, 4, 0.25f, false, false));
        assertEquals(6, path.size());
        assertEquals(5, path.get(0, 2));
        for (int i = 1; i < 6; ++i) {
            assertEquals(12 * i - 3, path.get(i, 0));
            assertEquals(Math.min(63, 12 * i + 5), path.get(i, 2));
            assertEquals(3, path.get(i, 6));
        }
    }

    @Test
    void onlyEndsGetFlatCapsAndMiterCarriesIncomingTangent() {
        assertTrue(path.build(new float[]{0, 3, 3, 3}, new float[]{0, 4, 4, 10},
                4, false, 7, 3, 0, false, true));
        assertEquals(3, path.size());
        assertEquals(StrokePath.FLAT_START, path.get(0, 6));
        assertEquals(StrokePath.MITER | StrokePath.FLAT_END, path.get(1, 6));
        assertEquals(0.6f, path.get(1, 4));
        assertEquals(0.8f, path.get(1, 5));
        assertEquals(6, path.get(1, 3));
        assertEquals(9, path.get(2, 1));
    }

    @Test
    void degenerateInvalidAndClosedPaths() {
        assertFalse(path.build(new float[4], new float[4], 4, false, 0, 0, 0, true, false));
        assertFalse(path.build(new float[]{0, 1, Float.NaN}, new float[3], 3, false, 0, 0, 0, true, false));
        assertEquals(0, path.size());
        assertTrue(path.build(new float[]{0, 4, 0}, new float[]{0, 0, 4}, 3, true, 0, 0, 0, false, true));
        for (int i = 0; i < 3; ++i) assertEquals(StrokePath.MITER, path.get(i, 6));
        assertFalse(path.build(new float[]{0, 20000}, new float[2], 2, false, 1, 1, 0, true, false));
    }
}
