package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.core.text.TextMeasure;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;

import java.util.ArrayList;
import java.util.List;

public final class OreLabel extends OreWidget {
    private IText text;
    private final TypeRole role;
    private final LabelOverflow overflow;
    private final int maxLines;
    private final TextAlign align;
    private List<String> lines = List.of();
    private LiteralText[] display;
    private float[] widths;
    private int inkTop;
    private int inkHeight;
    private int textGeneration;
    private ColorRole colorOverride;

    public OreLabel(ComponentContext context, IText text, TypeRole role, LabelOverflow overflow,
                    int maxWidth) {
        this(context, text, role, overflow, maxWidth, 3, TextAlign.START);
    }

    public OreLabel(ComponentContext context, IText text, TypeRole role, LabelOverflow overflow,
                    int maxWidth, int maxLines, TextAlign align) {
        super(context);
        this.text = text;
        this.role = role;
        this.overflow = overflow;
        this.maxLines = maxLines;
        this.align = align;
        style().width(maxWidth).height(context.theme().type(role).lineHeight());
        refresh();
    }

    public void setText(IText text) {
        this.text = text;
        refresh();
    }

    public OreLabel setColorOverride(ColorRole colorRole) {
        this.colorOverride = colorRole;
        return this;
    }

    public List<String> lines() {
        return lines;
    }

    private void refresh() {
        textGeneration = context.textSource().generation();
        float width = style().width();
        float maxWidth = Float.isNaN(width) ? SizeToken.TOOLTIP_MAX_WIDTH.value() : width;
        TextMetrics metrics = context.textMeasurer().measure(text, role, maxWidth);
        inkTop = metrics.inkTop();
        inkHeight = metrics.inkHeight();
        List<String> measured = metrics.lines();
        List<String> next = new ArrayList<>();
        String source = role == TypeRole.DISPLAY ? context.textSource().resolve(text) : null;
        if (TextGeometry.isPrintableAscii(source)) {
            String line = overflow == LabelOverflow.CLIP
                    ? TextGeometry.clipToWidth(source, maxWidth, measure())
                    : TextGeometry.ellipsize(source, maxWidth, measure(), "...");
            next.add(line);
        } else if (measured.isEmpty()) {
            next.add("");
        } else if (overflow == LabelOverflow.WRAP) {
            if (measured.size() > maxLines && maxLines > 0) {
                for (int i = 0; i < maxLines - 1; i++) {
                    next.add(measured.get(i));
                }
                String tail = measured.get(maxLines - 1) + " " + measured.get(maxLines);
                next.add(TextGeometry.ellipsize(tail, maxWidth, measure()));
            } else {
                for (int i = 0; i < Math.min(maxLines, measured.size()); i++) {
                    next.add(measured.get(i));
                }
            }
        } else if (overflow == LabelOverflow.CLIP) {
            String clipped = TextGeometry.ellipsize(context.textSource().resolve(text), maxWidth, measure());
            if (clipped.endsWith(TextGeometry.ELLIPSIS)) {
                clipped = clipped.substring(0, clipped.length() - TextGeometry.ELLIPSIS.length());
            }
            next.add(clipped);
        } else {
            next.add(TextGeometry.ellipsize(context.textSource().resolve(text), maxWidth, measure()));
        }
        lines = List.copyOf(next);
        display = new LiteralText[lines.size()];
        widths = new float[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            display[i] = new LiteralText(lines.get(i));
            if (align != TextAlign.START || role == TypeRole.DISPLAY) {
                TextMetrics line = context.textMeasurer().measure(display[i], role, 0f);
                widths[i] = line.width();
                if (role == TypeRole.DISPLAY && i == 0) {
                    inkTop = line.inkTop();
                    inkHeight = line.inkHeight();
                }
            }
        }
        style().height(lines.size() * context.theme().type(role).lineHeight());
        markDirty();
    }

    private TextMeasure measure() {
        return value -> context.textMeasurer()
                .measure(new LiteralText(value.toString()), role, 0f).width();
    }

    @Override
    public void update(float deltaSeconds) {
        int generation = context.textSource().generation();
        if (generation != textGeneration) {
            textGeneration = generation;
            refresh();
        }
        super.update(deltaSeconds);
    }

    @Override
    public void renderForeground(IRenderContext ctx) {
        ColorRole color = colorOverride != null ? colorOverride : context.theme().type(role).color();
        float lineHeight = context.theme().type(role).lineHeight();
        float inkOffset = inkHeight > 0
                ? Math.round((lineHeight - inkHeight) * 0.5f) - inkTop : 0f;
        for (int i = 0; i < lines.size(); i++) {
            float width = widths[i];
            float x = bounds().x();
            if (align == TextAlign.CENTER) {
                x += (bounds().width() - width) * 0.5f;
            } else if (align == TextAlign.END) {
                x += bounds().width() - width;
            }
            textClipped(ctx, display[i], x,
                    bounds().y() + i * lineHeight + inkOffset, role, color, bounds());
        }
    }
}