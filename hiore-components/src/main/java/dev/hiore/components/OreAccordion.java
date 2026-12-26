package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.FormAppearance;
import dev.hiore.theme.Radius;
import dev.hiore.theme.Space;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;

/**
 * Accordion container.
 *
 * <p>The accordion owns every background and border. Rows (headers and the expanded content's
 * children) only contribute foreground/decorations: the container fills each row's background with
 * a HAIRLINE inset and leaves a HAIRLINE gap between rows for the separator, so a border quad never
 * intersects a fill. This is required because MC 26.2 orders GUI elements by bounding-box
 * intersection — a border that overlaps a fill can be pushed underneath it (issues 14/15).
 *
 * <p>The expanded content's own root background/border is intentionally skipped (its area is painted
 * by this container), which removes the double frame an {@code OreSurface} content used to draw.
 * Inner descendants still render their own backgrounds, and all foregrounds render normally.
 */
public final class OreAccordion extends OreWidget {
    private final AccordionMode mode;
    private final List<Section> sections = new ArrayList<>();

    public OreAccordion(ComponentContext context, AccordionMode mode) {
        super(context);
        this.mode = mode;
        style().direction(LayoutStyle.Direction.COLUMN);
        style().gap(0f);
    }

    public int sectionCount() {
        return sections.size();
    }

    public boolean isExpanded(int index) {
        return sections.get(index).expanded;
    }

    public void toggle(int index) {
        setExpanded(index, !sections.get(index).expanded);
    }

    public void setExpanded(int index, boolean expanded) {
        Section target = sections.get(index);
        if (mode == AccordionMode.SINGLE && expanded) {
            for (int i = 0; i < sections.size(); i++) {
                if (i != index) {
                    sections.get(i).expanded = false;
                }
            }
        }
        target.expanded = expanded;
        rebuildChildren();
    }

    public OreAccordion addSection(IText title, OreWidget content) {
        Section section = new Section(title, content);
        Header header = new Header(context, title);
        int index = sections.size();
        header.onClick = () -> toggle(index);
        section.header = header;
        // Rows span the accordion width. Clearing the content's explicit width lets taffy's default
        // stretch resolve it in the SAME layout pass (issue 13).
        if (!Float.isNaN(content.style().width())) {
            content.style().width(Float.NaN);
        }
        sections.add(section);
        rebuildChildren();
        return this;
    }

    private void rebuildChildren() {
        List<OreWidget> current = new ArrayList<>(children());
        for (OreWidget child : current) {
            removeChild(child);
        }
        for (Section section : sections) {
            section.header.expanded = section.expanded;
            addChild(section.header);
            if (section.expanded) {
                addChild(section.content);
            }
        }
        markDirty();
    }

    @Override
    public void renderBackground(IRenderContext ctx) {
        if (isQuarantined()) {
            return;
        }
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();
        if (w <= 0f || h <= 0f) {
            return;
        }
        float t = Border.HAIRLINE.value();
        FormAppearance form = context.theme().formAppearance();
        List<OreWidget> rows = children();

        if (form == FormAppearance.ROUNDED) {
            fillForm(ctx, ColorRole.BORDER_OUTER, x, y, w, h, Radius.LG);
            fillForm(ctx, ColorRole.SURFACE_CARD, x + t, y + t, w - t * 2f, h - t * 2f, Radius.LG);
            for (Section section : sections) {
                Header header = section.header;
                if (header.parent() == this) {
                    try {
                        header.renderBackground(ctx);
                    } catch (Throwable throwable) {
                        header.quarantine("renderBackground", throwable);
                    }
                }
                if (section.expanded) {
                    renderInnerBackgrounds(section.content, ctx);
                }
            }
            float inset = Space.XS.value();
            for (int i = 1; i < rows.size(); i++) {
                float sy = rows.get(i).bounds().y() - t;
                if (sy > y + t && sy < y + h - t) {
                    fill(ctx, ColorRole.BORDER_OUTER, x + inset, sy, Math.max(t, w - inset * 2f), t);
                }
            }
            return;
        }

        // Row backgrounds: inset left/right by t; leave a t gap at the bottom of every row (a
        // separator, or the outer bottom edge for the last row) and a t gap at the very top (outer
        // top edge). Gaps are therefore exactly t and are filled by border quads — never by fills.
        for (int i = 0; i < rows.size(); i++) {
            OreWidget row = rows.get(i);
            float top = row.bounds().y() + (i == 0 ? t : 0f);
            float bottom = row.bounds().bottom() - t;
            float bh = bottom - top;
            if (bh > 0f) {
                fill(ctx, ColorRole.SURFACE_CARD, x + t, top, w - t * 2f, bh);
            }
            if (form == FormAppearance.ORE && row instanceof Header) {
                // Top highlight must hug whatever borders it above: the outer top edge for the first
                // row (its fill starts at +t) or the separator for later rows (fill starts at row
                // top). Anchoring the bevel to the fill top removes the stray 1px gap (issue 15).
                fill(ctx, ColorRole.BEVEL_LIGHT, x + t, top, w - t * 2f, t);
            }
        }

        // Header decoration (top highlight + focus ring) sits on the row fill.
        for (Section section : sections) {
            Header header = section.header;
            if (header.parent() == this) {
                try {
                    header.renderBackground(ctx);
                } catch (Throwable throwable) {
                    header.quarantine("renderBackground", throwable);
                }
            }
            if (section.expanded) {
                renderInnerBackgrounds(section.content, ctx);
            }
        }

        drawFrame(ctx, x, y, w, h);
    }

    /**
     * Renders the backgrounds of the content's descendants but skips the content root, whose area is
     * painted by the accordion (so an {@code OreSurface} content no longer draws a second frame).
     */
    private void renderInnerBackgrounds(OreWidget content, IRenderContext ctx) {
        for (OreWidget child : content.children()) {
            if (child.isQuarantined()) {
                continue;
            }
            try {
                child.renderBackground(ctx);
            } catch (Throwable throwable) {
                child.quarantine("renderBackground", throwable);
            }
        }
    }

    private void drawFrame(IRenderContext ctx, float x, float y, float w, float h) {
        float t = Border.HAIRLINE.value();
        fill(ctx, ColorRole.BORDER_OUTER, x, y, w, t);
        fill(ctx, ColorRole.BORDER_OUTER, x, y + h - t, w, t);
        fill(ctx, ColorRole.BORDER_OUTER, x, y, t, h);
        fill(ctx, ColorRole.BORDER_OUTER, x + w - t, y, t, h);
        List<OreWidget> rows = children();
        for (int i = 1; i < rows.size(); i++) {
            // The previous row left a t gap immediately above this row's top.
            float sy = rows.get(i).bounds().y() - t;
            if (sy > y + t && sy < y + h - t) {
                fill(ctx, ColorRole.BORDER_OUTER, x + t, sy, w - t * 2f, t);
            }
        }
    }

    private static final class Section {
        private final IText title;
        private final OreWidget content;
        private Header header;
        private boolean expanded;

        private Section(IText title, OreWidget content) {
            this.title = title;
            this.content = content;
        }
    }

    private static final class Header extends OreInteractive {
        private final IText title;
        private Runnable onClick = () -> {
        };
        private boolean expanded;

        private Header(ComponentContext context, IText title) {
            super(context);
            this.title = title;
            style().height(SizeToken.TAB_HEIGHT.value());
        }

        @Override
        protected void activate() {
            onClick.run();
        }

        @Override
        public void renderBackground(IRenderContext ctx) {
            // The top highlight is drawn by the accordion so it can anchor to the row fill top.
            drawFocus(ctx);
        }

        @Override
        public void renderForeground(IRenderContext ctx) {
            TextMetrics metrics = context.textMeasurer().measure(title, TypeRole.LABEL, 0f);
            text(ctx, title, bounds().x() + Space.SM.value(), textCenterY(bounds().y() + Border.HAIRLINE.value(), Math.max(Border.HAIRLINE.value(), bounds().height() - Border.THICK.value()), metrics),
                    TypeRole.LABEL, ColorRole.TEXT_PRIMARY);
            float cx = bounds().right() - Space.MD.value();
            float iconTop = bounds().y() + (bounds().height() - (Space.XS.value() + Space.XXS.value())) * 0.5f;
            fill(ctx, ColorRole.ICON_MUTED, cx, iconTop + Border.THICK.value(), (Space.XS.value() + Space.XXS.value()), Border.THICK.value());
            if (!expanded) {
                fill(ctx, ColorRole.ICON_MUTED, cx + Border.THICK.value(), iconTop, Border.THICK.value(), Space.XS.value() + Space.XXS.value());
            }
        }
    }
}