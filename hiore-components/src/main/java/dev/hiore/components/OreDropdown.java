package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.ViewportClamp;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

import java.util.List;
import java.util.function.IntConsumer;

public final class OreDropdown extends OreInteractive {
    private static final LiteralText PLACEHOLDER = new LiteralText("Select…");
    private static final int ICON_GRID = 8;
    private static final int[] CHEVRON_DOWN = {
            0b00000000, 0b00000000, 0b10000001, 0b01000010,
            0b00100100, 0b00011000, 0b00000000, 0b00000000,
    };
    private static final int[] CHEVRON_UP = {
            0b00000000, 0b00000000, 0b00011000, 0b00100100,
            0b01000010, 0b10000001, 0b00000000, 0b00000000,
    };

    private final List<IText> items;
    private final DropdownSize dropdownSize;
    private int selected = -1;
    private boolean open;
    private DropdownPopup popup;
    private IntConsumer onSelect;

    public OreDropdown(ComponentContext context, DropdownSize dropdownSize, List<IText> items) {
        super(context);
        this.dropdownSize = dropdownSize;
        this.items = List.copyOf(items);
        style().height(dropdownSize == DropdownSize.COMPACT ? Space.LG.value() : SizeToken.CONTROL_HEIGHT_MD.value());
    }

    public int selected() {
        return selected;
    }

    public boolean isOpen() {
        return open;
    }

    public void select(int index) {
        if (index >= 0 && index < items.size()) {
            selected = index;
            if (onSelect != null) {
                onSelect.accept(index);
            }
        }
    }

    public void setOnSelect(IntConsumer listener) {
        this.onSelect = listener;
    }

    public void setOpen(boolean open) {
        this.open = open;
        syncPopup();
    }

    @Override
    public void setOverlayManager(OverlayManager overlayManager) {
        OverlayManager previous = overlayManager();
        if (previous != null && previous != overlayManager && popup != null) {
            previous.remove(popup);
            open = false;
        }
        super.setOverlayManager(overlayManager);
        syncPopup();
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        if (popup != null) {
            positionPopup();
            popup.syncFrames();
        }
    }

    private void syncPopup() {
        OverlayManager manager = overlayManager();
        if (manager == null) {
            return;
        }
        if (!open) {
            if (popup != null) {
                manager.remove(popup);
            }
            return;
        }
        if (popup == null) {
            popup = new DropdownPopup(context, this, items);
        }
        positionPopup();
        popup.syncFrames();
        manager.push(popup, OverlayManager.Layer.POPUP);
    }

    private void positionPopup() {
        popup.layoutNode().frame().set(bounds().x(), bounds().bottom(),
                bounds().width(), items.size() * SizeToken.SLOT_STANDARD.value() + Border.THICK.value());
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!isEnabled() || !contains(x, y)) {
            return false;
        }
        setOpen(!open);
        return true;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        return open;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        FormAppearance form = context.theme().formAppearance();
        if (form == FormAppearance.ORE) {
            fill(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height());
            outline(ctx, ColorRole.BORDER_OUTER, bounds().x(), bounds().y(), bounds().width(), bounds().height(), Border.HAIRLINE.value());
            fill(ctx, ColorRole.BEVEL_LIGHT, bounds().x() + Border.HAIRLINE.value(), bounds().y() + Border.HAIRLINE.value(), bounds().width() - Border.THICK.value(), Border.HAIRLINE.value());
            fill(ctx, ColorRole.BEVEL_DARK, bounds().x() + Border.HAIRLINE.value(), bounds().y() + bounds().height() - Border.HAIRLINE.value(),
                    bounds().width() - Border.THICK.value(), Border.HAIRLINE.value());
        } else if (form == FormAppearance.FLAT) {
            fill(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height());
            outline(ctx, ColorRole.BORDER_OUTER, bounds().x(), bounds().y(), bounds().width(), bounds().height(), Border.HAIRLINE.value());
        } else {
            fillForm(ctx, ColorRole.SURFACE_CARD, bounds().x(), bounds().y(), bounds().width(), bounds().height(), Radius.LG);
        }
        float arrowX = Math.round(bounds().x() + bounds().width() - SizeToken.SLOT_STANDARD.value());
        float arrowY = Math.round(bounds().y() + (bounds().height() - ICON_GRID) * 0.5f);
        int[] arrow = open ? CHEVRON_UP : CHEVRON_DOWN;
        for (int row = 0; row < ICON_GRID; row++) {
            int bits = arrow[row];
            for (int col = 0; col < ICON_GRID; col++) {
                if ((bits & (1 << (ICON_GRID - 1 - col))) != 0) {
                    fill(ctx, ColorRole.ICON_PRIMARY, arrowX + col, arrowY + row, Border.HAIRLINE.value(), Border.HAIRLINE.value());
                }
            }
        }
        drawFocus(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        IText trigger = selected >= 0 ? items.get(selected) : PLACEHOLDER;
        TextMetrics metrics = context.textMeasurer().measure(trigger, TypeRole.LABEL, 0f);
        text(ctx, trigger, bounds().x() + (Space.XS.value() + Border.HAIRLINE.value()),
                bounds().y() + textCenterY(Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value()), metrics),
                TypeRole.LABEL, ColorRole.TEXT_PRIMARY);
    }

    static final class DropdownPopup extends OreWidget {
        private final OreDropdown owner;
        private final List<IText> items;

        private DropdownPopup(ComponentContext context, OreDropdown owner, List<IText> items) {
            super(context);
            this.owner = owner;
            this.items = items;
        }

        @Override
        public boolean pointerDown(float x, float y) {
            int index = (int) ((y - bounds().y() - Border.HAIRLINE.value()) / SizeToken.SLOT_STANDARD.value());
            owner.select(Math.max(0, Math.min(items.size() - 1, index)));
            owner.setOpen(false);
            return true;
        }

        void layoutPopup(Rect2f viewport) {
            owner.positionPopup();
            ViewportClamp.clampPopup(layoutNode().frame(), viewport);
            syncFrames();
        }

        void overlayClosed() {
            owner.open = false;
        }

        @Override
        boolean pointerDownOutside(float x, float y) {
            owner.setOpen(false);
            return true;
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            float x = bounds().x();
            float y = bounds().y();
            float w = bounds().width();
            float h = bounds().height();
            float line = Border.HAIRLINE.value();
            float thick = Border.THICK.value();
            FormAppearance form = context.theme().formAppearance();
            if (form == FormAppearance.ORE) {
                fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
                for (int i = 0; i < items.size(); i++) {
                    float itemY = y + line + i * SizeToken.SLOT_STANDARD.value();
                    fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, x + line, itemY, w - thick, (SizeToken.SLOT_STANDARD.value() - line));
                    if (i > 0) {
                        fill(ctx, ColorRole.BEVEL_LIGHT, x + line, itemY - line, w - thick, line);
                    }
                    if (i == owner.selected()) {
                        fill(ctx, ColorRole.ACCENT_DEFAULT, x + line, itemY, thick, (SizeToken.SLOT_STANDARD.value() - line));
                    }
                }
                fill(ctx, ColorRole.BORDER_OUTER, x, y, w, line);
                fill(ctx, ColorRole.BORDER_OUTER, x, y + h - line, w, line);
                fill(ctx, ColorRole.BORDER_OUTER, x, y + line, line, h - thick);
                fill(ctx, ColorRole.BORDER_OUTER, x + w - line, y + line, line, h - thick);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + line, y + line, w - thick, line);
            } else if (form == FormAppearance.FLAT) {
                fill(ctx, ColorRole.SURFACE_CARD, x, y, w, h);
                int sel = owner.selected();
                if (sel >= 0 && sel < items.size()) {
                    float itemY = y + line + sel * SizeToken.SLOT_STANDARD.value();
                    float itemH = SizeToken.SLOT_STANDARD.value() - line;
                    fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, x + line, itemY, w - thick, itemH);
                    fill(ctx, ColorRole.ACCENT_DEFAULT, x + line, itemY, thick, itemH);
                }
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, line);
            } else {
                fillForm(ctx, ColorRole.SURFACE_CARD, x, y, w, h, Radius.LG);
                int sel = owner.selected();
                if (sel >= 0 && sel < items.size()) {
                    float itemY = y + line + sel * SizeToken.SLOT_STANDARD.value();
                    float itemH = SizeToken.SLOT_STANDARD.value() - line;
                    fillForm(ctx, ColorRole.SURFACE_RAISED_DEFAULT, x + thick, itemY + line,
                            w - thick * 2f, itemH - thick, Radius.SM);
                    fillForm(ctx, ColorRole.ACCENT_DEFAULT, x + thick, itemY + thick,
                            thick, Math.max(thick, itemH - thick * 2f), Radius.SM);
                }
            }
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            for (int i = 0; i < items.size(); i++) {
                float itemY = bounds().y() + Border.HAIRLINE.value() + i * SizeToken.SLOT_STANDARD.value();
                TextMetrics metrics = context.textMeasurer().measure(items.get(i), TypeRole.LABEL, 0f);
                text(ctx, items.get(i), bounds().x() + Space.SM.value(), textCenterY(itemY, (SizeToken.SLOT_STANDARD.value() - Border.HAIRLINE.value()), metrics),
                        TypeRole.LABEL, i == owner.selected()
                                ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_SECONDARY);
                if (i == owner.selected()) {
                    float tickX = Math.round(bounds().right() - SizeToken.SLOT_STANDARD.value());
                    float tickY = Math.round(itemY + ((SizeToken.SLOT_STANDARD.value() - Border.HAIRLINE.value()) - Space.SM.value()) * 0.5f);
                    icon(ctx, OreIcons.CHECK, tickX, tickY, 8, ColorRole.TEXT_PRIMARY);
                }
            }
        }
    }
}