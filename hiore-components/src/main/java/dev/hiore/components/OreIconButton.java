package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.Space;
import dev.hiore.theme.SoundRole;

import java.util.Objects;

/**
 * Borderless icon action button (E5). It can draw either a built-in {@link IconKey} bitmap or an
 * external texture, is centred inside whatever bounds it is given, and expands its pointer hit area
 * so a small 12×12 icon is comfortable to click.
 */
public final class OreIconButton extends OreInteractive {
    public static final WidgetKey<OreIconButton> KEY = WidgetKey.of("icon_button");

    private IconKey iconKey;
    private String textureId;
    private final int iconSize;
    private final Runnable action;
    private final Rect2f iconRect = new Rect2f();
    private ColorRole iconColor = ColorRole.ICON_PRIMARY;
    private ColorRole hoverColor = ColorRole.TEXT_PRIMARY;
    private boolean hoverBackgroundVisible = true;
    private boolean active;
    private float hitPadding = Space.XXS.value();

    public OreIconButton(ComponentContext context, IconKey key, SizeToken size, Runnable action) {
        this(context, key, context.theme().size(size), action);
        setHitPadding(Space.XXS);
    }

    public OreIconButton(ComponentContext context, AssetKey asset, SizeToken size, Runnable action) {
        this(context, context.theme().asset(asset), context.theme().size(size), action);
        setHitPadding(Space.XXS);
    }

    public OreIconButton setTexture(AssetKey asset) {
        return setTextureId(context.theme().asset(asset));
    }

    public OreIconButton setHitPadding(Space padding) {
        return setHitPadding(context.theme().space(padding));
    }

    public OreIconButton(ComponentContext context, IconKey iconKey, int iconSize, Runnable action) {
        super(context);
        this.iconKey = Objects.requireNonNull(iconKey, "iconKey");
        this.iconSize = Math.max(1, iconSize);
        this.action = action == null ? () -> {
        } : action;
        style().width(this.iconSize).height(this.iconSize);
    }

    public OreIconButton(ComponentContext context, String textureId, int iconSize, Runnable action) {
        super(context);
        this.textureId = Objects.requireNonNull(textureId, "textureId");
        this.iconSize = Math.max(1, iconSize);
        this.action = action == null ? () -> {
        } : action;
        style().width(this.iconSize).height(this.iconSize);
    }

    public OreIconButton setIconKey(IconKey iconKey) {
        this.iconKey = iconKey;
        this.textureId = null;
        return this;
    }

    public OreIconButton setTextureId(String textureId) {
        this.textureId = textureId;
        this.iconKey = null;
        return this;
    }

    public OreIconButton setIconColor(ColorRole role) {
        this.iconColor = role == null ? ColorRole.ICON_PRIMARY : role;
        return this;
    }

    public OreIconButton setHoverColor(ColorRole role) {
        this.hoverColor = role == null ? ColorRole.TEXT_PRIMARY : role;
        return this;
    }

    public OreIconButton setHoverBackgroundVisible(boolean visible) {
        this.hoverBackgroundVisible = visible;
        return this;
    }

    public OreIconButton setActive(boolean active) {
        this.active = active;
        return this;
    }

    public boolean isActive() {
        return active;
    }

    public OreIconButton setHitPadding(float padding) {
        this.hitPadding = Math.max(0f, padding);
        return this;
    }

    @Override
    public OreWidget hitTest(float x, float y) {
        if (isQuarantined()) {
            return null;
        }
        return withinHit(x, y) ? this : null;
    }

    @Override
    public boolean contains(float x, float y) {
        return withinHit(x, y);
    }

    private boolean withinHit(float x, float y) {
        return !bounds().isEmpty()
                && x >= bounds().x() - hitPadding && x < bounds().right() + hitPadding
                && y >= bounds().y() - hitPadding && y < bounds().bottom() + hitPadding;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (bounds().isEmpty()) {
            return;
        }
        FormAppearance form = context.theme().formAppearance();
        if (active) {
            if (form == FormAppearance.ROUNDED) {
                fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height(), Radius.MD);
                fillForm(ctx, ColorRole.ACCENT_DEFAULT, bounds().x(), bounds().y(),
                        bounds().width(), Border.HAIRLINE.value(), Radius.SM);
            } else {
                fill(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height());
                outline(ctx, ColorRole.ACCENT_DEFAULT, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height(), Border.HAIRLINE.value());
            }
        } else if (state() == dev.hiore.theme.ControlState.HOVER && hoverBackgroundVisible) {
            if (form == FormAppearance.ROUNDED) {
                fillForm(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height(), Radius.MD);
            } else {
                fill(ctx, ColorRole.SURFACE_RAISED_HOVER, bounds().x(), bounds().y(),
                        bounds().width(), bounds().height());
            }
        }
        ColorRole role = active ? ColorRole.ACCENT_DEFAULT
                : state() == dev.hiore.theme.ControlState.HOVER ? hoverColor : iconColor;
        float ix = bounds().x() + (bounds().width() - iconSize) * 0.5f;
        float iy = bounds().y() + (bounds().height() - iconSize) * 0.5f;
        if (iconKey != null) {
            icon(ctx, iconKey, ix, iy, iconSize, role);
        } else if (textureId != null) {
            iconRect.set(ix, iy, iconSize, iconSize);
            ctx.submitTexture(textureId, iconRect, color(role));
        }
    }

    @Override
    protected void activate() {
        action.run();
        context.sound().play(SoundRole.CLICK, 1f, 1f);
    }
}