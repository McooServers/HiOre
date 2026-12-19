package dev.hiore.components;

import dev.hiore.api.SceneSize;
import dev.hiore.components.platform.IText;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.ButtonVariant;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.ControlState;
import dev.hiore.theme.OreTheme;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.Radius;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ButtonAppearanceTest {
    private final List<SoundRole> sounds = new ArrayList<>();

    private ComponentContext context(OreTheme theme) {
        var base = TestFixtures.context();
        return new ComponentContext(theme, base.textSource(), base.textMeasurer(), base.clipboard(),
                (role, volume, pitch) -> sounds.add(role), base.keybind(), base.time(), null);
    }

    @Test
    void oneSceneKeepsItsInputAndSoundContractAcrossAppearances() {
        var actions = new AtomicInteger();
        var scene = SceneBuilder.create(SceneSize.MEDIUM).button("保存", true, actions::incrementAndGet).build();
        for (var appearance : ButtonAppearance.values()) {
            var instance = scene.instantiate(context(OreTokens.DARK.derive().buttonAppearance(appearance).build()));
            instance.layout(new Rect2f(0, 0, scene.width(), scene.height()));
            var button = assertInstanceOf(OreButton.class, instance.root().children().getFirst());
            assertSame(button, instance.tree().focused());
            float x = button.bounds().x() + 1;
            float y = button.bounds().y() + 1;
            assertTrue(button.pointerDown(x, y));
            assertTrue(button.pointerUp(x, y));
            assertTrue(button.pointerDown(x, y));
            assertTrue(button.pointerUp(-1, -1));
            assertTrue(button.keyPressed(KeyCodes.ENTER, 0));
            assertTrue(button.keyPressed(KeyCodes.SPACE, 0));
            button.setEnabled(false);
            assertFalse(button.pointerDown(x, y));
            assertFalse(button.keyPressed(KeyCodes.ENTER, 0));
            assertEquals(3, actions.getAndSet(0));
            assertEquals(List.of(SoundRole.CLICK, SoundRole.CLICK, SoundRole.CLICK), sounds);
            sounds.clear();
            assertTrue(instance.tree().failures().isEmpty());
        }
    }

    @Test
    void matrixPreservesStateColorsFocusAndLabelContract() {
        for (var appearance : ButtonAppearance.values()) {
            var theme = OreTokens.DARK.derive().buttonAppearance(appearance).build();
            var context = context(theme);
            for (var variant : ButtonVariant.values()) {
                for (var state : ControlState.values()) {
                    var button = new OreButton(context, variant, ControlSize.MD, TestFixtures.text("Play"), null);
                    button.layoutNode().frame().set(0, 0, 100, 20);
                    button.syncFrames();
                    switch (state) {
                        case HOVER -> button.setHovered(true);
                        case DISABLED -> button.setEnabled(false);
                        case FOCUSED -> {
                            button.setFocused(true);
                            button.setFocusRingVisible(true);
                        }
                        case PRESSED -> assertTrue(button.pointerDown(1, 1));
                        case DEFAULT -> { }
                    }
                    button.update(1);
                    var trace = new Trace();
                    button.renderBackground(trace);
                    button.renderForeground(trace);
                    String id = appearance + "/" + variant + "/" + state;
                    assertEquals(state, button.state(), id);
                    boolean ore = appearance == ButtonAppearance.ORE;
                    boolean bevel = ore && variant != ButtonVariant.GHOST;
                    boolean ghost = !ore && variant == ButtonVariant.GHOST
                            && state != ControlState.HOVER && state != ControlState.PRESSED;
                    boolean rounded = !ghost && appearance == ButtonAppearance.ROUNDED;
                    var style = theme.state(variant, state);
                    int pixels = bevel ? (style.offsetY() == 0 ? 10 : 8) : (ghost || rounded ? 0 : 1);
                    assertEquals(pixels + (state == ControlState.FOCUSED ? 4 : 0), trace.rectCount(), id);
                    assertEquals(rounded ? 1 : 0, trace.curves, id);
                    if (!ghost) {
                        assertEquals(theme.color(style.background()), trace.firstColor, id);
                    }
                    assertEquals(ore && variant == ButtonVariant.HERO ? 2 : 1, trace.textCount(), id);
                    assertEquals(style.text(), trace.label, id);
                    boolean hero = variant == ButtonVariant.HERO;
                    assertEquals(hero ? TypeRole.TITLE : TypeRole.LABEL, trace.font, id);
                    // Fixture line boxes are 20 (title) and 10 (label), in a 20-high control.
                    int shift = ore && style.offsetY() > 0 ? 2 : 0;
                    assertEquals((hero ? 0 : 5) + shift, trace.y, id);
                }
            }
        }
    }

    @Test
    void roundedRespectsThemeRadiusAndFallsBackForSubpixelEdges() {
        for (int radius : new int[]{1, 3, 40}) {
            var theme = OreTokens.DARK.derive().buttonAppearance(ButtonAppearance.ROUNDED)
                    .override(Radius.LG, radius).build();
            var button = new OreButton(context(theme), ButtonVariant.PRIMARY, ControlSize.MD,
                    TestFixtures.text("Go"), null);
            button.layoutNode().frame().set(0, 0, 100, 20);
            button.syncFrames();
            var trace = new Trace();
            button.renderBackground(trace);
            assertEquals(radius == 1 ? 1 : 0, trace.rectCount());
            assertEquals(radius == 1 ? 0 : Math.min(radius, 10), trace.radius);
        }
    }

    @Test
    void narrowChineseLabelClipsAndRecoversOnResize() {
        for (var appearance : ButtonAppearance.values()) {
            var theme = OreTokens.DARK.derive().buttonAppearance(appearance).build();
            String original = "保存当前载具配置";
            var button = new OreButton(context(theme), ButtonVariant.PRIMARY, ControlSize.MD,
                    TestFixtures.text(original), null);
            button.layoutNode().frame().set(0, 0, 32, 20);
            button.syncFrames();
            var trace = new Trace();
            button.renderForeground(trace);
            assertTrue(trace.value.endsWith("…"));
            assertTrue(trace.value.length() <= 4);
            button.layoutNode().frame().set(0, 0, 100, 20);
            button.syncFrames();
            button.renderForeground(trace);
            assertEquals(original, trace.value);
        }
    }

    private static final class Trace extends TestRenderContext {
        private int curves;
        private int firstColor;
        private float radius;
        private ColorRole label;
        private TypeRole font;
        private String value;
        private float y;

        @Override
        public void submitPixelRect(Rect2f rect, int argb) {
            if (rectCount() == 0 && curves == 0) {
                firstColor = argb;
            }
            super.submitPixelRect(rect, argb);
        }

        @Override
        public void submitSdfRect(Rect2f rect, int argb, float radius, float border) {
            firstColor = argb;
            this.radius = radius;
            curves++;
        }

        @Override
        public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            super.submitText(text, x, y, role, color);
            this.y = y;
            value = text.key();
            font = role;
            label = color;
        }
    }
}
