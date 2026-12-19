package dev.hiore.components;

import dev.hiore.api.SceneSize;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ButtonAppearance;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.SoundRole;
import dev.hiore.theme.ToggleAppearance;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToggleAppearanceTest {
    @Test
    void independentAppearanceKeepsInputValueAndSound() {
        var changes = new ArrayList<Boolean>();
        var sounds = new ArrayList<SoundRole>();
        var scene = SceneBuilder.create(SceneSize.MEDIUM).toggle(false, changes::add).build();
        var base = TestFixtures.context();
        for (var shape : ToggleAppearance.values()) {
            var theme = OreTokens.DARK.derive().toggleAppearance(shape).build().derive().build();
            assertEquals(shape, theme.toggleAppearance());
            assertEquals(ButtonAppearance.ORE, theme.buttonAppearance());
            assertEquals(ToggleAppearance.ORE, OreTokens.DARK.toggleAppearance());
            var ctx = new ComponentContext(theme, base.textSource(), base.textMeasurer(), base.clipboard(),
                    (role, volume, pitch) -> sounds.add(role), base.keybind(), base.time(), null);
            var page = scene.instantiate(ctx);
            page.layout(new Rect2f(0, 0, scene.width(), scene.height()));
            var toggle = assertInstanceOf(OreToggle.class, page.root().children().getFirst());
            assertSame(toggle, page.tree().focused());
            toggle.setOn(true);
            assertTrue(toggle.isOn());
            toggle.setOn(false);
            assertTrue(changes.isEmpty());
            assertTrue(sounds.isEmpty());
            var off = new Trace();
            toggle.renderBackground(off);
            float x = toggle.bounds().x() + 1, y = toggle.bounds().y() + 1;
            assertTrue(toggle.pointerDown(x, y));
            assertTrue(toggle.pointerUp(x, y));
            assertTrue(toggle.isOn());
            toggle.update(1f);
            var on = new Trace();
            toggle.renderBackground(on);
            assertEquals(shape == ToggleAppearance.ORE ? 7 : 2, on.count);
            assertEquals(shape == ToggleAppearance.ROUNDED ? 2 : 0, on.rounded);
            assertEquals(13, on.lastX - off.lastX);
            assertTrue(toggle.keyPressed(KeyCodes.SPACE, 0));
            assertTrue(toggle.keyPressed(KeyCodes.ENTER, 0));
            toggle.setEnabled(false);
            assertFalse(toggle.pointerDown(x, y));
            assertFalse(toggle.keyPressed(KeyCodes.ENTER, 0));
            assertEquals(List.of(true, false, true), changes);
            assertEquals(List.of(SoundRole.TOGGLE_ON, SoundRole.TOGGLE_OFF, SoundRole.TOGGLE_ON), sounds);
            assertTrue(page.tree().failures().isEmpty());
            changes.clear();
            sounds.clear();
        }
    }

    private static final class Trace extends TestRenderContext {
        int count;
        int rounded;
        float lastX;

        @Override
        public void submitPixelRect(Rect2f rect, int color) {
            lastX = rect.x();
            count++;
        }

        @Override
        public void submitSdfRect(Rect2f rect, int color, float radius, float border) {
            assertEquals(rect.height() * 0.5f, radius);
            rounded++;
            submitPixelRect(rect, color);
        }
    }
}
