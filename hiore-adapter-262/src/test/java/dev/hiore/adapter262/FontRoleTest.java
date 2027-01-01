package dev.hiore.adapter262;

import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FontRoleTest {

    @Test
    void explicitSingleLineDisplayOnlyOverridesHarmonyForPrintableAscii() {
        var previous = OreFonts.pushScope(OreFonts.Family.HARMONY);
        try {
            assertTrue(FontRole.useDisplay(TypeRole.DISPLAY, "Flight 2027"));
            assertFalse(FontRole.useHd(TypeRole.DISPLAY, "Flight 2027"));
            assertFalse(FontRole.useDisplay(TypeRole.DISPLAY, "Flight 中文"));
            assertFalse(FontRole.useDisplay(TypeRole.DISPLAY, "Two\nLines"));
            assertFalse(FontRole.useDisplay(TypeRole.TITLE, "Flight"));
            assertFalse(FontRole.useDisplay(TypeRole.BODY, "Flight"));
        } finally {
            OreFonts.popScope(previous);
        }
        assertTrue(FontRole.useDisplay(TypeRole.TITLE, "Flight"));
    }

    @Test
    void asciiTitleUsesDisplayFont() {
        assertTrue(FontRole.useDisplay(TypeRole.TITLE, "Settings"));
        assertTrue(FontRole.useDisplay(TypeRole.TITLE, ""), "empty run is safe");
        assertTrue(FontRole.isAscii("Line 1\nLine 2"));
    }

    @Test
    void nonAsciiTitleFallsBackToBodyFont() {
        assertFalse(FontRole.useDisplay(TypeRole.TITLE, "设置"));
        assertFalse(FontRole.useDisplay(TypeRole.TITLE, "Café"), "accented Latin must not use display");
        assertFalse(FontRole.isAscii("中文标题"));
    }

    @Test
    void nonTitleNeverUsesDisplayFont() {
        assertFalse(FontRole.useDisplay(TypeRole.HEADING, "Settings"));
        assertFalse(FontRole.useDisplay(TypeRole.BODY, "Settings"));
        assertFalse(FontRole.useDisplay(null, "Settings"));
    }
}