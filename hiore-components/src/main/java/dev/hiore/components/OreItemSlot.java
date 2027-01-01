package dev.hiore.components;

import dev.hiore.components.platform.IGameObjectRenderer;
import dev.hiore.components.platform.IGameObjectRenderer.IItemHandle;
import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

public final class OreItemSlot extends OreInteractive {
    private static final float BORDER = Border.HAIRLINE.value();
    private static final float INNER_PAD = Border.HAIRLINE.value();
    private static final float ITEM_TEXTURE_SIZE = Space.LG.value();

    private final SlotStyle slotStyle;
    private final Rect2f itemRect = new Rect2f();
    private final Rect2f damageRect = new Rect2f();
    private IItemHandle item;
    private boolean empty = true;
    private int count;
    private boolean damageable;
    private int durability;
    private int durabilityMax;
    private IText countText;
    private float countWidth;
    private boolean showSingleCount;
    private ColorRole countColorRole = ColorRole.TEXT_PRIMARY;
    private boolean hasCountArgb;
    private int countArgb;

    private boolean chromeVisible = true;
    private Runnable onClick;

    public OreItemSlot setOnClick(Runnable callback) {
        onClick = callback;
        return this;
    }

    @Override
    protected void activate() {
        if (onClick != null) onClick.run();
    }

    public OreItemSlot setChromeVisible(boolean visible) {
        chromeVisible = visible;
        return this;
    }

    public boolean isChromeVisible() { return chromeVisible; }

    public OreItemSlot(ComponentContext context, SlotStyle slotStyle) {
        super(context);
        this.slotStyle = slotStyle;
        style().width(slotStyle.outer()).height(slotStyle.outer());
    }

    public SlotStyle slotStyle() {
        return slotStyle;
    }

    public IItemHandle item() {
        return item;
    }

    public void setItem(IItemHandle item) {
        this.item = item;
        refresh();
    }

    /** When true, a count of 1 is still drawn in the bottom-right corner (E4). */
    public OreItemSlot setShowSingleCount(boolean show) {
        this.showSingleCount = show;
        return this;
    }

    public boolean isShowSingleCount() {
        return showSingleCount;
    }

    /** Sets a themed count colour and clears any custom ARGB. */
    public OreItemSlot setCountColor(ColorRole role) {
        this.countColorRole = role == null ? ColorRole.TEXT_PRIMARY : role;
        this.hasCountArgb = false;
        return this;
    }

    /** Sets a custom ARGB count colour (e.g. red for missing, green for satisfied). */
    public OreItemSlot setCountArgb(int argb) {
        this.countArgb = argb;
        this.hasCountArgb = true;
        return this;
    }

    /** Restores the default count colour role and clears any custom ARGB. */
    public OreItemSlot clearCountColor() {
        this.countColorRole = ColorRole.TEXT_PRIMARY;
        this.hasCountArgb = false;
        return this;
    }

    public int count() {
        return count;
    }

    @Override
    public void update(float deltaSeconds) {
        refresh();
        super.update(deltaSeconds);
    }

    private void refresh() {
        if (item == null) {
            empty = true;
            count = 0;
            damageable = false;
            durability = 0;
            durabilityMax = 0;
            countText = null;
            countWidth = 0f;
            return;
        }
        empty = item.isEmpty();
        int nextCount = empty ? 0 : item.count();
        if (nextCount != count) {
            count = nextCount;
            countText = count > 0 ? new LiteralText(Integer.toString(count)) : null;
            countWidth = countText == null ? 0f
                    : context.textMeasurer().measure(countText, TypeRole.CAPTION, 0f).width();
        }
        damageable = !empty && item.isDamageable();
        durability = damageable ? item.durability() : 0;
        durabilityMax = damageable ? item.durabilityMax() : 0;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        if (chromeVisible) {
            fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
            fill(ctx, ColorRole.WELL_SHADOW, x, y, w, Space.XXS.value());
            fill(ctx, ColorRole.WELL_RIM, x, y + h - BORDER, w, BORDER);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
            if (state() == ControlState.HOVER) {
                fill(ctx, ColorRole.SLOT_HOVER, x + BORDER, y + BORDER, w - BORDER * Border.THICK.value(), h - BORDER * Border.THICK.value());
            }
        }
        drawItem(ctx);
        drawDamage(ctx);
        super.renderBackground(ctx);
        drawFocus(ctx);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        if (showsCount() && countText != null) {
            float lineHeight = context.theme().type(TypeRole.CAPTION).lineHeight();
            float x = bounds().right() - countWidth - INNER_PAD;
            float y = bounds().bottom() - lineHeight - INNER_PAD;
            if (hasCountArgb) {
                ctx.submitTextArgb(countText, x, y, TypeRole.CAPTION, countArgb);
            } else {
                text(ctx, countText, x, y, TypeRole.CAPTION, countColorRole);
            }
        }
        super.renderForeground(ctx);
    }

    private boolean showsCount() {
        return !empty && (showSingleCount ? count >= 1 : count > 1)
                && slotStyle != SlotStyle.OUTPUT_ONLY && slotStyle != SlotStyle.GHOST_FILTER;
    }

    private void drawItem(IRenderContext ctx) {
        if (empty || slotStyle == SlotStyle.GHOST_FILTER) {
            return;
        }
        IGameObjectRenderer renderer = context.gameObjectRenderer();
        if (renderer == null) {
            return;
        }
        float outer = Math.min(bounds().width(), bounds().height());
        float inner = Math.max(1f, outer - 2f * BORDER - 2f * INNER_PAD);
        float x = bounds().x() + (bounds().width() - inner) * 0.5f;
        float y = bounds().y() + (bounds().height() - inner) * 0.5f;
        itemRect.set(x, y, inner, inner);
        renderer.submitItem(item, itemRect, inner / ITEM_TEXTURE_SIZE);
    }

    private void drawDamage(IRenderContext ctx) {
        if (!damageable || durabilityMax <= 0 || slotStyle == SlotStyle.GHOST_FILTER) {
            return;
        }
        float ratio = Math.max(0f, Math.min(Border.HAIRLINE.value(), (float) durability / (float) durabilityMax));
        int argb = ColorMath.lerp(color(ColorRole.DANGER_DEFAULT), color(ColorRole.ACCENT_DEFAULT), ratio);
        float width = bounds().width() - BORDER * Border.THICK.value();
        damageRect.set(bounds().x() + BORDER,
                bounds().bottom() - BORDER - Space.XXS.value(),
                width * ratio, Space.XXS.value());
        ctx.submitPixelRect(damageRect, argb);
    }
}