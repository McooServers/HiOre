package dev.hiore.theme;

/** Button surface and label geometry, independent of the action's semantic variant. */
public enum ButtonAppearance {
    ORE, FLAT, ROUNDED;

    public boolean beveled(ButtonVariant variant) {
        return this == ORE && variant != ButtonVariant.GHOST;
    }

    public boolean drawsSurface(ButtonVariant variant, ControlState state) {
        return this == ORE || variant != ButtonVariant.GHOST
                || state == ControlState.HOVER || state == ControlState.PRESSED;
    }

    public boolean labelShadow(ButtonVariant variant) {
        return this == ORE && variant == ButtonVariant.HERO;
    }
}
