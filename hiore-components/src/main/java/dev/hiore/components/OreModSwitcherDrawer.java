package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;

import java.util.List;
import java.util.function.Consumer;

/**
 * MASA-style mod switcher drawer (E6). Docked to the left edge of the viewport as a modal overlay:
 * a header with a close button and a vertical list of entries (icon + label, current entry marked by
 * a left accent bar). Selecting an entry closes the drawer and reports its id.
 */
public final class OreModSwitcherDrawer extends OreWidget {
    private static final float WIDTH = 160f;
    private static final float HEADER_H = 20f;
    private static final float ROW_H = 24f;
    private static final float ICON = 12f;
    private static final float ACCENT_W = 3f;
    private static final float CLOSE_HIT = 16f;

    public record Item(String id, IText title, IconKey icon, String textureIconId, boolean current) {
    }

    private final List<Item> items;
    private final Consumer<String> onSelect;
    private final Runnable onClose;
    private final Rect2f viewport = new Rect2f();
    private final Rect2f drawerRect = new Rect2f();
    private final Rect2f closeRect = new Rect2f();
    private final Rect2f iconRect = new Rect2f();
    private boolean open;
    private boolean closeHovered;

    public OreModSwitcherDrawer(ComponentContext context, List<Item> items,
                                Consumer<String> onSelect, Runnable onClose) {
        super(context);
        this.items = List.copyOf(items);
        this.onSelect = onSelect == null ? id -> {
        } : onSelect;
        this.onClose = onClose == null ? () -> {
        } : onClose;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        boolean wasOpen = this.open;
        this.open = open;
        if (!open && wasOpen) {
            onClose.run();
        }
    }

    public void setViewport(Rect2f viewport) {
        if (viewport == null) {
            return;
        }
        this.viewport.set(viewport);
        drawerRect.set(viewport.x(), viewport.y(), WIDTH, viewport.height());
        closeRect.set(drawerRect.right() - CLOSE_HIT - 2f, drawerRect.y() + 2f, CLOSE_HIT, CLOSE_HIT);
    }

    @Override
    public boolean contains(float x, float y) {
        return open && !drawerRect.isEmpty() && drawerRect.contains(x, y);
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        return contains(x, y) ? this : null;
    }

    @Override
    boolean pointerDownOutside(float x, float y) {
        if (!open) {
            return false;
        }
        setOpen(false);
        return true;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!open) {
            return false;
        }
        if (closeRect.contains(x, y)) {
            setOpen(false);
            return true;
        }
        int index = rowAt(x, y);
        if (index >= 0) {
            Item selected = items.get(index);
            setOpen(false);
            onSelect.accept(selected.id());
            return true;
        }
        return true;
    }

    /**
     * Exclusive input handling used by {@link OverlayManager} while the drawer is open: every event
     * is consumed so it never leaks to the underlying tree; backdrop/close/row-selection close it.
     */
    boolean handleEvent(IInputEvent event) {
        if (!open) {
            return false;
        }
        switch (event.kind()) {
            case POINTER_DOWN -> {
                pointerDownEvent(event.x(), event.y());
                return true;
            }
            case POINTER_MOVE -> {
                if (drawerRect.contains(event.x(), event.y())) {
                    updateCloseHover(event.x(), event.y());
                }
                return true;
            }
            case POINTER_UP, WHEEL, KEY_DOWN, KEY_UP, CHAR_TYPED -> {
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    private void pointerDownEvent(float x, float y) {
        if (closeRect.contains(x, y)) {
            setOpen(false);
            return;
        }
        int index = rowAt(x, y);
        if (index >= 0) {
            Item selected = items.get(index);
            setOpen(false);
            onSelect.accept(selected.id());
            return;
        }
        if (!drawerRect.contains(x, y)) {
            setOpen(false);
        }
    }

    @Override
    void cancelPress() {
        closeHovered = false;
    }

    private void updateCloseHover(float x, float y) {
        closeHovered = closeRect.contains(x, y);
    }

    private int rowAt(float x, float y) {
        float rowTop = drawerRect.y() + HEADER_H;
        if (x < drawerRect.x() || x > drawerRect.right() || y < rowTop) {
            return -1;
        }
        int index = (int) ((y - rowTop) / ROW_H);
        return index >= 0 && index < items.size() ? index : -1;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (!open || drawerRect.isEmpty()) {
            return;
        }
        Rect2f vp = viewport;
        fill(ctx, ColorRole.BACKDROP, vp.x(), vp.y(), vp.width(), vp.height());
        fill(ctx, ColorRole.SURFACE_BASE, drawerRect.x(), drawerRect.y(),
                drawerRect.width(), drawerRect.height());
        fill(ctx, ColorRole.BORDER_OUTER, drawerRect.right() - 1f, drawerRect.y(), 1f,
                drawerRect.height());
        fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, drawerRect.x(), drawerRect.y(),
                drawerRect.width(), HEADER_H);
        fill(ctx, ColorRole.BORDER_OUTER, drawerRect.x(), drawerRect.y() + HEADER_H - 1f,
                drawerRect.width(), 1f);

        TextMetrics titleMetrics = context.textMeasurer()
                .measure(new LiteralText("HiOre"), TypeRole.BODY, 0f);
        float titleY = textCenterY(drawerRect.y(), HEADER_H, titleMetrics);
        text(ctx, new LiteralText("HiOre"), drawerRect.x() + 8f, titleY, TypeRole.BODY,
                ColorRole.TEXT_PRIMARY);
        ColorRole closeColor = closeHovered ? ColorRole.TEXT_PRIMARY : ColorRole.ICON_PRIMARY;
        icon(ctx, OreIcons.CLOSE, closeRect.x() + 2f, closeRect.y() + 2f, (int) ICON, closeColor);

        float rowTop = drawerRect.y() + HEADER_H;
        for (int i = 0; i < items.size(); i++) {
            float ry = rowTop + i * ROW_H;
            if (ry + ROW_H > drawerRect.bottom()) {
                break;
            }
            Item item = items.get(i);
            if (item.current()) {
                fill(ctx, ColorRole.ACCENT_DEFAULT, drawerRect.x(), ry, ACCENT_W, ROW_H);
            }
            float iconX = drawerRect.x() + 8f;
            float iconY = ry + (ROW_H - ICON) * 0.5f;
            drawRowIcon(ctx, item, iconX, iconY);
            float maxWidth = drawerRect.width() - 28f;
            TextMetrics metrics = context.textMeasurer().measure(item.title(), TypeRole.BODY, maxWidth);
            float ty = textCenterY(ry, ROW_H, metrics);
            textClipped(ctx, item.title(), drawerRect.x() + 24f, ty, TypeRole.BODY,
                    ColorRole.TEXT_PRIMARY, drawerRect);
        }
    }

    private void drawRowIcon(IRenderContext ctx, Item item, float x, float y) {
        if (item.icon() != null) {
            icon(ctx, item.icon(), x, y, (int) ICON, ColorRole.ICON_PRIMARY);
        } else if (item.textureIconId() != null) {
            iconRect.set(x, y, ICON, ICON);
            ctx.submitTexture(item.textureIconId(), iconRect, color(ColorRole.ICON_PRIMARY));
        } else {
            icon(ctx, OreIcons.DOT, x, y, (int) ICON, ColorRole.ICON_PRIMARY);
        }
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (open) {
            updateCloseHover(x, y);
        }
        return false;
    }
}