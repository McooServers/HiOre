package dev.hiore.theme;

public enum SizeToken {
    CONTROL_HEIGHT_SM(16),
    CONTROL_HEIGHT_MD(20),
    CONTROL_HEIGHT_LG(24),
    CHOICE_BOX(16),
    SLOT_STANDARD(18),
    SLOT_LARGE(26),
    SLOT_LARGE_INNER(20),
    ICON_SM(8),
    ICON_MD(12),
    ICON_LG(16),
    LOGO_SM(32),
    LOGO_MD(64),
    LOGO_LG(128),

    SLIDER_TRACK(6),
    SLIDER_WIDTH(180),
    TOGGLE_TRACK(13),
    TOGGLE_THUMB(15),
    SLIDER_KNOB_W(14),
    SLIDER_KNOB_H(14),
    SCROLLBAR_W(4),
    SCROLLBAR_MIN_THUMB(8),
    TAB_HEIGHT(22),
    TAB_WIDTH_SM(96),
    TAB_WIDTH_MD(128),
    TAB_WIDTH_LG(160),

    TAB_HEIGHT_MD(24),
    TAB_HEIGHT_LG(28),
    TAB_STRIP_WIDTH(140),
    DIVIDER(2),
    BADGE_HEIGHT(14),
    TOOLTIP_MAX_WIDTH(200),
    TOAST_WIDTH(240),
    TOAST_MIN_HEIGHT(36),
    MODAL_W_SM(220),
    MODAL_W_MD(320),
    SCENE_WIDE(448),
    SCENE_EXTRA_WIDE(480),
    PANEL_TITLE_H(22),
    CHOICE_INNER(12),

    BADGE_MIN_WIDTH(80),
    CONTEXT_MENU_MIN_WIDTH(80),
    MODAL_OK_W(60),
    MODAL_BODY_Y(38),
    PANEL_MIN_WIDTH(260),
    SCROLL_HEIGHT(100),
    VERTICAL_STRIP_HEIGHT(110),
    TABVIEW_DEFAULT_WIDTH(360),
    ENTITY_PREVIEW(40),
    MODEL_PREVIEW(160),
    HUB_WIDTH(512),
    HUB_HEIGHT(288),
    TOOL_WIDTH(232),
    TOOL_HEIGHT(60),
    TOOL_TITLE(140),
    TOOL_STAR(28),
    HUB_DRAWER_WIDTH(744),
    HUB_DRAWER_HEIGHT(465),
    HUB_ULTRAWIDE_WIDTH(980),
    HUB_ULTRAWIDE_HEIGHT(465),
    HUB_TILE_WIDTH(228),
    HUB_TILE_HEIGHT(62),
    HUB_TILE_ICON_BOX(26),
    HUB_TILE_ICON(16),
    HUB_TILE_TEXT(194);

    private final int value;

    SizeToken(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }
}
