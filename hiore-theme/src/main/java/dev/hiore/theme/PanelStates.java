package dev.hiore.theme;

/** Null state overrides inherit normal. Null normal delegates to the original widget skin. */
public record PanelStates(PanelStyle normal, PanelStyle hover, PanelStyle pressed,
                          PanelStyle disabled, PanelStyle focused) {
    public static PanelStates of(PanelStyle normal) {
        return new PanelStates(normal, null, null, null, null);
    }

    public void validate(OreTheme theme) {
        if (normal != null) normal.validate(theme);
        if (hover != null) hover.validate(theme);
        if (pressed != null) pressed.validate(theme);
        if (disabled != null) disabled.validate(theme);
        if (focused != null) focused.validate(theme);
    }

    public PanelStyle resolve(ControlState state) {
        PanelStyle style = switch (state) {
            case DEFAULT -> normal;
            case HOVER -> hover;
            case PRESSED -> pressed;
            case DISABLED -> disabled;
            case FOCUSED -> focused;
        };
        return style == null ? normal : style;
    }
}
