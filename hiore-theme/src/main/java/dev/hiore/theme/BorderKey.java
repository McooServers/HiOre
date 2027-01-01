package dev.hiore.theme;

public record BorderKey(String name) {
    public static final BorderKey GLASS = new BorderKey("glass");

    public BorderKey {
        PanelStyle.checkName(name);
    }
}
