package dev.hiore.components;

import dev.hiore.api.SceneSize;
import dev.hiore.components.layout.OreLayoutGroup;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.color.ColorMath;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.layout.LayoutStyle;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.Space;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ThemeSwitchTest {
    @Test
    void oneTreeRetainsFocusTextSelectionAndSliderAcrossPresets() {
        var ctx = TestFixtures.context();
        var values = new ArrayList<Float>();
        var scene = SceneBuilder.create(SceneSize.LARGE).textField("工作")
                .choiceBox(ChoiceMode.CHECKBOX_MULTI, false).slider(0.5f, values::add)
                .toggle(true).button("保存", true, () -> {}).build().instantiate(ctx);
        var viewport = new Rect2f(0, 0, 640, 480);
        scene.layout(viewport);
        var field = (OreTextField) scene.root().children().getFirst();
        var choice = (OreChoiceBox) scene.root().children().get(1);
        var slider = (OreSlider) scene.root().children().get(2);
        assertTrue(field.charTyped('室'));
        assertTrue(choice.keyPressed(KeyCodes.SPACE, 0));
        assertTrue(slider.keyPressed(KeyCodes.RIGHT, 0));
        int caret = field.caret();
        for (var theme : List.of(OreTokens.MODERN, OreTokens.SOFT, OreTokens.DARK)) {
            ctx.setTheme(theme);
            scene.update(0.016f);
            scene.layout(viewport);
            var render = new Trace();
            scene.tree().renderBackground(render);
            scene.tree().renderForeground(render);
            assertSame(field, scene.tree().focused());
            assertEquals("工作室", field.text());
            assertEquals(caret, field.caret());
            assertTrue(choice.isSelected());
            assertEquals(0.55f, slider.value());
            assertEquals(List.of(0.55f), values);
            assertEquals(theme == OreTokens.SOFT, render.rounded > 0);
            assertTrue(scene.tree().failures().isEmpty());
        }
        var incompatible = OreTokens.SOFT.derive().override(Space.MD, 99).build();
        assertThrows(IllegalArgumentException.class, () -> ctx.setTheme(incompatible));
        assertSame(OreTokens.DARK, ctx.theme());
    }

    @Test
    void springOnlyMovesDuringUpdateAndReducedMotionSettles() {
        var ctx = TestFixtures.context();
        ctx.setTheme(OreTokens.SOFT);
        var toggle = new OreToggle(ctx);
        toggle.layoutNode().frame().set(0, 0, 36, 16);
        toggle.syncFrames();
        var trace = new Trace();
        toggle.renderBackground(trace);
        float start = trace.x;
        toggle.keyPressed(KeyCodes.SPACE, 0);
        toggle.update(0.03f);
        toggle.renderBackground(trace);
        float intermediate = trace.x;
        assertTrue(intermediate > start && intermediate < start + 13);
        toggle.renderBackground(trace);
        assertEquals(intermediate, trace.x);
        ctx.setTheme(OreTokens.SOFT.derive().reducedMotion(true).build());
        toggle.update(0);
        toggle.renderBackground(trace);
        assertEquals(start + 13, trace.x);
        toggle.setOn(false);
        toggle.renderBackground(trace);
        assertEquals(start, trace.x);
    }

    @Test
    void compositeControlsRespectOreModernAndSoftThemes() {
        var ctx = TestFixtures.context();
        Rect2f viewport = new Rect2f(0f, 0f, 640f, 480f);
        for (var theme : List.of(OreTokens.MODERN, OreTokens.SOFT)) {
            int text = theme.color(ColorRole.TEXT_PRIMARY);
            assertTrue(ColorMath.contrastRatio(text, theme.color(ColorRole.SURFACE_RAISED_HOVER)) >= 4.5,
                    "TEXT_PRIMARY vs SURFACE_RAISED_HOVER below WCAG AA");
            assertTrue(ColorMath.contrastRatio(text, theme.color(ColorRole.SURFACE_RAISED_PRESSED)) >= 4.5,
                    "TEXT_PRIMARY vs SURFACE_RAISED_PRESSED below WCAG AA");
        }

        OreTabs tabs = new OreTabs(ctx, Orientation.HORIZONTAL,
                List.of(new LiteralText("All"), new LiteralText("Fav"), new LiteralText("Open")));
        tabs.setSizing(OreTabs.TabSizing.EQUAL);
        tabs.layoutNode().frame().set(0f, 0f, 240f, 24f);
        tabs.syncFrames();
        tabs.select(1);

        OreToolCard enabledCard = new OreToolCard(ctx, "alpha", new LiteralText("Alpha"),
                new LiteralText("Open >"), null, true, () -> { }, () -> { });
        enabledCard.layoutNode().frame().set(0f, 0f, 220f, 56f);
        enabledCard.syncFrames();

        OreToolCard disabledCard = new OreToolCard(ctx, "zeta", new LiteralText("Zeta"),
                new LiteralText("Unavailable"), null, false, null, () -> { });
        disabledCard.layoutNode().frame().set(0f, 0f, 220f, 56f);
        disabledCard.syncFrames();

        OreLayoutGroup tallContent = new OreLayoutGroup(ctx, LayoutStyle.Direction.COLUMN);
        tallContent.style().width(200f).height(260f);
        OreScrollPane scroll = new OreScrollPane(ctx, tallContent, ScrollBarPolicy.ALWAYS);
        scroll.layoutNode().frame().set(0f, 0f, 200f, 80f);
        scroll.syncFrames();

        OreDropdown dropdown = new OreDropdown(ctx, DropdownSize.STANDARD,
                List.of(new LiteralText("One"), new LiteralText("Two"), new LiteralText("Three")));
        dropdown.select(1);
        OverlayManager overlays = new OverlayManager();
        dropdown.setOverlayManager(overlays);
        dropdown.layoutNode().frame().set(10f, 10f, 160f, 22f);
        dropdown.syncFrames();
        dropdown.setOpen(true);
        overlays.layout(viewport);

        OreModal customModal = new OreModal(ctx, new LiteralText("Title"),
                new OreLabel(ctx, new LiteralText("Body"), dev.hiore.theme.TypeRole.BODY,
                        LabelOverflow.ELLIPSIS, 160), 220f, 120f);
        customModal.setViewport(viewport);
        customModal.layoutContent();
        customModal.setOpen(true);
        customModal.update(0.5f);

        OreModal legacyModal = new OreModal(ctx, new LiteralText("Legacy"),
                new LiteralText("Message"), ModalSize.CONFIRM_SM);
        legacyModal.setViewport(viewport);
        legacyModal.setOpen(true);
        legacyModal.update(0.5f);

        for (var theme : List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT)) {
            ctx.setTheme(theme);
            int bevelColor = theme.color(ColorRole.BEVEL_LIGHT);
            boolean expectRounded = theme == OreTokens.SOFT;
            boolean expectNoBevel = theme != OreTokens.DARK;

            List<OreWidget> widgets = List.of(tabs, enabledCard, disabledCard, scroll, dropdown,
                    customModal, legacyModal);
            for (OreWidget w : widgets) {
                Trace trace = new Trace(bevelColor);
                w.renderBackground(trace);
                w.renderForeground(trace);
                assertEquals(0, trace.clipBalance, "Unbalanced pushClip/popClip in " + w.getClass().getSimpleName());
                assertEquals(0, trace.transformBalance, "Unbalanced pushTransform/popTransform in " + w.getClass().getSimpleName());
                assertEquals(0, trace.opacityBalance, "Unbalanced pushOpacity/popOpacity in " + w.getClass().getSimpleName());
                if (expectNoBevel) {
                    assertEquals(0, trace.bevelHits, "Unexpected BEVEL_LIGHT in " + w.getClass().getSimpleName() + " for " + theme.formAppearance());
                }
                if (expectRounded) {
                    assertTrue(trace.rounded > 0, "Expected rounded SDF draw in " + w.getClass().getSimpleName());
                } else {
                    assertEquals(0, trace.rounded, "Unexpected rounded SDF draw in " + w.getClass().getSimpleName());
                }
            }
            Trace popupTrace = new Trace(bevelColor);
            overlays.render(popupTrace);
            assertEquals(0, popupTrace.clipBalance);
            assertEquals(0, popupTrace.opacityBalance);
            if (expectNoBevel) {
                assertEquals(0, popupTrace.bevelHits, "Unexpected BEVEL_LIGHT in dropdown popup");
            }
            if (expectRounded) {
                assertTrue(popupTrace.rounded > 0, "Expected rounded SDF draw in dropdown popup");
            } else {
                assertEquals(0, popupTrace.rounded, "Unexpected rounded SDF draw in dropdown popup");
            }
        }
    }

    private static final class Trace extends TestRenderContext {
        private final int bevelColor;
        private float x;
        private int rounded;
        private int bevelHits;
        private int clipBalance;
        private int transformBalance;
        private int opacityBalance;

        private Trace() {
            this(0);
        }

        private Trace(int bevelColor) {
            this.bevelColor = bevelColor;
        }

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            super.submitPixelRect(rect, argb);
            if (bevelColor != 0 && argb == bevelColor) {
                bevelHits++;
            }
        }

        @Override
        public void submitSdfRect(Rect2f rect, int color, float radius, float border) {
            rounded++;
            x = rect.x();
            assertTrue(radius <= Math.min(rect.width(), rect.height()) * 0.5f);
        }

        @Override
        public void pushClip(Rect2f rect) {
            clipBalance++;
        }

        @Override
        public void popClip() {
            clipBalance--;
        }

        @Override
        public void pushTransform(float translateX, float translateY, float scale) {
            transformBalance++;
        }

        @Override
        public void popTransform() {
            transformBalance--;
        }

        @Override
        public void pushOpacity(float alpha) {
            opacityBalance++;
        }

        @Override
        public void popOpacity() {
            opacityBalance--;
        }
    }
}
