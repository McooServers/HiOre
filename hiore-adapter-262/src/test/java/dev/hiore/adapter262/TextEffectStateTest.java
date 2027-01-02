package dev.hiore.adapter262;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.hiore.theme.TextEffects;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextEffectStateTest {
    private static final int INK = 0xFF00FF00;
    private static final int EDGE = 0x80FF0000;
    private static final int CAST = 0x600000FF;
    private final TextEffectState.Pool pool = new TextEffectState.Pool();

    private TextEffectState run(float width, float dx, float dy, int scale, ScreenRectangle clip) {
        return pool.take(new TextEffects(EDGE, width, CAST, dx, dy), EDGE, CAST, scale, clip);
    }

    @Test
    void expandsInPhysicalPixelsThenClipsEvenWhenOnlyTheShadowIsVisible() {
        var negative = run(1.25f, -3.5f, -2.25f, 2, null);
        var r = negative.expandedBounds(10, 20, 30, 40);
        assertEquals(new ScreenRectangle(8, 18, 23, 23), r);
        assertSame(r, negative.expandedBounds(10, 20, 30, 40));
        var positive = run(1.25f, 3.5f, 2.25f, 2, null);
        assertEquals(new ScreenRectangle(9, 19, 23, 23), positive.expandedBounds(10, 20, 30, 40));
        var clip = new ScreenRectangle(31, 22, 8, 5);
        assertEquals(new ScreenRectangle(31, 22, 1, 5),
                run(0, 3.5f, 0, 2, clip).expandedBounds(10, 20, 30, 40));
        assertNull(run(0, -3.5f, 0, 2, clip).expandedBounds(10, 20, 30, 40));
        assertNull(run(4, 0, 0, 2, new ScreenRectangle(0, 0, 0, 1)).expandedBounds(0, 0, 30, 40));
        assertEquals(new ScreenRectangle(8, 18, 24, 24),
                run(4, 0, 0, 3, null).expandedBounds(10, 20, 30, 40));
    }

    @Test
    void zeroAlphaEffectsCannotExpandBounds() {
        var hidden = pool.take(new TextEffects(EDGE, 4, CAST, -100, 100), 0, 0, 2, null);
        assertEquals(new ScreenRectangle(10, 20, 20, 20), hidden.expandedBounds(10, 20, 30, 40));
    }

    @Test
    void overlappingLettersShareOneStripAndOneMeshInShadowOutlineInkOrder() {
        var gui = new GuiRenderState();
        var run = run(1.25f, -3.5f, 2.25f, 2, null);
        // Geometry-only test. Texture setup is deferred until the render thread sorts the mesh.
        run.hd(null, INK, 10, 8, 15, 18, 0, 0, .5f, .5f);
        run.hd(null, INK, 16, 8, 21, 18, .5f, .5f, 1, 1);
        run.submit(gui);
        var states = new ArrayList<GuiElementRenderState>();
        gui.forEachElement(states::add, GuiRenderState.TraverseRange.ALL);
        assertEquals(1, states.size());
        pool.begin();
        assertNotSame(run, run(1, 0, 0, 3, null));
        var mesh = new Mesh();
        states.getFirst().buildVertices(mesh);
        List<Vertex> v = mesh.vertices;
        assertEquals(24, v.size());
        assertEquals(List.of(CAST, CAST, EDGE, EDGE, INK, INK),
                List.of(v.get(0).color, v.get(4).color, v.get(8).color,
                        v.get(12).color, v.get(16).color, v.get(20).color));
        assertEquals(-1 - 128 - 64 * 256, v.getFirst().pass);
        assertEquals(7.5f, v.getFirst().x);
        assertEquals(8.5f, v.getFirst().y);
        assertEquals(1.25f, v.get(8).pass);
        assertEquals(9, v.get(8).x);
        assertEquals(15, v.get(10).x);
        assertEquals(v.get(10).x, v.get(12).x);
        assertEquals(1, v.get(8).samples);
        assertEquals(2, v.get(12).samples);
        assertEquals(22, v.get(14).x);
        assertEquals(10, v.get(16).x);
        assertEquals(21, v.get(22).x);
        pool.begin();
        assertSame(run, run(1, 0, 0, 2, null));
    }

    @Test
    void collapsedClipsAndWhitespaceProduceNoMesh() {
        var gui = new GuiRenderState();
        var run = run(1, 0, 0, 2, new ScreenRectangle(0, 0, 10, 10));
        run.submit(gui);
        run.hd(null, INK, 20, 20, 40, 40, 0, 0, 1, 1);
        run.submit(gui);
        gui.forEachElement(element -> fail("Empty run was submitted"), GuiRenderState.TraverseRange.ALL);
    }

    private record Vertex(float x, float y, int color, int samples, float pass) {}

    private static final class Mesh implements VertexConsumer {
        private final List<Vertex> vertices = new ArrayList<>();
        private float x, y;
        private int color, samples;

        @Override public VertexConsumer addVertex(float px, float py, float z) { x = px; y = py; return this; }
        @Override public VertexConsumer setColor(int argb) { color = argb; return this; }
        @Override public VertexConsumer setUv2(int n, int gray) { samples = n; return this; }
        @Override public VertexConsumer setLineWidth(float pass) {
            vertices.add(new Vertex(x, y, color, samples, pass));
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float nx, float ny, float nz) { return this; }
    }
}
