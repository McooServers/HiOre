package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.Space;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.TypeRole;

import java.util.List;

public final class OreContextMenu extends OreWidget {
    private static final float ITEM_HEIGHT = SizeToken.CONTROL_HEIGHT_MD.value();
    private static final float MIN_WIDTH = SizeToken.CONTEXT_MENU_MIN_WIDTH.value();
    private static final float MAX_WIDTH = SizeToken.TOOLTIP_MAX_WIDTH.value();

    private final List<ContextMenuEntry> entries;
    private MenuPopup popup;
    private boolean open;
    private int selected;
    private int hovered = -1;

    public OreContextMenu(ComponentContext context, List<ContextMenuEntry> entries) {
        super(context);
        this.entries = List.copyOf(entries);
    }

    public boolean isOpen() {
        return open;
    }

    public int selectedIndex() {
        return selected;
    }

    public void open(float x, float y) {
        OverlayManager manager = overlayManager();
        if (manager == null || entries.isEmpty()) {
            return;
        }
        if (popup == null) {
            popup = new MenuPopup(context, this, entries, measureWidth());
        }
        popup.layoutNode().frame().set(x, y, measureWidth(), entries.size() * ITEM_HEIGHT);
        popup.syncFrames();
        manager.push(popup, OverlayManager.Layer.POPUP);
        open = true;
    }

    public void close() {
        if (popup != null) {
            OverlayManager manager = overlayManager();
            if (manager != null) {
                manager.remove(popup);
            }
        }
        open = false;
        hovered = -1;
    }

    @Override
    public void setOverlayManager(OverlayManager overlayManager) {
        super.setOverlayManager(overlayManager);
        if (open && overlayManager != null && popup != null) {
            overlayManager.push(popup, OverlayManager.Layer.POPUP);
        }
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        if (popup != null) {
            popup.syncFrames();
        }
    }

    private float measureWidth() {
        float width = MIN_WIDTH;
        for (ContextMenuEntry entry : entries) {
            TextMetrics metrics = context.textMeasurer().measure(entry.label(), TypeRole.LABEL, 0f);
            width = Math.max(width, metrics.width() + SizeToken.PANEL_TITLE_H.value());
        }
        return Math.min(MAX_WIDTH, width);
    }

    private static final class MenuPopup extends OreWidget {
        private final OreContextMenu owner;
        private final List<ContextMenuEntry> entries;
        private final float width;

        private MenuPopup(ComponentContext context, OreContextMenu owner,
                          List<ContextMenuEntry> entries, float width) {
            super(context);
            this.owner = owner;
            this.entries = entries;
            this.width = width;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int index = (int) ((y - bounds().y()) / ITEM_HEIGHT);
            if (index < 0 || index >= entries.size()) {
                owner.close();
                return true;
            }
            owner.selected = index;
            ContextMenuEntry entry = entries.get(index);
            owner.close();
            entry.action().run();
            return true;
        }

        @Override
        public boolean pointerMove(float x, float y) {
            int index = (int) ((y - bounds().y()) / ITEM_HEIGHT);
            owner.hovered = index >= 0 && index < entries.size() ? index : -1;
            return true;
        }

        @Override
        boolean pointerDownOutside(float x, float y) {
            owner.close();
            return true;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            FormAppearance form = context.theme().formAppearance();
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            float edge = Border.HAIRLINE.value();
            float thick = Border.THICK.value();
            if (form == FormAppearance.ROUNDED) {
                fillForm(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Radius.LG);
                fillForm(ctx, ColorRole.SURFACE_CARD, x + edge, y + edge, w - edge * 2f, h - edge * 2f, Radius.LG);
                for (int i = 0; i < entries.size(); i++) {
                    boolean highlighted = i == owner.selected || i == owner.hovered;
                    float itemY = y + i * ITEM_HEIGHT + thick;
                    float itemH = Math.max(edge, ITEM_HEIGHT - thick * 2f);
                    if (entries.get(i).danger()) {
                        fillForm(ctx, ColorRole.DANGER_DEFAULT, x + thick, itemY, width - thick * 2f, itemH, Radius.SM);
                    } else if (highlighted) {
                        fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, x + thick, itemY, width - thick * 2f, itemH, Radius.SM);
                    }
                    if (highlighted) {
                        fillForm(ctx, entries.get(i).danger() ? ColorRole.TEXT_ON_ACCENT : ColorRole.ACCENT_DEFAULT,
                                x + thick, itemY + edge, thick, Math.max(edge, itemH - edge * 2f), Radius.SM);
                    }
                }
                return;
            }
            if (form == FormAppearance.FLAT) {
                fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
                for (int i = 0; i < entries.size(); i++) {
                    boolean highlighted = i == owner.selected || i == owner.hovered;
                    float itemY = y + i * ITEM_HEIGHT + edge;
                    if (entries.get(i).danger()) {
                        fill(ctx, ColorRole.DANGER_DEFAULT, x + edge, itemY, width - thick, ITEM_HEIGHT - thick);
                    } else if (highlighted) {
                        fill(ctx, ColorRole.SURFACE_RAISED_HOVER, x + edge, itemY, width - thick, ITEM_HEIGHT - thick);
                    }
                    if (highlighted) {
                        fill(ctx, entries.get(i).danger() ? ColorRole.TEXT_ON_ACCENT : ColorRole.ACCENT_DEFAULT,
                                x + edge, itemY, thick, ITEM_HEIGHT - thick);
                    }
                }
                return;
            }
            fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
            fill(ctx, ColorRole.BEVEL_LIGHT, x + edge, y + edge, w - thick, edge);
            fill(ctx, ColorRole.BEVEL_DARK, x + edge, y + h - thick, w - thick, edge);
            for (int i = 0; i < entries.size(); i++) {
                boolean highlighted = i == owner.selected || i == owner.hovered;
                float itemY = y + i * ITEM_HEIGHT + edge;
                if (entries.get(i).danger()) {
                    fill(ctx, ColorRole.DANGER_DEFAULT, x + edge, itemY, width - thick, ITEM_HEIGHT - thick);
                } else if (highlighted) {
                    fill(ctx, ColorRole.SURFACE_RAISED_HOVER, x + edge, itemY, width - thick, ITEM_HEIGHT - thick);
                } else if (i % 2 == 1) {
                    fill(ctx, ColorRole.SURFACE_BASE, x + edge, itemY, width - thick, ITEM_HEIGHT - thick);
                }
                if (highlighted) {
                    fill(ctx, entries.get(i).danger() ? ColorRole.TEXT_ON_ACCENT : ColorRole.ACCENT_DEFAULT,
                            x + edge, itemY, thick, ITEM_HEIGHT - thick);
                }
            }
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            for (int i = 0; i < entries.size(); i++) {
                ContextMenuEntry entry = entries.get(i);
                TextMetrics metrics = context.textMeasurer().measure(entry.label(), TypeRole.LABEL, 0f);
                text(ctx, entry.label(), bounds().x() + (Space.SM.value() + Space.XXS.value()),
                        textCenterY(bounds().y() + i * ITEM_HEIGHT, ITEM_HEIGHT, metrics),
                        TypeRole.LABEL, entry.danger() ? ColorRole.TEXT_ON_ACCENT : ColorRole.TEXT_PRIMARY);
                if (i == owner.selected) {
                    float iconSize = SizeToken.ICON_MD.value();
                    icon(ctx, OreIcons.CHECK,
                            bounds().right() - Space.MD.value() - Border.HAIRLINE.value(),
                            Math.round(bounds().y() + i * ITEM_HEIGHT + (ITEM_HEIGHT - iconSize) * 0.5f),
                            (int) iconSize,
                            entry.danger() ? ColorRole.TEXT_ON_ACCENT : ColorRole.TEXT_PRIMARY);
                }
            }
        }
    }
}