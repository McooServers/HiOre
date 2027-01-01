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

/**
 * Full-card mod/tool launcher with crisp 24×24 vector SVG icons and a separately focusable pin.
 * Supports {@link CardStyle#ROW} (legacy list card) and {@link CardStyle#TILE} (app-drawer tile).
 */
public final class OreToolCard extends OreInteractive {
    public enum CardStyle {
        ROW,
        TILE
    }

    public static final IconKey SVG_HUB_LOGO = IconKey.of("hiore:svg/hub_logo");
    public static final IconKey SVG_STAR = IconKey.of("hiore:svg/star");
    public static final IconKey SVG_STAR_FILLED = IconKey.of("hiore:svg/star_filled");
    public static final IconKey SVG_CLOSE = IconKey.of("hiore:svg/close");
    public static final IconKey SVG_THEME = IconKey.of("hiore:svg/theme");
    public static final IconKey SVG_SEARCH = IconKey.of("hiore:svg/search");
    public static final IconKey SVG_ARROW_UP_RIGHT = IconKey.of("hiore:svg/arrow_up_right");

    private static final IconKey[] GLYPHS = {
            IconKey.of("hiore:svg/mod_cube"),
            IconKey.of("hiore:svg/mod_sparkles"),
            IconKey.of("hiore:svg/mod_sliders"),
            IconKey.of("hiore:svg/mod_compass"),
            IconKey.of("hiore:svg/mod_layers"),
            IconKey.of("hiore:svg/mod_bolt"),
            IconKey.of("hiore:svg/mod_grid"),
            IconKey.of("hiore:svg/mod_crystal")
    };
    private static final ColorRole[] TINTS = {
            ColorRole.TOAST_INFO_ACCENT,
            ColorRole.ACCENT_HIGHLIGHT,
            ColorRole.TOAST_WARNING_ACCENT,
            ColorRole.DANGER_HIGHLIGHT,
            ColorRole.TOAST_SUCCESS_ACCENT,
            ColorRole.FOCUS_RING
    };

    static {
        IconRegistry.registerSvg(SVG_HUB_LOGO,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 2L21 7v10l-9 5-9-5V7z' fill='currentColor' fill-opacity='0.22'/>"
                        + "<path d='M12 2L21 7l-9 5-9-5z' fill='currentColor' fill-opacity='0.55'/>"
                        + "<path d='M12 2L21 7v10l-9 5-9-5V7zM12 12v10M12 12l9-5M12 12L3 7' fill='none'"
                        + " stroke='currentColor' stroke-width='1.8' stroke-linejoin='round' stroke-linecap='round'/>"
                        + "</svg>");
        IconRegistry.registerSvg(SVG_STAR,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 3.2l2.68 5.43 5.99.87-4.33 4.22 1.02 5.96L12 16.86l-5.36 2.82"
                        + " 1.02-5.96-4.33-4.22 5.99-.87z' fill='none' stroke='currentColor'"
                        + " stroke-width='1.9' stroke-linejoin='round' stroke-linecap='round'/></svg>");
        IconRegistry.registerSvg(SVG_STAR_FILLED,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 3.2l2.68 5.43 5.99.87-4.33 4.22 1.02 5.96L12 16.86l-5.36 2.82"
                        + " 1.02-5.96-4.33-4.22 5.99-.87z' fill='currentColor' stroke='currentColor'"
                        + " stroke-width='1.4' stroke-linejoin='round'/></svg>");
        IconRegistry.registerSvg(SVG_CLOSE,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M6 6l12 12M18 6L6 18' fill='none' stroke='currentColor'"
                        + " stroke-width='2.2' stroke-linecap='round'/></svg>");
        IconRegistry.registerSvg(SVG_THEME,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<circle cx='12' cy='12' r='8.5' fill='none' stroke='currentColor' stroke-width='1.9'/>"
                        + "<path d='M12 3.5a8.5 8.5 0 0 1 0 17z' fill='currentColor'/></svg>");
        IconRegistry.registerSvg(SVG_SEARCH,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<circle cx='11' cy='11' r='6.5' fill='none' stroke='currentColor' stroke-width='2'/>"
                        + "<line x1='16' y1='16' x2='20.5' y2='20.5' stroke='currentColor'"
                        + " stroke-width='2' stroke-linecap='round'/></svg>");
        IconRegistry.registerSvg(SVG_ARROW_UP_RIGHT,
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M7 17L17 7M9 7h8v8' fill='none' stroke='currentColor'"
                        + " stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'/></svg>");

        IconRegistry.registerSvg(GLYPHS[0],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 3l8 4.5v9L12 21l-8-4.5v-9z' fill='currentColor' fill-opacity='0.2'/>"
                        + "<path d='M12 3l8 4.5-8 4.5-8-4.5z' fill='currentColor' fill-opacity='0.45'/>"
                        + "<path d='M12 3l8 4.5v9L12 21l-8-4.5v-9zM12 12v9M12 12l8-4.5M12 12L4 7.5'"
                        + " fill='none' stroke='currentColor' stroke-width='1.8' stroke-linejoin='round'/></svg>");
        IconRegistry.registerSvg(GLYPHS[1],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 3l1.9 5.6L19.5 10.5l-5.6 1.9L12 18l-1.9-5.6L4.5 10.5l5.6-1.9z'"
                        + " fill='currentColor' fill-opacity='0.28' stroke='currentColor' stroke-width='1.7'"
                        + " stroke-linejoin='round'/>"
                        + "<circle cx='19' cy='5.5' r='1.6' fill='currentColor'/>"
                        + "<circle cx='5.5' cy='18.5' r='1.2' fill='currentColor' fill-opacity='0.7'/></svg>");
        IconRegistry.registerSvg(GLYPHS[2],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<line x1='4' y1='7' x2='20' y2='7' stroke='currentColor' stroke-width='2' stroke-linecap='round'/>"
                        + "<line x1='4' y1='12' x2='20' y2='12' stroke='currentColor' stroke-width='2' stroke-linecap='round'/>"
                        + "<line x1='4' y1='17' x2='20' y2='17' stroke='currentColor' stroke-width='2' stroke-linecap='round'/>"
                        + "<circle cx='9' cy='7' r='2.4' fill='currentColor'/>"
                        + "<circle cx='15.5' cy='12' r='2.4' fill='currentColor'/>"
                        + "<circle cx='10.5' cy='17' r='2.4' fill='currentColor'/></svg>");
        IconRegistry.registerSvg(GLYPHS[3],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<circle cx='12' cy='12' r='8.5' fill='currentColor' fill-opacity='0.18'"
                        + " stroke='currentColor' stroke-width='1.8'/>"
                        + "<polygon points='15.8,8.2 13.7,13.7 8.2,15.8 10.3,10.3' fill='currentColor'"
                        + " fill-opacity='0.75'/></svg>");
        IconRegistry.registerSvg(GLYPHS[4],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<path d='M12 4l9 5-9 5-9-5z' fill='currentColor' fill-opacity='0.35'"
                        + " stroke='currentColor' stroke-width='1.7' stroke-linejoin='round'/>"
                        + "<path d='M3 13l9 5 9-5M3 17l9 5 9-5' fill='none' stroke='currentColor'"
                        + " stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round'/></svg>");
        IconRegistry.registerSvg(GLYPHS[5],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<polygon points='13.2,2.5 5.2,13.2 11.4,13.2 10.8,21.5 18.8,10.8 12.6,10.8'"
                        + " fill='currentColor' fill-opacity='0.3' stroke='currentColor' stroke-width='1.8'"
                        + " stroke-linejoin='round'/></svg>");
        IconRegistry.registerSvg(GLYPHS[6],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<rect x='4' y='4' width='6.5' height='6.5' rx='1.6' fill='currentColor' fill-opacity='0.75'/>"
                        + "<rect x='13.5' y='4' width='6.5' height='6.5' rx='1.6' fill='currentColor' fill-opacity='0.35'"
                        + " stroke='currentColor' stroke-width='1.5'/>"
                        + "<rect x='4' y='13.5' width='6.5' height='6.5' rx='1.6' fill='currentColor' fill-opacity='0.35'"
                        + " stroke='currentColor' stroke-width='1.5'/>"
                        + "<rect x='13.5' y='13.5' width='6.5' height='6.5' rx='1.6' fill='currentColor' fill-opacity='0.75'/>"
                        + "</svg>");
        IconRegistry.registerSvg(GLYPHS[7],
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24'>"
                        + "<polygon points='12,2.5 19.5,9 16.5,21 7.5,21 4.5,9' fill='currentColor'"
                        + " fill-opacity='0.24' stroke='currentColor' stroke-width='1.8' stroke-linejoin='round'/>"
                        + "<path d='M4.5 9h15M12 2.5L9.5 9l2.5 12L14.5 9z' fill='none' stroke='currentColor'"
                        + " stroke-width='1.4' stroke-linejoin='round'/></svg>");
    }

    private final String toolId;
    private final CardStyle cardStyle;
    private final OreIconButton star;
    private final int variant;
    private final int tintVariant;
    private final Rect2f cardInner = new Rect2f();
    private final Rect2f badgeRect = new Rect2f();
    private final Rect2f iconRect = new Rect2f();
    private final OreLabel titleLabel;
    private final OreLabel detailLabel;
    private IconKey customIcon;
    private String textureIconId;
    private IText titleText;
    private IText detailText;
    private Runnable open;
    private Runnable toggle;
    private boolean pinned;

    public OreToolCard(ComponentContext context, String id, IText title, IText detail, IconKey icon,
                       boolean pinned, Runnable open, Runnable toggle) {
        this(context, id, title, detail, icon, pinned, open, toggle, CardStyle.ROW);
    }

    public OreToolCard(ComponentContext context, String id, IText title, IText detail, IconKey icon,
                       boolean pinned, Runnable open, Runnable toggle, CardStyle cardStyle) {
        super(context);
        this.toolId = id;
        this.titleText = title;
        this.detailText = detail;
        this.cardStyle = cardStyle == null ? CardStyle.ROW : cardStyle;
        this.pinned = pinned;
        this.open = open;
        this.toggle = toggle == null ? () -> { } : toggle;
        setEnabled(open != null);
        int hash = Math.floorMod(id.hashCode(), 1024);
        this.variant = hash % GLYPHS.length;
        this.tintVariant = hash % TINTS.length;
        this.customIcon = icon;

        if (this.cardStyle == CardStyle.TILE) {
            int tileW = SizeToken.HUB_TILE_WIDTH.value();
            int tileH = SizeToken.HUB_TILE_HEIGHT.value();
            int box = SizeToken.HUB_TILE_ICON_BOX.value();
            int descW = SizeToken.HUB_TILE_TEXT.value();
            int pad = Space.SM.value() + Space.XXS.value();
            int titleLeft = pad + box + Space.SM.value();
            int starBox = SizeToken.CONTROL_HEIGHT_SM.value() + Space.XXS.value();
            int starIcon = SizeToken.ICON_SM.value() + Space.XXS.value();
            int titleW = tileW - titleLeft - starBox - Space.XS.value() - Space.XXS.value();
            boolean launchable = open != null;
            style().width(tileW).height(tileH).flexShrink(0);
            titleLabel = tileLabel(title, TypeRole.HEADING, titleLeft, 13, titleW,
                    1, LabelOverflow.ELLIPSIS,
                    launchable ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_SECONDARY);
            detailLabel = tileLabel(detail, TypeRole.CAPTION, pad, 38, descW,
                    2, LabelOverflow.WRAP,
                    launchable ? ColorRole.TEXT_SECONDARY : ColorRole.TEXT_MUTED);
            star = new OreIconButton(context, pinned ? SVG_STAR_FILLED : SVG_STAR, starIcon,
                    () -> this.toggle.run())
                    .setIconColor(pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.TEXT_MUTED)
                    .setHoverColor(ColorRole.TOAST_WARNING_ACCENT).setHitPadding(Space.XXS);
            star.style().position(LayoutStyle.Position.ABSOLUTE).width(starBox).height(starBox)
                    .left(tileW - starBox - Space.XS.value() - Space.XXS.value())
                    .top(Space.SM.value() + Space.XS.value());
            addChild(star);
        } else {
            int width = SizeToken.TOOL_WIDTH.value();
            int side = SizeToken.TOOL_STAR.value();
            style().width(width).height(SizeToken.TOOL_HEIGHT.value()).flexShrink(0);
            titleLabel = rowLabel(title, TypeRole.HEADING, Space.LG.value());
            detailLabel = rowLabel(detail, TypeRole.LABEL, Space.XXL.value() + Space.XXS.value());
            star = new OreIconButton(context, pinned ? SVG_STAR_FILLED : SVG_STAR, SizeToken.ICON_LG,
                    () -> this.toggle.run())
                    .setIconColor(pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.TEXT_SECONDARY)
                    .setHoverColor(ColorRole.TOAST_WARNING_ACCENT).setHitPadding(Space.NONE);
            star.style().position(LayoutStyle.Position.ABSOLUTE).width(side).height(side)
                    .left(width - side - Space.XS.value()).top(Space.XS.value());
            addChild(star);
        }
    }

    private OreLabel rowLabel(IText text, TypeRole role, int top) {
        OreLabel label = new OreLabel(context, text, role, LabelOverflow.ELLIPSIS, SizeToken.TOOL_TITLE.value());
        label.style().position(LayoutStyle.Position.ABSOLUTE).left(Space.XXL.value() + Space.XL.value()).top(top);
        addChild(label);
        return label;
    }

    private OreLabel tileLabel(IText text, TypeRole role, int left, int top, int width,
                               int maxLines, LabelOverflow overflow, ColorRole colorOverride) {
        OreLabel label = new OreLabel(context, text, role, overflow, width, maxLines, TextAlign.START)
                .setColorOverride(colorOverride);
        label.style().position(LayoutStyle.Position.ABSOLUTE).left(left).top(top);
        addChild(label);
        return label;
    }

    public String toolId() {
        return toolId;
    }

    public CardStyle cardStyle() {
        return cardStyle;
    }

    public boolean isPinned() {
        return pinned;
    }

    public void setPinned(boolean pinned) {
        if (this.pinned == pinned) {
            return;
        }
        this.pinned = pinned;
        star.setIconKey(pinned ? SVG_STAR_FILLED : SVG_STAR);
        star.setIconColor(pinned ? ColorRole.TOAST_WARNING_ACCENT
                : cardStyle == CardStyle.TILE ? ColorRole.TEXT_MUTED : ColorRole.TEXT_SECONDARY);
        markDirty();
    }

    public OreToolCard setTextureIconId(String textureIconId) {
        this.textureIconId = (textureIconId == null || textureIconId.isBlank()) ? null : textureIconId;
        return this;
    }

    public void updateIcon(IconKey icon, String textureIconId) {
        String normalized = (textureIconId == null || textureIconId.isBlank()) ? null : textureIconId;
        if (java.util.Objects.equals(this.customIcon, icon)
                && java.util.Objects.equals(this.textureIconId, normalized)) {
            return;
        }
        this.customIcon = icon;
        this.textureIconId = normalized;
        markDirty();
    }

    /** Refresh a keyed card without replacing its labels or independent pin button. */
    public void updateContent(IText title, IText detail) {
        if (!title.equals(titleText)) {
            titleLabel.setText(title);
            titleText = title;
        }
        if (!detail.equals(detailText)) {
            detailLabel.setText(detail);
            detailText = detail;
        }
    }

    public void updateActions(Runnable open, Runnable toggle) {
        this.open = open;
        this.toggle = toggle == null ? () -> { } : toggle;
        boolean launchable = open != null;
        if (launchable == isEnabled()) {
            return;
        }
        setEnabled(launchable);
        if (cardStyle == CardStyle.TILE) {
            titleLabel.setColorOverride(launchable ? ColorRole.TEXT_PRIMARY : ColorRole.TEXT_SECONDARY);
            detailLabel.setColorOverride(launchable ? ColorRole.TEXT_SECONDARY : ColorRole.TEXT_MUTED);
        }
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
        if (open == null) {
            return;
        }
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

        if (cardStyle == CardStyle.TILE) {
            renderTile(ctx, x, y, w, h, pixel, form, fillColor, hot);
        } else {
            renderRow(ctx, x, y, w, h, pixel, form, fillColor, hot);
        }
        super.renderBackground(ctx);
        if (star.isFocused()) {
            outline(ctx, ColorRole.FOCUS_RING, star.bounds().x(), star.bounds().y(),
                    star.bounds().width(), star.bounds().height(), pixel);
        }
    }

    private void renderTile(IRenderContext ctx, float x, float y, float w, float h,
                            float pixel, FormAppearance form, int fillColor, boolean hot) {
        float box = SizeToken.HUB_TILE_ICON_BOX.value();
        int iconSize = SizeToken.HUB_TILE_ICON.value();
        float boxX = x + Space.SM.value() + Space.XXS.value();
        float boxY = y + Space.SM.value();
        boolean launchable = isEnabled();
        int accent = color(TINTS[tintVariant]);
        int arrowSize = SizeToken.ICON_SM.value() + Space.XXS.value();
        float arrowX = star.bounds().width() > 0f
                ? star.bounds().x() + (star.bounds().width() - arrowSize) * 0.5f
                : x + w - arrowSize - Space.SM.value() - Space.XXS.value();
        float arrowY = y + h - arrowSize - Space.XS.value() - Space.XXS.value() - Border.HAIRLINE.value();

        if (form == FormAppearance.ORE) {
            if (launchable) {
                ctx.submitPixelRect(bounds(), fillColor);
                outline(ctx, hot ? ColorRole.ACCENT_HIGHLIGHT
                        : pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.ACCENT_DEFAULT, x, y, w, h, pixel);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + pixel, y + pixel, w - Border.THICK.value(), pixel);
            } else {
                fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
                outline(ctx, pinned ? ColorRole.TOAST_WARNING_ACCENT : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            }
            fill(ctx, launchable ? ColorRole.SURFACE_SUNKEN : ColorRole.SURFACE_BASE, boxX, boxY, box, box);
            outline(ctx, ColorRole.BORDER_OUTER, boxX, boxY, box, box, pixel);
        } else if (form == FormAppearance.FLAT) {
            int bodyArgb = launchable
                    ? ColorMath.withAlpha(fillColor, hot ? 248 : 238)
                    : ColorMath.withAlpha(color(ColorRole.SURFACE_SUNKEN), 175);
            int borderArgb = launchable
                    ? (hot ? color(ColorRole.ACCENT_HIGHLIGHT)
                        : pinned ? ColorMath.withAlpha(color(ColorRole.TOAST_WARNING_ACCENT), 150)
                        : ColorMath.withAlpha(color(ColorRole.ACCENT_HIGHLIGHT), 120))
                    : (pinned ? ColorMath.withAlpha(color(ColorRole.TOAST_WARNING_ACCENT), 115)
                        : ColorMath.withAlpha(color(ColorRole.TEXT_PRIMARY), 24));
            ctx.submitPixelRect(bounds(), borderArgb);
            cardInner.set(x + pixel, y + pixel, w - pixel * 2f, h - pixel * 2f);
            ctx.submitPixelRect(cardInner, bodyArgb);
            int badgeRim = launchable ? ColorMath.withAlpha(accent, 96)
                    : ColorMath.withAlpha(color(ColorRole.TEXT_MUTED), 36);
            int badgeFill = launchable ? ColorMath.withAlpha(accent, 44)
                    : ColorMath.withAlpha(color(ColorRole.TEXT_MUTED), 22);
            badgeRect.set(boxX, boxY, box, box);
            ctx.submitPixelRect(badgeRect, badgeRim);
            badgeRect.set(boxX + pixel, boxY + pixel, box - pixel * 2f, box - pixel * 2f);
            ctx.submitPixelRect(badgeRect, badgeFill);
        } else {
            float r = Math.min(context.theme().radius(Radius.LG) + Border.THICK.value(), Math.min(w, h) * 0.5f);
            int bodyArgb = launchable
                    ? ColorMath.withAlpha(fillColor, hot ? 248 : 240)
                    : ColorMath.withAlpha(color(ColorRole.SURFACE_SUNKEN), 158);
            int borderArgb = launchable
                    ? (hot ? color(ColorRole.ACCENT_HIGHLIGHT)
                        : pinned ? ColorMath.withAlpha(color(ColorRole.TOAST_WARNING_ACCENT), 150)
                        : ColorMath.withAlpha(color(ColorRole.ACCENT_HIGHLIGHT), 115))
                    : (pinned ? ColorMath.withAlpha(color(ColorRole.TOAST_WARNING_ACCENT), 115)
                        : ColorMath.withAlpha(color(ColorRole.TEXT_PRIMARY), 20));
            ctx.submitSdfRect(bounds(), borderArgb, r, 0f);
            cardInner.set(x + pixel, y + pixel, w - pixel * 2f, h - pixel * 2f);
            ctx.submitSdfRect(cardInner, bodyArgb, Math.max(0f, r - pixel), 0f);
            float br = context.theme().radius(Radius.MD) + Border.THICK.value();
            int badgeRim = launchable ? ColorMath.withAlpha(accent, 96)
                    : ColorMath.withAlpha(color(ColorRole.TEXT_MUTED), 38);
            int badgeFill = launchable ? ColorMath.withAlpha(accent, 46)
                    : ColorMath.withAlpha(color(ColorRole.TEXT_MUTED), 20);
            badgeRect.set(boxX, boxY, box, box);
            ctx.submitSdfRect(badgeRect, badgeRim, br, 0f);
            badgeRect.set(boxX + pixel, boxY + pixel, box - pixel * 2f, box - pixel * 2f);
            ctx.submitSdfRect(badgeRect, badgeFill, Math.max(0f, br - pixel), 0f);
        }
        renderCardIcon(ctx, boxX + (box - iconSize) * 0.5f, boxY + (box - iconSize) * 0.5f,
                iconSize, launchable ? TINTS[tintVariant] : ColorRole.TEXT_MUTED, launchable);
        if (launchable) {
            icon(ctx, SVG_ARROW_UP_RIGHT, arrowX, arrowY, arrowSize, ColorRole.ACCENT_HIGHLIGHT);
        }
    }

    private void renderCardIcon(IRenderContext ctx, float x, float y, int size, ColorRole fallbackRole,
                                boolean launchable) {
        if (IconRegistry.isRegistered(customIcon)) {
            icon(ctx, customIcon, x, y, size, fallbackRole);
            return;
        }
        if (textureIconId != null) {
            iconRect.set(x, y, size, size);
            int tint = launchable ? -1 : ColorMath.withAlpha(-1, 160);
            ctx.submitTexture(textureIconId, iconRect, tint);
            return;
        }
        icon(ctx, GLYPHS[variant], x, y, size, fallbackRole);
    }

    private void renderRow(IRenderContext ctx, float x, float y, float w, float h,
                           float pixel, FormAppearance form, int fillColor, boolean hot) {
        float tile = Space.XXL.value();
        float left = x + Space.MD.value();
        float top = y + (h - tile) / 2;
        if (form == FormAppearance.ORE) {
            ctx.submitPixelRect(bounds(), fillColor);
            outline(ctx, hot ? ColorRole.ACCENT_HIGHLIGHT : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            fill(ctx, ColorRole.BEVEL_LIGHT, x + pixel, y + pixel, w - Border.THICK.value(), pixel);
            fill(ctx, ColorRole.SURFACE_SUNKEN, left, top, tile, tile);
            renderCardIcon(ctx, left + Space.SM.value(), top + Space.SM.value(),
                    SizeToken.ICON_LG.value(), TINTS[tintVariant], isEnabled());
            if (isEnabled()) {
                fill(ctx, ColorRole.ACCENT_HIGHLIGHT, x + pixel, y + pixel, Space.XXS.value(), h - Border.THICK.value());
            }
        } else if (form == FormAppearance.FLAT) {
            ctx.submitPixelRect(bounds(), fillColor);
            outline(ctx, hot ? ColorRole.FOCUS_RING : ColorRole.BORDER_OUTER, x, y, w, h, pixel);
            fill(ctx, ColorRole.SURFACE_SUNKEN, left, top, tile, tile);
            renderCardIcon(ctx, left + Space.SM.value(), top + Space.SM.value(),
                    SizeToken.ICON_LG.value(), TINTS[tintVariant], isEnabled());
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
            renderCardIcon(ctx, left + Space.SM.value(), top + Space.SM.value(),
                    SizeToken.ICON_LG.value(), TINTS[tintVariant], isEnabled());
            if (isEnabled()) {
                fillForm(ctx, ColorRole.ACCENT_HIGHLIGHT, x + Space.XS.value(), y + Space.SM.value(),
                        Space.XXS.value(), h - Space.SM.value() * 2f, Radius.SM);
            }
        }
    }
}
