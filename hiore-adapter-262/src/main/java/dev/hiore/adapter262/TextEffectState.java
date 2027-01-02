package dev.hiore.adapter262;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.core.color.ColorMath;
import dev.hiore.theme.TextEffects;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;

import java.util.ArrayList;

/** One layout, shared atlas pages and an ordered mesh. No texture is created for a string. */
final class TextEffectState implements Font.GlyphVisitor, VertexConsumer {
    private static final int SUBPIXELS = 256;

    static final class Pool {
        private final TextGlyphTable table = new TextGlyphTable();
        private final ArrayList<TextEffectState> runs = new ArrayList<>();
        private int next;

        void begin() {
            for (int i = 0; i < next; ++i) {
                if (runs.get(i).pending != 0) return;
            }
            next = 0;
            table.begin();
        }

        TextEffectState take(TextEffects effects, int outline, int shadow, int scale, ScreenRectangle clip) {
            // A second extraction can happen before GuiRenderer consumes the first one.
            if (next == runs.size()) runs.add(new TextEffectState(table));
            var run = runs.get(next++);
            run.reset(effects, outline, shadow, scale, clip);
            return run;
        }

        void clear() {
            table.close();
            runs.clear();
            next = 0;
        }
    }

    private final TextGlyphTable table;
    private final ArrayList<Page> pages = new ArrayList<>();
    private final Matrix4f transform = new Matrix4f();
    private int pageCount, pending;
    private Page current;
    private Quad quad;
    private int corner;
    private int outline, shadow, guiScale;
    private float width, dx, dy, shadowCode, pixel;
    private ScreenRectangle clip, bounds;
    private float left, top, right, bottom;
    private Font lastFont;
    private Font.PreparedText prepared;
    private String lastText;
    private int lastX, lastY, lastColor, revision;
    private Language language;

    private TextEffectState(TextGlyphTable table) { this.table = table; }

    private void reset(TextEffects effects, int edge, int shade, int scale, ScreenRectangle scissor) {
        pageCount = 0;
        current = null;
        left = top = Float.POSITIVE_INFINITY;
        right = bottom = Float.NEGATIVE_INFINITY;
        clip = scissor;
        pixel = 1f / scale;
        guiScale = scale;
        outline = edge;
        shadow = shade;
        width = ColorMath.alpha(edge) == 0 ? 0 : effects.outlineWidthPx();
        int x = Math.round(effects.shadowDxPx() * SUBPIXELS);
        int y = Math.round(effects.shadowDyPx() * SUBPIXELS);
        dx = Math.floorDiv(x, SUBPIXELS) * pixel;
        dy = Math.floorDiv(y, SUBPIXELS) * pixel;
        // LineWidth encodes the pass. Negative values pack two positive fractional remainders.
        shadowCode = -1 - Math.floorMod(x, SUBPIXELS) - SUBPIXELS * Math.floorMod(y, SUBPIXELS);
    }

    private Page page(GpuTextureView texture, boolean gray) {
        for (int i = 0; i < pageCount; i++) {
            Page page = pages.get(i);
            if (page.texture == texture && page.gray == gray) return page;
        }
        if (pageCount == pages.size()) pages.add(new Page());
        Page page = pages.get(pageCount++);
        page.texture = texture;
        page.gray = gray;
        page.count = 0;
        return page;
    }

    void hd(GpuTextureView texture, int color, float x0, float y0, float x1, float y1,
            float u0, float v0, float u1, float v1) {
        Quad glyph = page(texture, false).take();
        glyph.set(x0, y0, x1 - x0, 0, 0, y1 - y0, u0, v0, u1, v1, color);
        include(x0, y0);
        include(x1, y1);
    }

    void vanilla(Font font, String text, int x, int y, int color, Matrix3x2fc pose) {
        // Match GuiGraphicsExtractor.text, including language order and styled glyphs.
        Language order = Language.getInstance();
        int generation = ResourcePreparation.generation();
        if (prepared == null || font != lastFont || generation != revision || order != language
                || lastX != x || lastY != y || lastColor != color || !text.equals(lastText)
                || text.indexOf('§') >= 0) {
            prepared = font.prepareText(order.getVisualOrder(FormattedText.of(text)), x, y, color, false, false, 0);
            lastFont = font;
            lastText = text;
            revision = generation;
            language = order;
            lastX = x;
            lastY = y;
            lastColor = color;
        }
        transform.identity().mul(pose);
        prepared.visit(this);
    }

    @Override
    public void acceptRenderable(TextRenderable glyph) {
        current = page(glyph.textureView(), glyph.guiPipeline() == RenderPipelines.GUI_TEXT_GRAYSCALE);
        corner = 0;
        glyph.render(transform, this, LightCoordsUtil.FULL_BRIGHT, true);
    }

    // Capture the real vanilla atlas coordinates and geometry, including bold and italic glyphs.
    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        include(x, y);
        switch (corner) {
            case 0 -> {
                quad = current.take();
                quad.x = x;
                quad.y = y;
            }
            case 1 -> {
                quad.vx = x - quad.x;
                quad.vy = y - quad.y;
            }
            case 3 -> {
                quad.ux = x - quad.x;
                quad.uy = y - quad.y;
            }
            default -> { }
        }
        corner = (corner + 1) % 4;
        return this;
    }

    @Override public VertexConsumer setUv(float u, float v) {
        if (corner == 1) {
            quad.u0 = u;
            quad.v0 = v;
        } else if (corner == 3) {
            quad.u1 = u;
            quad.v1 = v;
        }
        return this;
    }

    @Override public VertexConsumer setColor(int color) { quad.color = color; return this; }
    @Override public VertexConsumer setColor(int r, int g, int b, int a) { return setColor(ARGB.color(a, r, g, b)); }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { return this; }
    @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    @Override public VertexConsumer setLineWidth(float value) { return this; }

    private void include(float x, float y) {
        left = Math.min(left, x);
        top = Math.min(top, y);
        right = Math.max(right, x);
        bottom = Math.max(bottom, y);
    }

    ScreenRectangle expandedBounds(float x0, float y0, float x1, float y1) {
        float pad = (float) Math.ceil(width) * pixel;
        boolean cast = ColorMath.alpha(shadow) != 0;
        int fraction = (int) (-shadowCode - 1);
        float endX = dx + (fraction % SUBPIXELS == 0 ? 0 : pixel);
        float endY = dy + (fraction / SUBPIXELS == 0 ? 0 : pixel);
        bounds = HdTextRenderState.computeBounds(x0 + (cast ? Math.min(-pad, dx) : -pad),
                y0 + (cast ? Math.min(-pad, dy) : -pad), x1 + (cast ? Math.max(pad, endX) : pad),
                y1 + (cast ? Math.max(pad, endY) : pad), clip, bounds);
        return bounds;
    }

    void submit(GuiRenderState state) {
        if (pageCount == 0 || expandedBounds(left, top, right, bottom) == null) return;
        for (int i = 0; i < pageCount; i++) pages.get(i).prepare();
        if (pageCount == 1) {
            pages.getFirst().all.enqueue(state);
            return;
        }
        // Keep every page of a lower layer behind the next layer, even for mixed alphabets.
        if (ColorMath.alpha(shadow) != 0) {
            for (int i = 0; i < pageCount; i++) pages.get(i).shade.enqueue(state);
        }
        if (width > 0) {
            for (int i = 0; i < pageCount; i++) pages.get(i).edge.enqueue(state);
        }
        for (int i = 0; i < pageCount; i++) pages.get(i).ink.enqueue(state);
    }

    private final class Page {
        private final ArrayList<Quad> glyphs = new ArrayList<>();
        private final Layer all = new Layer(), shade = new Layer(), edge = new Layer(), ink = new Layer();
        private int count, first;
        private GpuTextureView texture;
        private TextureSetup setup;
        private boolean gray, hasInk;

        Quad take() {
            if (count == glyphs.size()) glyphs.add(new Quad());
            return glyphs.get(count++);
        }

        void prepare() {
            first = table.size();
            hasInk = false;
            // Vanilla normally visits in visual order. Marks and decoration quads may arrive later.
            for (int i = 0; i < count; i++) {
                Quad q = glyphs.get(i);
                hasInk |= ColorMath.alpha(q.color) != 0;
                q.measure();
                int j = i;
                while (j > 0 && glyphs.get(j - 1).left > q.left) {
                    glyphs.set(j, glyphs.get(j - 1));
                    --j;
                }
                glyphs.set(j, q);
            }
            for (int i = 0; i < count; ++i) table.append(glyphs.get(i), guiScale);
        }

        private final class Layer implements GuiElementRenderState {
            void enqueue(GuiRenderState state) {
                if (count == 0 || (this == ink && !hasInk)) return;
                pending++;
                state.addGuiElement(this);
            }

            @Override public RenderPipeline pipeline() { return Fabric26Pipelines.TEXT_EFFECT; }
            @Override public TextureSetup textureSetup() {
                var data = table.texture();
                if (setup == null || setup.texure0() != texture || setup.texure1() != data.getTextureView()) {
                    setup = TextureSetup.doubleTexture(texture,
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
                            data.getTextureView(), data.getSampler());
                }
                return setup;
            }
            @Override public ScreenRectangle scissorArea() { return clip; }
            @Override public ScreenRectangle bounds() { return bounds; }

            @Override public void buildVertices(VertexConsumer consumer) {
                if ((this == all || this == shade) && ColorMath.alpha(shadow) != 0) {
                    mask(consumer, shadowCode, dx, dy, shadowCode == -1 ? 0 : pixel, shadow);
                }
                if ((this == all || this == edge) && width > 0) {
                    mask(consumer, width, 0, 0, (float) Math.ceil(width) * pixel, outline);
                }
                if (this == all || this == ink) {
                    for (int i = 0; i < count; i++) glyphs.get(i).foreground(consumer, gray);
                }
                pending--;
            }

            // Split at each expanded left edge. Only the glyphs touching a strip are sampled,
            // and each destination pixel blends exactly once, regardless of the letter spacing.
            private void mask(VertexConsumer out, float pass, float x, float y, float pad, int tint) {
                int start = 0;
                for (int i = 0; i < count; ++i) {
                    float l = glyphs.get(i).left - pad;
                    while (start < i && glyphs.get(start).right + pad <= l) ++start;
                    float r = l, t = Float.POSITIVE_INFINITY, b = Float.NEGATIVE_INFINITY;
                    for (int j = start; j <= i; ++j) {
                        Quad q = glyphs.get(j);
                        r = Math.max(r, q.right + pad);
                        t = Math.min(t, q.top - pad);
                        b = Math.max(b, q.bottom + pad);
                    }
                    if (i + 1 < count) r = Math.min(r, glyphs.get(i + 1).left - pad);
                    if (r <= l) continue;
                    int index = first + start;
                    int n = i + 1 - start;
                    vertex(out, pass, l, t, x, y, tint, index, n);
                    vertex(out, pass, l, b, x, y, tint, index, n);
                    vertex(out, pass, r, b, x, y, tint, index, n);
                    vertex(out, pass, r, t, x, y, tint, index, n);
                }
            }

            private void vertex(VertexConsumer out, float pass, float x, float y, float offsetX, float offsetY,
                                int tint, int index, int n) {
                out.addVertex(x + offsetX, y + offsetY, 0).setColor(tint).setUv(x * guiScale, y * guiScale)
                        .setUv1(index, index >>> 16).setUv2(n, gray ? 1 : 0).setLineWidth(pass);
            }
        }
    }

    /** Origin and two edge vectors in screen GUI units, before padding. */
    static final class Quad {
        float x, y, ux, uy, vx, vy, u0, v0, u1, v1;
        float left, top, right, bottom;
        int color;

        void set(float left, float top, float ax, float ay, float bx, float by,
                 float s0, float t0, float s1, float t1, int argb) {
            x = left; y = top; ux = ax; uy = ay; vx = bx; vy = by;
            u0 = s0; v0 = t0; u1 = s1; v1 = t1; color = argb;
        }

        void measure() {
            left = x + Math.min(0, ux) + Math.min(0, vx);
            right = x + Math.max(0, ux) + Math.max(0, vx);
            top = y + Math.min(0, uy) + Math.min(0, vy);
            bottom = y + Math.max(0, uy) + Math.max(0, vy);
        }

        void foreground(VertexConsumer out, boolean gray) {
            if (ColorMath.alpha(color) == 0) return;
            vertex(out, x, y, u0, v0, gray);
            vertex(out, x + vx, y + vy, u0, v1, gray);
            vertex(out, x + ux + vx, y + uy + vy, u1, v1, gray);
            vertex(out, x + ux, y + uy, u1, v0, gray);
        }

        private void vertex(VertexConsumer out, float px, float py, float u, float v, boolean gray) {
            out.addVertex(px, py, 0).setColor(color).setUv(u, v).setUv1(0, 0)
                    .setUv2(0, gray ? 1 : 0).setLineWidth(0);
        }
    }
}
