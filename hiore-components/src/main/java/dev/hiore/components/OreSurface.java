package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.render.OreCustomRender;
import dev.hiore.core.geom.Insets;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.AssetKey;
import dev.hiore.theme.Border;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.Space;

public final class OreSurface extends OreWidget {
    private SurfaceVariant variant;
    private PanelStyle panelStyle;
    private AssetKey backgroundAsset;

    public OreSurface(ComponentContext context, SurfaceVariant variant) {
        super(context);
        this.variant = variant;
        style().direction(LayoutStyle.Direction.COLUMN);
        style().padding(Insets.uniform(context.theme().space(Space.MD)));
        style().gap(context.theme().space(Space.XS) + context.theme().space(Space.XXS));
    }

    /**
     * Registers the business escape hatch. Drawing happens in the foreground after the panel itself,
     * through the restricted {@link dev.hiore.components.render.CustomRenderContext} view.
     */
    public OreSurface setCustomRender(OreCustomRender render) {
        configureCustomRender(render);
        return this;
    }

    /** A null style restores the stock surface, including its original bevels. */
    public OreSurface setPanelStyle(PanelStyle style) {
        if (style != null) style.validate(context.theme());
        panelStyle = style;
        return this;
    }

    public PanelStyle panelStyle() {
        return panelStyle;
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
        if (panelStyle != null) {
            panel(ctx, bounds(), panelStyle, switch (variant) {
                case PANEL -> MaterialKey.BASE;
                case CARD -> MaterialKey.CARD;
                case TOOLBAR -> MaterialKey.TOOLBAR;
                case WELL -> MaterialKey.WELL;
            });
        } else if (form != FormAppearance.ORE) {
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
        if (panelStyle == null && backgroundAsset != null && context.resourceProvider() != null
                && context.resourceProvider().isMissing(backgroundAsset)) {
            fill(ctx, ColorRole.DANGER_DEFAULT, x, y, w, h);
            outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, context.theme().border(Border.HAIRLINE));
        }
        super.renderBackground(ctx);
    }

    private void drawOre(IRenderContext ctx, float x, float y, float w, float h) {
        float edge = Math.max(0, context.theme().border(Border.HAIRLINE));
        float inset = edge + edge;
        switch (variant) {
            case PANEL, CARD, TOOLBAR -> {
                fill(ctx, variant == SurfaceVariant.PANEL ? ColorRole.SURFACE_BASE : ColorRole.SURFACE_CARD,
                        x, y, w, h);
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
                if (w <= inset || h <= inset) return;
                fill(ctx, ColorRole.BEVEL_LIGHT, x + edge, y + edge, w - inset, edge);
                fill(ctx, ColorRole.BEVEL_LIGHT, x + edge, y + edge, edge, h - inset);
                fill(ctx, ColorRole.BEVEL_DARK, x + edge, y + h - inset, w - inset, edge);
                fill(ctx, ColorRole.BEVEL_DARK, x + w - inset, y + edge, edge, h - inset);
            }
            case WELL -> {
                fill(ctx, ColorRole.SURFACE_SUNKEN, x, y, w, h);
                fill(ctx, ColorRole.WELL_SHADOW, x, y, w, Math.min(h, context.theme().border(Border.THICK)));
                fill(ctx, ColorRole.WELL_RIM, x, y + h - Math.min(edge, h), w, Math.min(edge, h));
                outline(ctx, ColorRole.BORDER_OUTER, x, y, w, h, edge);
            }
        }
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        customRender(ctx);
        super.renderForeground(ctx);
    }
}
