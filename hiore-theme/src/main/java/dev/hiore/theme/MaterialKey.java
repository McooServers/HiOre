package dev.hiore.theme;

public record MaterialKey(String name) {
    public static final MaterialKey NONE = new MaterialKey("none");
    public static final MaterialKey BASE = new MaterialKey("base");
    public static final MaterialKey CARD = new MaterialKey("card");
    public static final MaterialKey WELL = new MaterialKey("well");
    public static final MaterialKey TOOLBAR = new MaterialKey("toolbar");
    public static final MaterialKey GLASS = new MaterialKey("glass");

    public MaterialKey {
        PanelStyle.checkName(name);
    }
}
