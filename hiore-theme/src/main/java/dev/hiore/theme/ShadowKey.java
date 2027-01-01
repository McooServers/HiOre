package dev.hiore.theme;

public record ShadowKey(String name) {
    public static final ShadowKey FLOATING = new ShadowKey("floating");

    public ShadowKey {
        PanelStyle.checkName(name);
    }
}
