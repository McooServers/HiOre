package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.render.OreCustomRender;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.Border;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;

public final class OreSurface extends OreWidget {
    private static final float BORDER = Border.HAIRLINE.value();
    private static final float THICK = Border.THICK.value();
    private static final float PADDING = Space.MD.value();

    private SurfaceVariant variant;
    private OreCustomRender customRender;
    private AssetKey backgroundAsset;

    public OreSurface(ComponentContext context, SurfaceVariant variant) {
        super(context);
        this.variant = variant;
        style().direction(LayoutStyle.Direction.COLUMN);
        style().padding(new Insets(PADDING, PADDING, PADDING, PADDING));
        style().gap(Space.XS.value() + Space.XXS.value());
    }

    /**
     * Registers the business escape hatch. Drawing happens in the foreground after the panel itself,
     * through the restricted {@link dev.hiore.components.render.CustomRenderContext} view.
     */
    public OreSurface setCustomRender(OreCustomRender render) {
        this.customRender = render;
        return this;
    }

    /**
     * Switches the surface variant without rebuilding the tree (used by layout templates, P27).
     */
    public OreSurface setVariant(SurfaceVariant next) {
        this.variant = next == null ? SurfaceVariant.PANEL : next;
        return this;
    }

    /**
     * Opts this surface into asset-backed rendering. When the platform reports the key as missing,
     * the surface draws a visible danger-coloured placeholder block instead of the stock fill
     * (P30-13).
     */
    public OreSurface setBackgroundAsset(AssetKey asset) {
        this.backgroundAsset = asset;
        return this;
    }

    public AssetKey backgroundAsset() {
        return backgroundAsset;
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        FormAppearance form = context.theme().formAppearance();
        if (form != FormAppearance.ORE) {
            ColorRole role = switch (variant) {
                case PANEL -> ColorRole.SURFACE_BASE;
                case CARD -> ColorRole.SURFACE_CARD;
                case TOOLBAR -> ColorRole.SURFACE_RAISED_DEFAULT;
                case WELL -> ColorRole.SURFACE_SUNKEN;
            };
            fillForm(ctx, role, x, y, w, h, form == FormAppearance.ROUNDED ? Radius.LG : Radius.NONE);
        } else {
            drawOre(ctx, x, y, w, h);
        }
        if (backgroundAsset != null && context.resourceProvider() != null
                && context.resourceProvider().isMissing(backgroundAsset)) {
            fill(ctx, ColorRole.DANGER_DEFAULT, x, y, w, h);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
        }
        super.renderBackground(ctx);
    }

    private void drawOre(IRenderContext ctx, float x, float y, float w, float h) {
        switch (variant) {
            case PANEL, CARD, TOOLBAR -> {
                fill(ctx, variant == SurfaceVariant.PANEL ? ColorRole.SURFACE_BASE : ColorRole.SURFACE_CARD,
                        x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + BORDER, y + BORDER, w - THICK, BORDER);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + BORDER, y + BORDER, BORDER, h - THICK);
                fill(ctx, ColorRole.BEVEL_DARK, x + BORDER, y + h - THICK, w - THICK, BORDER);
                fill(ctx, ColorRole.BEVEL_DARK, x + w - THICK, y + BORDER, BORDER, h - THICK);
            }
            case WELL -> {
                fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
                fill(ctx, ColorRole.WELL_SHADOW, x, y, w, THICK);
                fill(ctx, ColorRole.WELL_RIM, x, y + h - BORDER, w, BORDER);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, BORDER);
            }
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        customRender(ctx, customRender);
        super.renderForeground(ctx);
    }
}