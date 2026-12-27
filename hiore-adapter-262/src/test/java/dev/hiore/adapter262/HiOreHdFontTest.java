package dev.hiore.adapter262;

import dev.hiore.theme.TypeRole;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiOreHdFontTest {
    @Test
    void logicalSizeOrderMatchesTypographyHierarchy() {
        assertTrue(HiOreHdFont.logicalSize(TypeRole.TITLE) > HiOreHdFont.logicalSize(TypeRole.HEADING));
        assertTrue(HiOreHdFont.logicalSize(TypeRole.HEADING) > HiOreHdFont.logicalSize(TypeRole.BODY));
        assertTrue(HiOreHdFont.logicalSize(TypeRole.BODY) >= HiOreHdFont.logicalSize(TypeRole.LABEL));
        assertTrue(HiOreHdFont.logicalSize(TypeRole.LABEL) > HiOreHdFont.logicalSize(TypeRole.CAPTION));
        assertTrue(HiOreHdFont.logicalSize(TypeRole.MONO) > HiOreHdFont.logicalSize(TypeRole.CAPTION));
    }

    @Test
    void physicalPixelsScalesSnapsAndClamps() {
        assertEquals(20, HiOreHdFont.physicalPixels(TypeRole.HEADING, 2.0f));
        assertEquals(30, HiOreHdFont.physicalPixels(TypeRole.HEADING, 3.0f));
        assertEquals(8, HiOreHdFont.physicalPixels(TypeRole.CAPTION, 0.5f));
        assertEquals(96, HiOreHdFont.physicalPixels(TypeRole.TITLE, 12.0f));
        assertEquals(15f, HiOreHdFont.snapPhysical(14.6f));
        assertEquals(14f, HiOreHdFont.snapPhysical(14.4f));
    }

    @Test
    void shelfPackingAdvancesRowsAndRejectsOverflow() {
        int[] shelf = new int[3];
        int[] xy = new int[2];
        assertTrue(HiOreHdFont.tryPackShelf(shelf, 10, 12, 32, 1, xy));
        assertEquals(1, xy[0]);
        assertEquals(1, xy[1]);
        // Second 10x12 glyph fits beside first (12 + 12 = 24 <= 32)
        assertTrue(HiOreHdFont.tryPackShelf(shelf, 10, 12, 32, 1, xy));
        assertEquals(13, xy[0]);
        assertEquals(1, xy[1]);
        // Third wraps onto next shelf at y = 14 + 1 = 15
        assertTrue(HiOreHdFont.tryPackShelf(shelf, 10, 12, 32, 1, xy));
        assertEquals(1, xy[0]);
        assertEquals(15, xy[1]);
        // Oversized glyph does not fit remaining height
        assertFalse(HiOreHdFont.tryPackShelf(shelf, 20, 20, 32, 1, xy));
    }

    @Test
    void hdTextRenderStateClipsBoundsAndDropsEmptyOrDisjoint() {
        assertNull(HdTextRenderState.computeBounds(10f, 10f, 10f, 20f, null));
        assertNull(HdTextRenderState.computeBounds(10f, 10f, 30f, 20f, new ScreenRectangle(0, 0, 0, 10)));
        assertNull(HdTextRenderState.computeBounds(10f, 10f, 30f, 20f, new ScreenRectangle(50, 50, 20, 20)));
        ScreenRectangle clipped = HdTextRenderState.computeBounds(
                10.2f, 10.4f, 30.8f, 20.6f, new ScreenRectangle(15, 0, 10, 100));
        assertNotNull(clipped);
        assertEquals(15, clipped.left());
        assertEquals(25, clipped.right());
        assertEquals(10, clipped.top());
        assertEquals(21, clipped.bottom());
    }

    @Test
    void oreFontsTracksBuiltInAndRejectsInvalidCustomFonts() {
        OreFonts.Snapshot initial = OreFonts.snapshot();
        try {
            OreFonts.setBodyFamily(OreFonts.Family.DEFAULT);
            assertEquals(OreFonts.Family.DEFAULT, OreFonts.bodyFamily());
            assertFalse(OreFonts.isHdFontActive());
            assertNull(OreFonts.customFontId());

            OreFonts.Snapshot savedDefault = OreFonts.snapshot();
            OreFonts.setBodyFamily(OreFonts.Family.HARMONY);
            assertTrue(OreFonts.isHdFontActive());
            assertNull(OreFonts.customFontId());

            assertFalse(OreFonts.setCustomBodyFont("", new byte[0]));
            assertFalse(OreFonts.setCustomBodyFont("bad:font", new byte[]{1, 2, 3, 4}));
            assertEquals(OreFonts.Family.HARMONY, OreFonts.bodyFamily());
            assertNull(OreFonts.customFontId());

            OreFonts.restore(savedDefault);
            assertEquals(OreFonts.Family.DEFAULT, OreFonts.bodyFamily());
            assertFalse(OreFonts.isHdFontActive());
        } finally {
            OreFonts.restore(initial);
        }
    }
}
