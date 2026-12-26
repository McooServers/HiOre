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
    void auxiliaryControlsRespectOreModernAndSoftThemesAndSprings() {
        var ctx = TestFixtures.context();
        Rect2f viewport = new Rect2f(0f, 0f, 640f, 480f);

        // Soft OreTextField contrast against SURFACE_SUNKEN
        int softSunken = OreTokens.SOFT.color(ColorRole.SURFACE_SUNKEN);
        assertTrue(ColorMath.contrastRatio(OreTokens.SOFT.color(ColorRole.TEXT_PRIMARY), softSunken) >= 4.5);
        assertTrue(ColorMath.contrastRatio(OreTokens.SOFT.color(ColorRole.TEXT_MUTED), softSunken) >= 4.5);

        OreToast toast = new OreToast(ctx, new LiteralText("Saved"), ToastSeverity.SUCCESS);
        toast.show(3f);
        toast.update(0.5f);
        toast.layoutNode().frame().set(10f, 10f, 200f, 36f);
        toast.syncFrames();

        OreTooltip tooltip = new OreTooltip(ctx, new LiteralText("Tip text"), TooltipPlacement.BOTTOM);
        tooltip.setShown(true);
        tooltip.update(1f);
        tooltip.layoutNode().frame().set(10f, 10f, 100f, 24f);
        tooltip.syncFrames();

        OreContextMenu menu = new OreContextMenu(ctx, List.of(
                new ContextMenuEntry(new LiteralText("Copy"), false, () -> { }),
                new ContextMenuEntry(new LiteralText("Delete"), true, () -> { })));
        OverlayManager overlays = new OverlayManager();
        menu.setOverlayManager(overlays);
        menu.open(10f, 10f);
        overlays.layout(viewport);

        OreAccordion accordion = new OreAccordion(ctx, AccordionMode.SINGLE);
        accordion.addSection(new LiteralText("General"),
                new OreLabel(ctx, new LiteralText("Content"), dev.hiore.theme.TypeRole.BODY,
                        LabelOverflow.ELLIPSIS, 120));
        accordion.setExpanded(0, true);
        accordion.layoutNode().frame().set(0f, 0f, 200f, 80f);
        accordion.syncFrames();

        OreProgressBar bar = new OreProgressBar(ctx, ProgressStyle.SEGMENTED);
        bar.setValue(0.6f);
        bar.layoutNode().frame().set(0f, 0f, 180f, 20f);
        bar.syncFrames();

        for (var theme : List.of(OreTokens.DARK, OreTokens.MODERN, OreTokens.SOFT)) {
            ctx.setTheme(theme);
            int bevelColor = theme.color(ColorRole.BEVEL_LIGHT);
            boolean expectRounded = theme == OreTokens.SOFT;
            boolean expectNoBevel = theme != OreTokens.DARK;

            for (OreWidget w : List.of(toast, tooltip, accordion, bar)) {
                Trace trace = new Trace(bevelColor);
                w.renderBackground(trace);
                w.renderForeground(trace);
                assertEquals(0, trace.clipBalance, "clipBalance in " + w.getClass().getSimpleName());
                assertEquals(0, trace.opacityBalance, "opacityBalance in " + w.getClass().getSimpleName());
                if (expectNoBevel) {
                    assertEquals(0, trace.bevelHits, "Unexpected BEVEL_LIGHT in " + w.getClass().getSimpleName());
                }
                if (expectRounded) {
                    assertTrue(trace.rounded > 0, "Expected rounded SDF in " + w.getClass().getSimpleName());
                } else {
                    assertEquals(0, trace.rounded, "Unexpected rounded SDF in " + w.getClass().getSimpleName());
                }
            }

            Trace menuTrace = new Trace(bevelColor);
            overlays.render(menuTrace);
            assertEquals(0, menuTrace.clipBalance);
            assertEquals(0, menuTrace.opacityBalance);
            if (expectNoBevel) {
                assertEquals(0, menuTrace.bevelHits, "Unexpected BEVEL_LIGHT in context menu");
            }
            if (expectRounded) {
                assertTrue(menuTrace.rounded > 0, "Expected rounded SDF in context menu");
            } else {
                assertEquals(0, menuTrace.rounded, "Unexpected rounded SDF in context menu");
            }
        }

        // Spring animation on OreSlider and OreTabs (Soft, reversible, reducedMotion settles)
        ctx.setTheme(OreTokens.SOFT);
        OreSlider slider = new OreSlider(ctx, SliderMode.CONTINUOUS);
        slider.layoutNode().frame().set(0f, 0f, 180f, 20f);
        slider.syncFrames();
        slider.setValue(0.2f);
        Trace sStart = new Trace();
        slider.renderBackground(sStart);
        float startX = sStart.x;
        slider.keyPressed(KeyCodes.RIGHT, 0);
        slider.update(0.03f);
        Trace sMid = new Trace();
        slider.renderBackground(sMid);
        assertTrue(sMid.x > startX);
        ctx.setTheme(OreTokens.SOFT.derive().reducedMotion(true).build());
        slider.update(0f);
        Trace sEnd = new Trace();
        slider.renderBackground(sEnd);
        assertTrue(sEnd.x >= sMid.x);

        ctx.setTheme(OreTokens.SOFT);
        int softAccent = OreTokens.SOFT.color(ColorRole.ACCENT_DEFAULT);
        OreTabs tabs = new OreTabs(ctx, Orientation.HORIZONTAL,
                List.of(new LiteralText("One"), new LiteralText("Two"), new LiteralText("Three")));
        tabs.layoutNode().frame().set(0f, 0f, 300f, 24f);
        tabs.syncFrames();
        tabs.update(0.016f);
        Trace tStart = new Trace(0, softAccent);
        tabs.renderBackground(tStart);
        float t0 = tStart.accentX;
        tabs.select(2);
        tabs.update(0.03f);
        Trace tMid = new Trace(0, softAccent);
        tabs.renderBackground(tMid);
        assertTrue(tMid.accentX > t0 && tMid.accentX < 200f,
                "t0=" + t0 + " tMid=" + tMid.accentX + " rounded=" + tMid.rounded);
        // Reverse mid-flight preserves momentum
        tabs.select(0);
        tabs.update(0.01f);
        Trace tRev = new Trace(0, softAccent);
        tabs.renderBackground(tRev);
        assertTrue(tRev.accentX < 200f);
        // Back to tab 2 and reducedMotion settles immediately
        tabs.select(2);
        ctx.setTheme(OreTokens.SOFT.derive().reducedMotion(true).build());
        tabs.update(0f);
        Trace tEnd = new Trace(0, softAccent);
        tabs.renderBackground(tEnd);
        assertTrue(tEnd.accentX > 200f, "tEnd=" + tEnd.accentX);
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
        private final int accentColor;
        private float x;
        private float accentX = -1f;
        private int rounded;
        private int bevelHits;
        private int clipBalance;
        private int transformBalance;
        private int opacityBalance;

        private Trace() {
            this(0, 0);
        }

        private Trace(int bevelColor) {
            this(bevelColor, 0);
        }

        private Trace(int bevelColor, int accentColor) {
            this.bevelColor = bevelColor;
            this.accentColor = accentColor;
        }

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            super.submitPixelRect(rect, argb);
            if (bevelColor != 0 && argb == bevelColor) {
                bevelHits++;
            }
            if (accentColor != 0 && argb == accentColor) {
                accentX = rect.x();
            }
        }

        @Override
        public void submitSdfRect(Rect2f rect, int color, float radius, float border) {
            rounded++;
            x = rect.x();
            if (accentColor != 0 && color == accentColor) {
                accentX = rect.x();
            }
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
