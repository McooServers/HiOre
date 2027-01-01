package dev.hiore.theme;

import java.util.regex.Pattern;

/** Null fields inherit the form radius and surface fill, with no border or shadow. */
public record PanelStyle(Radius radius, MaterialKey background, BorderKey border, ShadowKey shadow) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(?:-[a-z0-9]+)*");

    static void checkName(String value) {
        if (value == null || !NAME.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid panel token name: " + value);
        }
    }

    static void checkOpacity(float value) {
        if (!(value >= 0f && value <= 1f)) {
            throw new IllegalArgumentException("Expected opacity in [0, 1]");
        }
    }

    /** Resolve references on mount so missing CSS tokens get a useful diagnostic. */
    public void validate(OreTheme theme) {
        if (background != null) theme.material(background);
        if (border != null) theme.panelBorder(border);
        if (shadow != null) theme.shadows(shadow);
    }
}
