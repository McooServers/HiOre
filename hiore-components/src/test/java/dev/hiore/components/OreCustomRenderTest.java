package dev.hiore.components;

import dev.hiore.components.platform.IRenderContext;
import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Border;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.Radius;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OreCustomRenderTest {
    @Test
    void customGeometryUsesTheSameThemeAndRadiusLimitAsTheSurface() {
        ComponentContext base = TestFixtures.context();
        ComponentContext context = new ComponentContext(OreTokens.SOFT.derive()
                .override(Radius.LG, 16).override(Border.HAIRLINE, 2).build(),
                base.textSource(), base.textMeasurer(), base.clipboard(), base.sound(),
                base.keybind(), base.time(), null);
        Rect2f pill = new Rect2f(0, 0, 128, 20);
        OreSurface surface = new OreSurface(context, SurfaceVariant.PANEL).setCustomRender(custom -> {
            custom.roundedRect(custom.bounds(), ColorRole.SURFACE_CARD, Radius.LG);
            custom.outline(custom.bounds(), ColorRole.BORDER_OUTER, Border.HAIRLINE);
            custom.roundedRect(pill, ColorRole.ACCENT_DEFAULT, Radius.PILL);
        });
        TestFixtures.fillSurface(context, surface, 128, 72);
        ComponentTree tree = new ComponentTree(surface);
        tree.layout(new Rect2f(0, 0, 128, 72));
        java.util.List<Float> submitted = new java.util.ArrayList<>();
        TestRenderContext recording = new TestRenderContext() {
            @Override
            public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
                submitted.add(radius);
            }

            @Override
            public void submitPixelRect(Rect2f rect, int argb) {
                if (rect.y() == 0) submitted.add(rect.height());
            }
        };
        tree.renderBackground(recording);
        tree.renderForeground(recording);
        assertEquals(java.util.List.of(16f, 16f, 2f, 10f), submitted);
    }

    @Test
    void escapeHatchDrawsThroughRestrictedView() {
        ComponentContext context = TestFixtures.context();
        OreSurface surface = new OreSurface(context, SurfaceVariant.PANEL);
        surface.setCustomRender(custom -> {
            Rect2f box = custom.bounds();
            custom.rect(box, ColorRole.ACCENT_DEFAULT);
            custom.roundedRect(box, ColorRole.SURFACE_CARD, Radius.SM);
            custom.outline(box, ColorRole.BORDER_OUTER, Border.HAIRLINE);
            custom.text(box, TestFixtures.text("chart"), TypeRole.CAPTION, ColorRole.TEXT_PRIMARY);
            custom.icon(box, OreIcons.CHECK, ColorRole.ICON_PRIMARY);
        });
        TestFixtures.fillSurface(context, surface, 40, 40);
        ComponentTree tree = new ComponentTree(surface);
        tree.layout(new Rect2f(0f, 0f, 40f, 40f));

        RecordingContext recording = new RecordingContext();
        tree.renderForeground(recording);

        assertTrue(recording.pixelRects > 0, "pixel primitives must be submitted");
        assertTrue(recording.sdfRects > 0, "rounded primitives must be submitted");
        assertTrue(recording.texts > 0, "text must be submitted");
    }

    private static final class RecordingContext implements IRenderContext {
        private int pixelRects;
        private int sdfRects;
        private int texts;

        @Override
        public void begin() {
        }

        @Override
        public void end() {
        }

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            pixelRects++;
        }

        @Override
        public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
            sdfRects++;
        }

        @Override
        public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            texts++;
        }

        @Override
        public void pushClip(Rect2f rect) {
        }

        @Override
        public void popClip() {
        }

        @Override
        public void pushTransform(float translateX, float translateY, float scale) {
        }

        @Override
        public void popTransform() {
        }

        @Override
        public void pushOpacity(float alpha) {
        }

        @Override
        public void popOpacity() {
        }
    }
}
