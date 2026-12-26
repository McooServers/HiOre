package dev.hiore.components;

import dev.hiore.components.platform.IInputEvent;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.InputEvent;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.anim.Easings;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Motion;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/**
 * Modal dialog. The legacy text mode (title + body + {@link ModalSize}) keeps its original
 * behaviour. The custom-content mode (E3) embeds an arbitrary {@link OreWidget} routed through an
 * internal child {@link ComponentTree}, so buttons, text fields, scrollbars and other widgets inside
 * a modal work without duplicating input logic. Multiple open modals can stack; only the topmost is
 * interactive and only it is closed by {@link OverlayManager#closeTop()}.
 */
public final class OreModal extends OreWidget {
    private static final LiteralText OK = new LiteralText("OK");
    private static final float ENTER_SECONDS = Motion.SLOW.millis() / 1000f;
    private static final float HEADER_HEIGHT = 20f;
    private static final float CLOSE_ICON = 12f;
    private static final float CLOSE_HIT = 16f;
    private static final float CLOSE_INSET_RIGHT = 18f;
    private static final float CLOSE_INSET_TOP = 2f;

    private final IText title;
    private final IText body;
    private final OreWidget content;
    private final ModalSize modalSize;
    private final boolean custom;
    private final float modalWidth;
    private final float modalHeight;
    private final Rect2f viewport = new Rect2f();
    private final Rect2f modalRect = new Rect2f();
    private final Rect2f contentRect = new Rect2f();
    private final Rect2f closeRect = new Rect2f();
    private ComponentTree contentTree;
    private boolean open;
    private boolean focusLocked;
    private float age;
    private boolean showHeader = true;
    private boolean showCloseButton = true;
    private boolean closeOnBackdropClick = true;
    private boolean closeHovered;
    private Runnable onClose;

    public OreModal(ComponentContext context, IText title, IText body, ModalSize modalSize) {
        super(context);
        this.title = title;
        this.body = body;
        this.content = null;
        this.modalSize = modalSize;
        this.custom = false;
        this.modalWidth = modalSize.fullscreen() ? 0f : modalSize.width();
        this.modalHeight = modalSize.height();
        style().width(modalWidth).height(modalHeight);
    }

    public OreModal(ComponentContext context, IText title, OreWidget content, float width, float height) {
        super(context);
        if (content == null) {
            throw new NullPointerException("content");
        }
        if (width <= 0f || height <= 0f) {
            throw new IllegalArgumentException("modal width/height must be > 0");
        }
        this.title = title;
        this.body = null;
        this.content = content;
        this.modalSize = null;
        this.custom = true;
        this.modalWidth = width;
        this.modalHeight = height;
        this.contentTree = new ComponentTree(content);
        contentTree.overlayManager().restrictPopupsToViewport();
    }

    public OreWidget content() {
        return content;
    }

    public float modalWidth() {
        return modalWidth;
    }

    public float modalHeight() {
        return modalHeight;
    }

    public float headerHeight() {
        return showHeader ? HEADER_HEIGHT : 0f;
    }

    public OreModal setShowHeader(boolean show) {
        this.showHeader = show;
        return this;
    }

    public OreModal setShowCloseButton(boolean show) {
        this.showCloseButton = show;
        return this;
    }

    public OreModal setCloseOnBackdropClick(boolean close) {
        this.closeOnBackdropClick = close;
        return this;
    }

    public OreModal setOnClose(Runnable onClose) {
        this.onClose = onClose;
        return this;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        if (open && !this.open) {
            age = 0f;
        }
        boolean wasOpen = this.open;
        this.open = open;
        focusLocked = open;
        if (!open && wasOpen && onClose != null) {
            onClose.run();
        }
    }

    public boolean isFocusLocked() {
        return focusLocked;
    }

    public void setViewport(Rect2f viewport) {
        this.viewport.set(viewport);
    }

    @Override
    public void update(float deltaSeconds) {
        if (open && age < ENTER_SECONDS) {
            age = Math.min(ENTER_SECONDS, age + deltaSeconds);
        }
        if (custom && contentTree != null) {
            contentTree.update(deltaSeconds);
        }
        super.update(deltaSeconds);
    }

    private float alpha() {
        if (!open) {
            return 0f;
        }
        return Easings.ORE_ENTER.apply(Math.min(1f, age / ENTER_SECONDS));
    }

    private Rect2f area() {
        return viewport.isEmpty() ? bounds() : viewport;
    }

    private float panelHeight(Rect2f area) {
        return modalSize.fullscreen()
                ? Math.max(0f, area.height() - Space.LG.value())
                : Math.min(modalSize.height(), area.height() - Space.LG.value());
    }

    /**
     * Recomputes the custom modal rectangle from the current viewport and lays out its content tree.
     * Called by {@link OverlayManager#layout(Rect2f)} every layout pass and once when pushed.
     */
    public void layoutContent() {
        if (!custom) {
            return;
        }
        Rect2f area = area();
        float gutter = Space.MD.value();
        float w = Math.min(modalWidth, Math.max(1f, area.width() - gutter));
        float h = Math.min(modalHeight, Math.max(1f, area.height() - gutter));
        float mx = Math.round(area.x() + (area.width() - w) * 0.5f);
        float my = Math.round(area.y() + (area.height() - h) * 0.5f);
        modalRect.set(mx, my, w, h);
        float headerH = headerHeight();
        contentRect.set(mx, my + headerH, w, h - headerH);
        closeRect.set(mx + w - CLOSE_INSET_RIGHT, my + CLOSE_INSET_TOP, CLOSE_HIT, CLOSE_HIT);
        if (contentTree != null) {
            contentTree.layout(contentRect);
        }
    }

    /**
     * Routes a fully-qualified input event to this modal. Always consumes the event (a modal is
     * exclusive). Used by {@link OverlayManager} only for the topmost open modal.
     */
    boolean handleEvent(IInputEvent event) {
        if (!open) {
            return false;
        }
        if (custom && modalRect.isEmpty()) {
            layoutContent();
        }
        switch (event.kind()) {
            case POINTER_DOWN -> {
                pointerDownEvent(event);
                return true;
            }
            case POINTER_MOVE -> {
                updateCloseHover(event.x(), event.y());
                dispatchToContent(event);
                return true;
            }
            case POINTER_UP, WHEEL, KEY_DOWN, KEY_UP, CHAR_TYPED -> {
                dispatchToContent(event);
                return true;
            }
            default -> {
                return true;
            }
        }
    }

    boolean closeContentOverlay() {
        return contentTree != null && contentTree.overlayManager().closeTop();
    }

    private void dispatchToContent(IInputEvent event) {
        if (contentTree != null) {
            contentTree.dispatch(event);
        }
    }

    /**
     * POINTER_DOWN handling for {@link #handleEvent}: content hits forward the ORIGINAL event so the
     * inner tree keeps code/modifiers (fixes lost button info); close/backdrop handled here (E3).
     */
    private void pointerDownEvent(IInputEvent event) {
        if (!custom) {
            if (area().contains(event.x(), event.y())) {
                setOpen(false);
            }
            return;
        }
        if (modalRect.isEmpty()) {
            layoutContent();
        }
        if (showHeader && showCloseButton && closeRect.contains(event.x(), event.y())) {
            setOpen(false);
            return;
        }
        if (!modalRect.contains(event.x(), event.y())) {
            if (closeOnBackdropClick) {
                setOpen(false);
            }
            return;
        }
        dispatchToContent(event);
    }

    @Override
    public boolean pointerDown(float x, float y) {
        if (!open) {
            return false;
        }
        if (custom) {
            if (modalRect.isEmpty()) {
                layoutContent();
            }
            if (showHeader && showCloseButton && closeRect.contains(x, y)) {
                setOpen(false);
                return true;
            }
            if (!modalRect.contains(x, y)) {
                if (closeOnBackdropClick) {
                    setOpen(false);
                }
                return true;
            }
            dispatchToContent(new InputEvent(IInputEvent.Kind.POINTER_DOWN, x, y, 0, 0, '\0'));
            return true;
        }
        if (area().contains(x, y)) {
            setOpen(false);
            return true;
        }
        return false;
    }

    private void updateCloseHover(float x, float y) {
        if (custom) {
            if (modalRect.isEmpty()) {
                layoutContent();
            }
            closeHovered = showHeader && showCloseButton && closeRect.contains(x, y);
        }
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (!custom) {
            renderLegacyBackground(ctx);
            return;
        }
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        if (modalRect.isEmpty()) {
            return;
        }
        Rect2f area = area();
        ctx.pushOpacity(alpha);
        try {
            fill(ctx, ColorRole.BACKDROP, area.x(), area.y(), area.width(), area.height());
            FormAppearance form = context.theme().formAppearance();
            float pixel = Border.HAIRLINE.value();
            if (form == FormAppearance.ROUNDED) {
                float r = Math.min(context.theme().radius(Radius.LG),
                        Math.min(modalRect.width(), modalRect.height()) * 0.5f);
                if (r >= Radius.SM.value()) {
                    fillRounded(ctx, ColorRole.BORDER_OUTER, modalRect.x(), modalRect.y(),
                            modalRect.width(), modalRect.height(), r);
                    fillRounded(ctx, ColorRole.SURFACE_CARD, modalRect.x() + pixel, modalRect.y() + pixel,
                            modalRect.width() - pixel * 2f, modalRect.height() - pixel * 2f, Math.max(0f, r - pixel));
                } else {
                    fill(ctx, ColorRole.SURFACE_CARD, modalRect.x(), modalRect.y(),
                            modalRect.width(), modalRect.height());
                    outline(ctx, ColorRole.BORDER_OUTER, modalRect.x(), modalRect.y(),
                            modalRect.width(), modalRect.height(), pixel);
                }
                if (showHeader) {
                    float headerH = headerHeight();
                    fillForm(ctx, ColorRole.SURFACE_RAISED_DEFAULT, modalRect.x() + pixel, modalRect.y() + pixel,
                            modalRect.width() - pixel * 2f, headerH - pixel, Radius.MD);
                    fill(ctx, ColorRole.BORDER_OUTER, modalRect.x() + pixel, modalRect.y() + headerH - pixel,
                            modalRect.width() - pixel * 2f, pixel);
                }
            } else {
                fill(ctx, ColorRole.SURFACE_CARD, modalRect.x(), modalRect.y(),
                        modalRect.width(), modalRect.height());
                outline(ctx, ColorRole.BORDER_OUTER, modalRect.x(), modalRect.y(),
                        modalRect.width(), modalRect.height(), pixel);
                if (showHeader) {
                    float headerH = headerHeight();
                    fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, modalRect.x(), modalRect.y(),
                            modalRect.width(), headerH);
                    fill(ctx, ColorRole.BORDER_OUTER, modalRect.x(), modalRect.y() + headerH - pixel,
                            modalRect.width(), pixel);
                }
            }
        } finally {
            ctx.popOpacity();
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (!custom) {
            renderLegacyForeground(ctx);
            return;
        }
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        if (modalRect.isEmpty()) {
            return;
        }
        ctx.pushOpacity(alpha);
        try {
            float headerH = headerHeight();
            if (showHeader) {
                TextMetrics metrics = context.textMeasurer().measure(title, TypeRole.BODY, 0f);
                float ty = textCenterY(modalRect.y(), headerH, metrics);
                text(ctx, title, modalRect.x() + Space.SM.value(), ty, TypeRole.BODY,
                        ColorRole.TEXT_PRIMARY);
                if (showCloseButton) {
                    float cx = closeRect.x() + (CLOSE_HIT - CLOSE_ICON) * 0.5f;
                    float cy = closeRect.y() + (CLOSE_HIT - CLOSE_ICON) * 0.5f;
                    ColorRole closeColor = closeHovered ? ColorRole.TEXT_PRIMARY : ColorRole.ICON_PRIMARY;
                    icon(ctx, OreIcons.CLOSE, cx, cy, (int) CLOSE_ICON, closeColor);
                }
            }
            if (contentTree != null) {
                ctx.pushClip(contentRect);
                try {
                    contentTree.renderBackground(ctx);
                    contentTree.renderForeground(ctx);
                } finally {
                    ctx.popClip();
                }
            }
        } finally {
            ctx.popOpacity();
        }
    }

    private void renderLegacyBackground(IRenderContext ctx) {
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        Rect2f area = area();
        ctx.pushOpacity(alpha);
        try {
            fill(ctx, ColorRole.BACKDROP, area.x(), area.y(), area.width(), area.height());
            float w = modalSize.fullscreen()
                    ? area.width() - Space.LG.value() : Math.min(modalSize.width(), area.width() - Space.LG.value());
            float h = panelHeight(area);
            float x = area.x() + (area.width() - w) * 0.5f;
            float y = area.y() + (area.height() - h) * 0.5f;
            float okX = x + w - (SizeToken.MODAL_OK_W.value() + Space.SM.value() + Space.XXS.value());
            float okY = y + h - SizeToken.SLOT_LARGE.value();
            float okW = SizeToken.MODAL_OK_W.value();
            float okH = SizeToken.SLOT_STANDARD.value();
            FormAppearance form = context.theme().formAppearance();
            if (form == FormAppearance.ORE) {
                fill(ctx, ColorRole.SURFACE_BASE, x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Border.HAIRLINE.value());
                fill(ctx, ColorRole.BEVEL_LIGHT, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), w - Border.THICK.value(), Border.HAIRLINE.value());
                fill(ctx, ColorRole.BEVEL_LIGHT, x + Border.HAIRLINE.value(), y + Border.HAIRLINE.value(), Border.HAIRLINE.value(), h - Border.THICK.value());
                fill(ctx, ColorRole.BEVEL_LIGHT, x + w - Border.THICK.value(), y + Border.HAIRLINE.value(), Border.HAIRLINE.value(), h - Border.THICK.value());
                fill(ctx, ColorRole.BEVEL_DARK, x + Border.HAIRLINE.value(), y + h - Border.THICK.value(), w - Border.THICK.value(), Border.HAIRLINE.value());
                fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, okX, okY, okW, okH);
                outline(ctx, ColorRole.BORDER_OUTER, okX, okY, okW, okH, Border.HAIRLINE.value());
            } else if (form == FormAppearance.FLAT) {
                fill(ctx, ColorRole.SURFACE_BASE, x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Border.HAIRLINE.value());
                fill(ctx, ColorRole.SURFACE_RAISED_DEFAULT, okX, okY, okW, okH);
                outline(ctx, ColorRole.BORDER_OUTER, okX, okY, okW, okH, Border.HAIRLINE.value());
            } else {
                fillForm(ctx, ColorRole.SURFACE_BASE, x, y, w, h, Radius.LG);
                fillForm(ctx, ColorRole.SURFACE_RAISED_DEFAULT, okX, okY, okW, okH, Radius.LG);
            }
        } finally {
            ctx.popOpacity();
        }
    }

    private void renderLegacyForeground(IRenderContext ctx) {
        float alpha = alpha();
        if (alpha <= 0f) {
            return;
        }
        Rect2f area = area();
        ctx.pushOpacity(alpha);
        try {
            float w = modalSize.fullscreen()
                    ? area.width() - Space.LG.value() : Math.min(modalSize.width(), area.width() - Space.LG.value());
            float h = panelHeight(area);
            float modalX = area.x() + (area.width() - w) * 0.5f;
            float modalY = area.y() + (area.height() - h) * 0.5f;
            text(ctx, title, modalX + Space.MD.value(), modalY + Space.MD.value(), TypeRole.TITLE, ColorRole.TEXT_PRIMARY);
            text(ctx, body, modalX + Space.MD.value(), modalY + SizeToken.MODAL_BODY_Y.value(), TypeRole.BODY, ColorRole.TEXT_SECONDARY);
            TextMetrics okMetrics = context.textMeasurer()
                    .measure(OK, TypeRole.LABEL, 0f);
            float okX = modalX + w - (SizeToken.MODAL_OK_W.value() + Space.SM.value() + Space.XXS.value()) + (SizeToken.MODAL_OK_W.value() - okMetrics.width()) * 0.5f;
            float okY = textCenterY(modalY + h - SizeToken.SLOT_LARGE.value(), SizeToken.SLOT_STANDARD.value(), okMetrics);
            text(ctx, OK, okX, okY, TypeRole.LABEL, ColorRole.TEXT_PRIMARY);
        } finally {
            ctx.popOpacity();
        }
    }

    public ModalSize modalSize() {
        return modalSize;
    }
}