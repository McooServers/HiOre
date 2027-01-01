package dev.hiore.components;

import dev.hiore.api.SceneSize;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.BorderKey;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.MaterialKey;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.PanelStyle;
import dev.hiore.theme.Radius;
import dev.hiore.theme.ShadowKey;
import dev.hiore.theme.SizeToken;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PanelSurfaceTest {
    private static final PanelStyle GLASS =
            new PanelStyle(Radius.LG, MaterialKey.GLASS, BorderKey.GLASS, ShadowKey.FLOATING);

    @Test
    void stablePanelAndRestrictedLayerDoNotAllocateInComponentSubmission() {
        OreSurface surface = new OreSurface(TestFixtures.context(), SurfaceVariant.PANEL)
                .setPanelStyle(GLASS).setCustomRender(view -> view.panel(view.bounds(), GLASS));
        surface.bounds().set(0f, 0f, 128f, 72f);
        Recording target = new Recording();
        for (int i = 0; i < 10000; i++) {
            surface.renderBackground(target);
            surface.renderForeground(target);
        }
        assertEquals(20000, target.panels);
        if (java.lang.management.ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled()) {
            long best = Long.MAX_VALUE;
            for (int sample = 0; sample < 5; sample++) {
                long before = bean.getCurrentThreadAllocatedBytes();
                for (int i = 0; i < 1000; i++) {
                    surface.renderBackground(target);
                    surface.renderForeground(target);
                }
                best = Math.min(best, bean.getCurrentThreadAllocatedBytes() - before);
            }
            System.out.println("Panel components bytes per 1000 frames = " + best);
            assertEquals(0, best);
        }
    }

    @Test
    void javaSceneUsesAStyledSurfaceInATransparentRoot() {
        var scene = SceneBuilder.create(SceneSize.MEDIUM)
                .surface(SurfaceVariant.CARD, SizeToken.PANEL_MIN_WIDTH, SizeToken.SCROLL_HEIGHT,
                        GLASS, SceneBuilder.column().label("Glass"))
                .build().withTransparentRoot().instantiate(TestFixtures.context());
        scene.layout(new Rect2f(0, 0, 720, 450));
        Recording recording = new Recording();
        scene.tree().renderBackground(recording);
        assertEquals(1, recording.panels);
        assertEquals(MaterialKey.GLASS, recording.material);
        assertTrue(scene.tree().failures().isEmpty());
    }

    @Test
    void oneSubmissionForAllLayersAndLiveThemeChanges() {
        ComponentContext context = TestFixtures.context();
        OreSurface surface = new OreSurface(context, SurfaceVariant.CARD).setPanelStyle(GLASS);
        surface.bounds().set(0, 0, 128, 20);
        Recording recording = new Recording();
        surface.renderBackground(recording);
        assertEquals(1, recording.panels);
        assertEquals(0, recording.rectCount());
        assertEquals(4f, recording.radius);
        assertEquals(GLASS.background(), recording.material);
        assertEquals(GLASS.border(), recording.stroke);
        assertEquals(GLASS.shadow(), recording.shadow);
        context.setTheme(OreTokens.SOFT.derive().override(Radius.LG, 16).build());
        surface.renderBackground(recording);
        assertEquals(10f, recording.radius);
        surface.setPanelStyle(new PanelStyle(null, null, BorderKey.GLASS, null));
        surface.renderBackground(recording);
        assertEquals(MaterialKey.CARD, recording.material);
        assertEquals(10f, recording.radius);
        surface.setPanelStyle(null).renderBackground(recording);
        assertEquals(3, recording.panels);
        assertEquals(1, recording.sdf);
        assertThrows(IllegalStateException.class, () ->
                surface.setPanelStyle(new PanelStyle(null, new MaterialKey("missing"), null, null)));
        assertNull(surface.panelStyle());
    }

    @Test
    void restrictedDrawingSupportsPureStrokesAndSkipsDegenerateGeometry() {
        ComponentContext context = TestFixtures.context();
        PanelStyle clear = new PanelStyle(Radius.PILL, null, BorderKey.GLASS, null);
        Rect2f empty = new Rect2f();
        OreSurface surface = new OreSurface(context, SurfaceVariant.CARD).setCustomRender(view -> {
            view.panel(view.bounds(), clear);
            view.panel(empty, GLASS);
            view.roundedOutline(view.bounds(), ColorRole.GLASS_LIGHT, Radius.PILL, Border.THICK);
            view.roundedOutline(view.bounds(), ColorRole.GLASS_LIGHT, Radius.PILL, Border.NONE);
        });
        surface.bounds().set(0, 0, 19, 100);
        Recording recording = new Recording();
        surface.renderForeground(recording);
        assertEquals(1, recording.panels);
        assertEquals(MaterialKey.NONE, recording.material);
        assertEquals(1, recording.sdf);
        assertEquals(9.5f, recording.radius);
        assertEquals(2f, recording.border);
    }

    private static final class Recording extends TestRenderContext {
        private int panels;
        private int sdf;
        private float radius;
        private float border;
        private MaterialKey material;
        private BorderKey stroke;
        private ShadowKey shadow;

        @Override
        public void submitPanel(Rect2f rect, float radius, MaterialKey material, BorderKey border, ShadowKey shadow) {
            panels++;
            this.radius = radius;
            this.material = material;
            this.stroke = border;
            this.shadow = shadow;
        }

        @Override
        public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
            sdf++;
            this.radius = radius;
            this.border = border;
        }
    }
}
