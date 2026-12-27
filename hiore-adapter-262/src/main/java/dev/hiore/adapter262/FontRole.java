package dev.hiore.adapter262;

import dev.hiore.theme.TypeRole;

/**
 * Decides whether a text run may use the {@code hiore:minecraft_ten} display font. That display
 * font only covers Latin/ASCII; CJK and other non-ASCII glyphs are missing and render as boxes, so
 * any non-ASCII text (including Chinese titles) falls back to the body/default font (P47).
 */
final class FontRole {
    private FontRole() {
    }

    static boolean useDisplay(TypeRole role, String text) {
        return OreFonts.bodyFamily() == OreFonts.Family.DEFAULT
                && role == TypeRole.TITLE && isAscii(text);
    }

    static boolean isAscii(String text) {
        if (text == null) {
            return true;
        }
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            if (codePoint > 0x7F) {
                return false;
            }
            i += Character.charCount(codePoint);
        }
        return true;
    }
}