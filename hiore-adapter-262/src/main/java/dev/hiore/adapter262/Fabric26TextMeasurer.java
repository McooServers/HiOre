package dev.hiore.adapter262;

import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.ITextMeasurer;
import dev.hiore.components.platform.ITextSource;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.text.TextGeometry;
import dev.hiore.core.text.TextLayout;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.TypeRole;
import dev.hiore.theme.TypeStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class Fabric26TextMeasurer implements ITextMeasurer {
    private static final int INK_CACHE_LIMIT = 256;

    /** Match vanilla's subtitle font, including the two spaces and direction markers. */
    static final class SubtitleWidths {
        private final Map<Component, Integer> widths = new IdentityHashMap<>();
        private int generation = -1;
        private int extra;

        int measure(Font font, Component text) {
            int current = ResourcePreparation.generation();
            if (generation != current || widths.size() >= INK_CACHE_LIMIT) {
                widths.clear();
                generation = current;
                extra = font.width("<") + font.width(">") + 2 * font.width(" ");
            }
            Integer width = widths.get(text);
            if (width != null) return width;
            int measured = font.width(text) + extra;
            widths.put(text, measured);
            return measured;
        }
    }

    private final ITextSource textSource;
    private final OreTheme theme;
    private final Map<String, Ink> bodyInk = new HashMap<>();
    private final Map<String, Ink> displayInk = new HashMap<>();
    private int fontGeneration = OreFonts.generation();
    private int textGeneration;
    private int scaleCache = -1;

    public Fabric26TextMeasurer(ITextSource textSource, OreTheme theme) {
        this.textSource = textSource;
        this.theme = theme;
    }

    /**
     * Drops glyph ink caches after a language/resource reload or font switch (P30-12).
     */
    public void invalidate() {
        bodyInk.clear();
        displayInk.clear();
        fontGeneration = OreFonts.generation();
        textGeneration = textSource.generation();
        scaleCache = -1;
    }

    @Override
    public TextMetrics measure(IText text, TypeRole role, float maxWidth) {
        int font = OreFonts.generation();
        int currentScale = currentPhysScale();
        if (font != fontGeneration || textSource.generation() != textGeneration || currentScale != scaleCache) {
            fontGeneration = font;
            textGeneration = textSource.generation();
            scaleCache = currentScale;
            bodyInk.clear();
            displayInk.clear();
        }
        String resolved = textSource.resolve(text);
        TypeStyle style = theme.type(role);
        if (FontRole.useHd(role, resolved)) {
            float physScale = Math.max(1f, currentScale);
            HiOreHdFont.RunMetrics hd = HiOreHdFont.measure(resolved, role, physScale);
            if (hd != null) {
                int fullWidth = (int) Math.ceil(hd.widthLogical());
                if (!(maxWidth > 0f) || fullWidth <= maxWidth) {
                    return new TextMetrics(fullWidth, style.lineHeight(), hd.glyphHeight(),
                            hd.inkTop(), hd.inkHeight(), List.of(resolved));
                }
                TextLayout layout = new TextLayout();
                TextGeometry.wrap(resolved, maxWidth, value -> hdMeasureWidth(value, role, physScale), 64, layout);
                int widest = 0;
                for (String line : layout.lines()) {
                    widest = Math.max(widest, hdMeasureWidth(line, role, physScale));
                }
                HiOreHdFont.RunMetrics first = layout.lines().isEmpty()
                        ? hd : HiOreHdFont.measure(layout.lines().get(0), role, physScale);
                if (first == null) {
                    first = hd;
                }
                return new TextMetrics(widest, layout.size() * style.lineHeight(), first.glyphHeight(),
                        first.inkTop(), first.inkHeight(), layout.lines());
            }
        }
        try {
            boolean display = FontRole.useDisplay(role, resolved);
            Font roleFont = display ? MinecraftFonts.display() : MinecraftFonts.body();
            Ink ink = ink(roleFont, display ? displayInk : bodyInk, resolved);
            int fullWidth = roleFont.width(resolved);
            if (!(maxWidth > 0f) || fullWidth <= maxWidth) {
                return new TextMetrics(fullWidth, style.lineHeight(), roleFont.lineHeight,
                        ink.top(), ink.height(), List.of(resolved));
            }
            TextLayout layout = new TextLayout();
            TextGeometry.wrap(resolved, maxWidth, value -> roleFont.width(value.toString()), 64, layout);
            int widest = 0;
            for (String line : layout.lines()) {
                widest = Math.max(widest, roleFont.width(line));
            }
            Ink firstLine = layout.lines().isEmpty()
                    ? ink
                    : ink(roleFont, display ? displayInk : bodyInk, layout.lines().get(0));
            return new TextMetrics(widest, layout.size() * style.lineHeight(), roleFont.lineHeight,
                    firstLine.top(), firstLine.height(), layout.lines());
        } catch (IllegalStateException exception) {
            return new TextMetrics(0, style.lineHeight(), style.lineHeight(), 0, 0,
                    List.of(resolved));
        }
    }

    private static int hdMeasureWidth(CharSequence value, TypeRole role, float physScale) {
        float w = HiOreHdFont.width(value.toString(), role, physScale);
        return Float.isNaN(w) ? 0 : (int) Math.ceil(w);
    }

    private static int currentPhysScale() {
        try {
            return Math.max(1, OreGuiScale.scale());
        } catch (RuntimeException exception) {
            return 1;
        }
    }

    private static Ink ink(Font roleFont, Map<String, Ink> cache, String value) {
        Ink cached = cache.get(value);
        if (cached != null) {
            return cached;
        }
        Ink measured = measureInk(roleFont, value);
        if (cache.size() >= INK_CACHE_LIMIT) {
            cache.clear();
        }
        cache.put(value, measured);
        return measured;
    }

    private static Ink measureInk(Font roleFont, String value) {
        if (value.isEmpty()) {
            return new Ink(0, 0);
        }
        Font.PreparedText prepared = roleFont.prepareText(value, 0f, 0f, 0, false, 0);
        ScreenRectangle bounds = prepared.bounds();
        if (bounds == null || bounds.height() <= 0) {
            return new Ink(0, 0);
        }
        return new Ink(bounds.top(), bounds.height());
    }

    private record Ink(int top, int height) {
    }
}
