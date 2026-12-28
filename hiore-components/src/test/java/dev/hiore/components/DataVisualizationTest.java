package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataVisualizationTest {
    @Test
    void p1ControlsRenderWithEmptyAndFiniteData() {
        ComponentContext context = TestFixtures.context();
        OreRadarChart radar = new OreRadarChart(context)
                .setAxes(new IText[]{TestFixtures.text("A"), TestFixtures.text("B"), TestFixtures.text("C")})
                .setSeries(List.of(new OreRadarChart.Series(TestFixtures.text("current"),
                        new float[]{0.2f, 0.7f, 1f}, 0xFFFFFFFF, false, true)));
        OreBalanceBar balance = new OreBalanceBar(context).setValue(4f).setBaseline(-2f);
        OreRadialGauge gauge = new OreRadialGauge(context).setValue(2f);
        TestRenderContext render = new TestRenderContext();
        for (OreWidget widget : new OreWidget[]{radar, balance, gauge}) {
            widget.layoutNode().frame().set(0f, 0f, 240f, 120f);
            widget.syncFrames();
            widget.renderBackground(render);
            widget.renderForeground(render);
        }
        assertEquals(1f, balance.value());
        assertEquals(1f, gauge.value());
        assertTrue(render.primitives > 0);
    }

    private static final class TestRenderContext implements IRenderContext {
        private int primitives;
        @Override public void begin() { }
        @Override public void end() { }
        @Override public void submitPixelRect(Rect2f rect, int argb) { primitives++; }
        @Override public void submitSdfRect(Rect2f rect, int argb, float radius, float border) { primitives++; }
        @Override public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) { primitives++; }
        @Override public void submitPolygon(float[] xs, float[] ys, int count, int fillArgb, int strokeArgb, float strokeWidth) { primitives++; }
        @Override public void submitCircle(float cx, float cy, float radius, int fillArgb, int strokeArgb, float strokeWidth) { primitives++; }
        @Override public void submitArc(float cx, float cy, float radius, float startDeg, float sweepDeg, int argb, float thickness, boolean roundedCaps) { primitives++; }
        @Override public void pushClip(Rect2f rect) { }
        @Override public void popClip() { }
        @Override public void pushTransform(float translateX, float translateY, float scale) { }
        @Override public void popTransform() { }
        @Override public void pushOpacity(float alpha) { }
        @Override public void popOpacity() { }
    }
}
