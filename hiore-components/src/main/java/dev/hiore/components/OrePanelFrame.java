package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

public final class OrePanelFrame extends OreWidget {
    private static final float TITLE_HEIGHT = SizeToken.PANEL_TITLE_H.value();
    private static final float CLOSE_SIZE = Space.MD.value();
    private static final float BORDER = Border.HAIRLINE.value();

    private IText title;
    private OreWidget content;
    private Runnable onClose = () -> {
    };
    private boolean dragging;
    private float dragX;
    private float dragY;

    public OrePanelFrame(ComponentContext context, IText title) {
        super(context);
        this.title = title;
        style().width(SizeToken.PANEL_MIN_WIDTH.value()).height(SizeToken.TAB_WIDTH_LG.value());
    }

    public IText title() {
        return title;
    }

    public void setTitle(IText title) {
        this.title = title;
    }

    public void setOnClose(Runnable onClose) {
        this.onClose = onClose == null ? () -> {
        } : onClose;
    }

    public void setContent(OreWidget content) {
        if (this.content != null) {
            removeChild(this.content);
        }
        this.content = content;
        if (content != null) {
            addChild(content);
        }
    }

    public void open() {
        if (overlayManager() != null) {
            overlayManager().push(this, OverlayManager.Layer.POPUP);
        }
    }

    public void close() {
        if (overlayManager() != null) {
            overlayManager().remove(this);
        }
        onClose.run();
    }

    public boolean isDragging() {
        return dragging;
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!contains(x, y)) {
            return false;
        }
        if (inCloseButton(x, y)) {
            close();
            return true;
        }
        if (y < bounds().y() + TITLE_HEIGHT) {
            dragging = true;
            dragX = x - bounds().x();
            dragY = y - bounds().y();
            return true;
        }
        return true;
    }

    @Override
    public boolean pointerMove(float x, float y) {
        if (!dragging) {
            return false;
        }
        layoutNode().frame().set(x - dragX, y - dragY, bounds().width(), bounds().height());
        syncFrames();
        return true;
    }

    @Override
    void cancelPress() {
        dragging = false;
    }

    @Override
    public boolean pointerUp(float x, float y) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        return true;
    }

    @Override
    public void syncFrames() {
        super.syncFrames();
        if (content != null) {
            float pad = context.theme().space(Space.SM);
            float inset = BORDER + pad;
            content.layoutNode().frame().set(bounds().x() + inset,
                    bounds().y() + TITLE_HEIGHT + Space.XS.value(),
                    bounds().width() - inset * Border.THICK.value(),
                    bounds().height() - TITLE_HEIGHT - Space.XS.value() - inset);
            content.syncFrames();
        }
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        fill(ctx, ColorRole.SURFACE_BASE, x, y, w, h);
        outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
        fill(ctx, ColorRole.SURFACE_CARD, x + BORDER, y + BORDER, w - BORDER * Border.THICK.value(), TITLE_HEIGHT - BORDER);
        float closeX = x + w - CLOSE_SIZE - Space.XS.value();
        float closeY = y + (TITLE_HEIGHT - CLOSE_SIZE) * 0.5f;
        fill(ctx, ColorRole.ICON_MUTED, closeX + (Border.THICK.value() + Border.HAIRLINE.value()), closeY + (Border.THICK.value() + Border.HAIRLINE.value()), CLOSE_SIZE - (Space.XS.value() + Space.XXS.value()), Border.THICK.value());
        super.renderBackground(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (title != null) {
            TextMetrics metrics = context.textMeasurer().measure(title, TypeRole.LABEL, 0f);
            text(ctx, title, bounds().x() + (Space.SM.value() + Space.XXS.value()),
                    textCenterY(bounds().y() + Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), TITLE_HEIGHT - Border.THICK.value()), metrics),
                    TypeRole.LABEL, ColorRole.TEXT_PRIMARY);
        }
        super.renderForeground(ctx);
    }

    private boolean inCloseButton(float x, float y) {
        float closeX = bounds().right() - CLOSE_SIZE - Space.XS.value();
        float closeY = bounds().y() + (TITLE_HEIGHT - CLOSE_SIZE) * 0.5f;
        return x >= closeX && x < closeX + CLOSE_SIZE && y >= closeY && y < closeY + CLOSE_SIZE;
    }
}