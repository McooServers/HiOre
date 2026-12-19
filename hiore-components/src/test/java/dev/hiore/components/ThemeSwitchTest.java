package dev.hiore.components;

import dev.hiore.api.SceneSize;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Rect2f;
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

    private static final class Trace extends TestRenderContext {
        private float x;
        private int rounded;

        @Override
        public void submitSdfRect(Rect2f rect, int color, float radius, float border) {
            rounded++;
            x = rect.x();
            assertTrue(radius <= Math.min(rect.width(), rect.height()) * 0.5f);
        }
    }
}
