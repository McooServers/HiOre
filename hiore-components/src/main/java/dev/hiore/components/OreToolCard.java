package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.Space;
import dev.hiore.theme.TypeRole;

/** A full-card action with a separately focusable pin, even for read-only tools. */
public final class OreToolCard extends OreInteractive {
    private static final IconKey STAR = IconKey.of("hiore:star");
    private static final IconKey PINNED = IconKey.of("hiore:pinned");
    private static final IconKey[] GLYPHS = {
            IconKey.of("hiore:gem"), IconKey.of("hiore:tiles"),
            IconKey.of("hiore:bolt"), IconKey.of("hiore:box")
    };
    private static final ColorRole[] TINTS = {ColorRole.TOAST_INFO_ACCENT, ColorRole.ACCENT_HIGHLIGHT,
            ColorRole.TOAST_WARNING_ACCENT, ColorRole.DANGER_HIGHLIGHT};
    static {
        IconRegistry.register(STAR, IconSpec.ofStrings("...##...", "...##...", "###..###", "#......#",
                ".#....#.", ".#.##.#.", ".##..##.", ".#....#."));
        IconRegistry.register(PINNED, IconSpec.ofStrings("...##...", "...##...", "########", "########",
                ".######.", ".######.", ".##..##.", ".#....#."));
        IconRegistry.register(GLYPHS[0], IconSpec.ofStrings("..####..",".##..##.","##.##.##","########",
                ".######.","..####..","...##...","........"));
        IconRegistry.register(GLYPHS[1], IconSpec.ofStrings("###..###","###..###","###..###","........",
                "........","###..###","###..###","###..###"));
        IconRegistry.register(GLYPHS[2], IconSpec.ofStrings("....##..","...##...","..###...",".######.",
                "..####..","...##...","..##....","..#....."));
        IconRegistry.register(GLYPHS[3], IconSpec.ofStrings("...##...",".##..##.","#..##..#","###..###",
                "#..##..#","#..##..#",".######.","...##..."));
    }

    private final String toolId;
    private final Runnable open;
    private final OreIconButton star;
    private final int variant;
    private final IconKey glyph;
    private final Rect2f cardInner = new Rect2f();
    private boolean pinned;

    public OreToolCard(ComponentContext context, String id, IText title, IText detail, IconKey icon,
                       boolean pinned, Runnable open, Runnable toggle) {
        super(context);
        this.toolId = id;
        this.pinned = pinned;
        this.open = open;
        setEnabled(open != null);
        variant = Math.floorMod(id.hashCode(), GLYPHS.length);
        glyph = IconRegistry.isRegistered(icon) ? icon : GLYPHS[variant];
        int width = SizeToken.TOOL_WIDTH.value();
        int side = SizeToken.TOOL_STAR.value();
        style().width(width).height(SizeToken.TOOL_HEIGHT.value()).flexShrink(0);
        label(title, TypeRole.HEADING, Space.LG.value());
        label(detail, TypeRole.LABEL, Space.XXL.value() + Space.XXS.value());
        star = new OreIconButton(context, pinned ? PINNED : STAR, SizeToken.ICON_LG, toggle)
                .setIconColor(pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.TEXT_SECONDARY)
                .setHoverColor(ColorRole.TOAST_WARNING_ACCENT).setHitPadding(Space.NONE);
        star.style().position(LayoutStyle.Position.ABSOLUTE).width(side).height(side)
                .left(width - side - Space.XS.value()).top(Space.XS.value());
        addChild(star);
    }

    private void label(IText text, TypeRole role, int top) {
        OreLabel label = new OreLabel(context, text, role, LabelOverflow.ELLIPSIS, SizeToken.TOOL_TITLE.value());
        label.style().position(LayoutStyle.Position.ABSOLUTE).left(Space.XXL.value() + Space.XL.value()).top(top);
        addChild(label);
    }

    public String toolId() {
        return toolId;
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        if (this.pinned == pinned) {
            return;
        }
        this.pinned = pinned;
        star.setIconKey(pinned ? PINNED : STAR);
        star.setIconColor(pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.TEXT_SECONDARY);
        markDirty();
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        if (!contains(x, y)) {
            return null;
        }
        return star.hitTest(x, y) == null ? this : star;
    }

    @Override
    protected void activate() {
        context.sound().play(SoundRole.CLICK, 1f, 1f);
        open.run();
    }

    private static ColorRole face(ControlState state) {
        return switch (state) {
            case HOVER, FOCUSED -> ColorRole.SURFACE_RAISED_HOVER;
            case PRESSED -> ColorRole.SURFACE_RAISED_PRESSED;
            default -> ColorRole.SURFACE_CARD;
        };
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        float pixel = Border.HAIRLINE.value();
        FormAppearance form = context.theme().formAppearance();
        int fillColor = ColorMath.lerp(color(face(transitionFrom())), color(face(state())), transition());
        boolean hot = isFocused() || state() == ControlState.HOVER;
        float tile = Space.XXL.value();
        float left = x + Space.MD.value();
        float top = y + (h - tile) / 2;
        if (form == FormAppearance.ORE) {
            ctx.submitPixelRect(bounds(), fillColor);
            outline(ctx, hot ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            fill(ctx, ColorRole.BEVEL_LIGHT, x + pixel, y + pixel, w - Border.THICK.value(), pixel);
            fill(ctx, ColorRole.SURFACE_SUNKEN, left, top, tile, tile);
            icon(ctx, glyph, left + Space.SM.value(), top + Space.SM.value(), SizeToken.ICON_LG.value(), TINTS[variant]);
            if (isEnabled()) {
                fill(ctx, ColorRole.ACCENT_HIGHLIGHT, x + pixel, y + pixel, Space.XXS.value(), h - Border.THICK.value());
            }
        } else if (form == FormAppearance.FLAT) {
            ctx.submitPixelRect(bounds(), fillColor);
            outline(ctx, hot ? ColorRole.FOCUS_RING : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            fill(ctx, ColorRole.SURFACE_SUNKEN, left, top, tile, tile);
            icon(ctx, glyph, left + Space.SM.value(), top + Space.SM.value(), SizeToken.ICON_LG.value(), TINTS[variant]);
            if (isEnabled()) {
                fill(ctx, ColorRole.ACCENT_DEFAULT, x + pixel, y + pixel, Space.XXS.value(), h - Border.THICK.value());
            }
        } else {
            float r = Math.min(context.theme().radius(Radius.LG), Math.min(w, h) * 0.5f);
            if (r >= Radius.SM.value()) {
                fillRounded(ctx, hot ? ColorRole.FOCUS_RING : ColorRole.BORDER_OUTER, x, y, w, h, r);
                cardInner.set(x + pixel, y + pixel, w - pixel * 2f, h - pixel * 2f);
                ctx.submitSdfRect(cardInner, fillColor, Math.max(0f, r - pixel), 0f);
            } else {
                ctx.submitPixelRect(bounds(), fillColor);
                outline(ctx, hot ? ColorRole.FOCUS_RING : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            }
            fillForm(ctx, ColorRole.SURFACE_SUNKEN, left, top, tile, tile, Radius.MD);
            icon(ctx, glyph, left + Space.SM.value(), top + Space.SM.value(), SizeToken.ICON_LG.value(), TINTS[variant]);
            if (isEnabled()) {
                fillForm(ctx, ColorRole.ACCENT_HIGHLIGHT, x + Space.XS.value(), y + Space.SM.value(),
                        Space.XXS.value(), h - Space.SM.value() * 2f, Radius.SM);
            }
        }
        super.renderBackground(ctx);
        if (star.isFocused()) {
            outline(ctx, ColorRole.FOCUS_RING, star.bounds().x(), star.bounds().y(),
                    star.bounds().width(), star.bounds().height(), pixel);
        }
    }
}
