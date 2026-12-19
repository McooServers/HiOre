package dev.hiore.theme;

/** Toggle geometry and state colors. Value and input belong to the widget. */
public enum ToggleAppearance {
    ORE, FLAT, ROUNDED;

    public ColorRole track(boolean on, ControlState state) {
        if (this == ORE) {
            return on ? ColorRole.ACCENT_DEFAULT : ColorRole.SWITCH_TRACK;
        }
        return switch (state) {
            case DISABLED -> on ? ColorRole.ACCENT_DISABLED : ColorRole.SURFACE_RAISED_DISABLED;
            case HOVER -> on ? ColorRole.ACCENT_HOVER : ColorRole.SWITCH_TRACK_HIGHLIGHT;
            case PRESSED -> on ? ColorRole.ACCENT_PRESSED : ColorRole.SURFACE_RAISED_PRESSED;
            default -> on ? ColorRole.ACCENT_DEFAULT : ColorRole.SWITCH_TRACK;
        };
    }

    public ColorRole thumb(ControlState state) {
        if (this == ORE) {
            return ColorRole.SWITCH_THUMB;
        }
        return switch (state) {
            case DISABLED -> ColorRole.TEXT_DISABLED;
            case HOVER -> ColorRole.SWITCH_THUMB_HIGHLIGHT;
            default -> ColorRole.SWITCH_THUMB;
        };
    }
}
