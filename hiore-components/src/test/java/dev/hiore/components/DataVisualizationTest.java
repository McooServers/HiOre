package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.components.platform.TextMetrics;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void radarChartRendersSpokesWithPolylinesTranslucentFillDashedLoopAndAlignedLabels() {
        ComponentContext context = TestFixtures.context();
        IText[] axes = new IText[]{
                TestFixtures.text("Top"),
                TestFixtures.text("RightUp"),
                TestFixtures.text("RightDown"),
                TestFixtures.text("LeftDown"),
                TestFixtures.text("LeftUp")
        };
        int solidColor = 0xFF38BDF8;
        int dashedColor = 0xFFF59E0B;
        OreRadarChart radar = new OreRadarChart(context)
                .setLevels(3)
                .setAxes(axes)
                .setSeries(List.of(
                        new OreRadarChart.Series(TestFixtures.text("solid"),
                                new float[]{0.9f, 0.7f, 0.5f, 0.6f, 0.8f}, solidColor, false, true),
                        new OreRadarChart.Series(TestFixtures.text("dashed"),
                                new float[]{0.6f, 0.8f, 0.4f, 0.7f, 0.5f}, dashedColor, true, true)
                ));
        radar.layoutNode().frame().set(0f, 0f, 240f, 240f);
        radar.syncFrames();

        TestRenderContext render = new TestRenderContext();
        radar.renderForeground(render);

        // Spokes must NOT be drawn with axis-aligned fill rects.
        assertEquals(0, render.pixelRects);

        // 5 spokes (2-point solid polylines from center) + 1 closed dashed series polyline (6 points).
        List<PolylineCall> spokes = render.polylines.stream()
                .filter(call -> call.count == 2 && call.dashLen == 0f)
                .toList();
        assertEquals(5, spokes.size());
        for (PolylineCall spoke : spokes) {
            assertEquals(120f, spoke.xs[0], 0.01f);
            assertEquals(120f, spoke.ys[0], 0.01f);
        }

        List<PolylineCall> dashedLoops = render.polylines.stream()
                .filter(call -> call.dashLen > 0f && call.gapLen > 0f)
                .toList();
        assertEquals(1, dashedLoops.size());
        PolylineCall loop = dashedLoops.get(0);
        assertEquals(6, loop.count);
        assertEquals(dashedColor, loop.argb);
        assertEquals(loop.xs[0], loop.xs[5], 0.001f);
        assertEquals(loop.ys[0], loop.ys[5], 0.001f);

        // 3 grid polygons + 1 solid series polygon + 1 dashed series fill-only polygon.
        List<PolygonCall> filledPolygons = render.polygons.stream()
                .filter(call -> call.fillArgb != 0)
                .toList();
        assertEquals(2, filledPolygons.size());
        assertEquals(ColorMath.withAlpha(solidColor, 56), filledPolygons.get(0).fillArgb);
        assertEquals(solidColor, filledPolygons.get(0).strokeArgb);
        assertEquals(1f, filledPolygons.get(0).strokeWidth);
        assertEquals(ColorMath.withAlpha(dashedColor, 56), filledPolygons.get(1).fillArgb);
        assertEquals(0, filledPolygons.get(1).strokeArgb);
        assertEquals(0f, filledPolygons.get(1).strokeWidth);

        // Axis labels pushed outside outer radius and aligned by horizontal side.
        assertEquals(5, render.texts.size());
        float cx = 120f;
        float cy = 120f;
        float radius = 240f * 0.34f;
        TextCall topLabel = render.texts.get(0);
        TextMetrics topMetrics = context.textMeasurer().measure(axes[0], TypeRole.CAPTION, 240f);
        assertEquals(cx, topLabel.x + topMetrics.width() * 0.5f, 1f);
        assertTrue(topLabel.y + topMetrics.height() < cy - radius);

        TextCall rightLabel = render.texts.get(1);
        float rightVertexX = cx + (float) Math.cos(-Math.PI * 0.5d + Math.PI * 2d / 5d) * radius;
        assertTrue(rightLabel.x > rightVertexX);

        TextCall leftLabel = render.texts.get(4);
        TextMetrics leftMetrics = context.textMeasurer().measure(axes[4], TypeRole.CAPTION, 240f);
        float leftVertexX = cx + (float) Math.cos(-Math.PI * 0.5d + Math.PI * 2d * 4d / 5d) * radius;
        assertTrue(leftLabel.x + leftMetrics.width() < leftVertexX);
    }

    @Test
    void lineChartAreaGradientUsesSoftTopAlphaAndSameHueTransparentBottom() {
        ComponentContext context = TestFixtures.context();
        int lineColor = 0xFF38BDF8;
        OreLineChart chart = new OreLineChart(context)
                .setSeries(List.of(new OreLineChart.Series(
                        "speed", "Speed", new float[]{10f, 30f, 20f}, lineColor, 2f, false, true)));
        chart.layoutNode().frame().set(0f, 0f, 240f, 120f);
        chart.syncFrames();

        TestRenderContext render = new TestRenderContext();
        chart.renderForeground(render);

        assertEquals(1, render.areaGradients.size());
        AreaGradientCall call = render.areaGradients.get(0);
        assertEquals(ColorMath.withAlpha(lineColor, 64), call.topArgb);
        assertEquals(ColorMath.withAlpha(lineColor, 0), call.bottomArgb);
        assertFalse(call.topArgb == lineColor);
    }

    @Test
    void monotoneSamplesStayBoundedAndHoverUsesSourceIndices() {
        float[] values = {0, 2, 2, -1, 5};
        var chart = new OreLineChart(TestFixtures.context()).setMonotone(true).setSeries(List.of(
                new OreLineChart.Series("a", "A", values, 0x80FFFFFF, 2f, false, true)));
        chart.layoutNode().frame().set(0, 0, 232, 120);
        chart.syncFrames();
        var render = new TestRenderContext();
        chart.renderForeground(render);
        var path = render.polylines.getFirst();
        assertEquals(17, path.count());
        assertEquals(17, render.areaGradients.getFirst().count());
        for (int i = 0; i < 16; i++) {
            float start = path.ys()[i / 4 * 4], end = path.ys()[i / 4 * 4 + 4];
            assertTrue(path.ys()[i] >= Math.min(start, end) && path.ys()[i] <= Math.max(start, end));
        }
        chart.pointerMove(124, 60);
        assertEquals(2, chart.hoverIndex());
        org.junit.jupiter.api.Assertions.assertArrayEquals(new float[]{0, 2, 2, -1, 5}, values);
    }

    private record PolylineCall(float[] xs, float[] ys, int count, int argb, float thickness,
                                float dashLen, float gapLen) { }

    private record PolygonCall(int count, int fillArgb, int strokeArgb, float strokeWidth) { }

    private record AreaGradientCall(int count, float baselineY, int topArgb, int bottomArgb) { }

    private record TextCall(IText text, float x, float y) { }

    private static final class TestRenderContext implements IRenderContext {
        private int primitives;
        private int pixelRects;
        private final List<PolylineCall> polylines = new ArrayList<>();
        private final List<PolygonCall> polygons = new ArrayList<>();
        private final List<AreaGradientCall> areaGradients = new ArrayList<>();
        private final List<TextCall> texts = new ArrayList<>();

        @Override public void begin() { }
        @Override public void end() { }
        @Override public void submitPixelRect(Rect2f rect, int argb) { primitives++; pixelRects++; }
        @Override public void submitSdfRect(Rect2f rect, int argb, float radius, float border) { primitives++; }
        @Override public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            primitives++;
            texts.add(new TextCall(text, x, y));
        }
        @Override public void submitPolyline(float[] xs, float[] ys, int count, int argb, float thickness,
                                             float dashLen, float gapLen) {
            primitives++;
            polylines.add(new PolylineCall(Arrays.copyOf(xs, count), Arrays.copyOf(ys, count),
                    count, argb, thickness, dashLen, gapLen));
        }
        @Override public void submitAreaGradient(float[] xs, float[] ys, int count, float baselineY,
                                                 int topArgb, int bottomArgb) {
            primitives++;
            areaGradients.add(new AreaGradientCall(count, baselineY, topArgb, bottomArgb));
        }
        @Override public void submitPolygon(float[] xs, float[] ys, int count, int fillArgb, int strokeArgb,
                                            float strokeWidth) {
            primitives++;
            polygons.add(new PolygonCall(count, fillArgb, strokeArgb, strokeWidth));
        }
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
