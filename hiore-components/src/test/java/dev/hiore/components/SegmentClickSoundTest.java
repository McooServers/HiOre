package dev.hiore.components;

import dev.hiore.theme.SoundRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SegmentClickSoundTest {
    @Test
    void onlyActualUserChangesPlayOnceEvenWithBindingEcho() {
        for (var orientation : Orientation.values()) {
            var base = TestFixtures.context();
            var sounds = new ArrayList<SoundRole>();
            var events = new ArrayList<Integer>();
            var ctx = new ComponentContext(base.theme(), base.textSource(), base.textMeasurer(), base.clipboard(),
                    (role, volume, pitch) -> {
                        assertEquals(1f, volume);
                        assertEquals(1f, pitch);
                        sounds.add(role);
                    }, base.keybind(), base.time(), null);
            var names = List.of("first", "disabled", "muted", "last");
            var control = new OreSegmentedControl(ctx, orientation, List.of())
                    .setItems(names).setItemEnabled(1, false).setItemMuted(2, true);
            control.bounds().set(0, 0, 100, 100);
            control.setOnSelect(i -> {
                events.add(i);
                control.setItems(names).select(i);
            });
            control.select(3);
            control.setItems(List.of("one", "two", "three", "four")).select(0);
            control.pointerDown(10, 10);
            control.pointerDown(30, 30);
            assertTrue(sounds.isEmpty());
            control.pointerDown(60, 60);
            control.pointerUp(60, 60);
            control.pointerDown(60, 60);
            assertEquals(List.of(SoundRole.CLICK), sounds);
            int next = orientation == Orientation.HORIZONTAL ? KeyCodes.RIGHT : KeyCodes.DOWN;
            int back = orientation == Orientation.HORIZONTAL ? KeyCodes.LEFT : KeyCodes.UP;
            assertTrue(control.keyPressed(next, 0));
            assertTrue(control.keyPressed(next, 0));
            assertEquals(List.of(SoundRole.CLICK, SoundRole.CLICK), sounds);
            control.setEnabled(false);
            assertFalse(control.pointerDown(10, 10));
            assertFalse(control.keyPressed(back, 0));
            control.setEnabled(true);
            assertSame(control, control.setClickSoundEnabled(false));
            control.pointerDown(10, 10);
            control.keyPressed(next, 0);
            assertEquals(2, sounds.size());
            control.setClickSoundEnabled(true).keyPressed(back, 0);
            assertEquals(List.of(2, 3, 0, 2, 0), events);
            assertEquals(List.of(SoundRole.CLICK, SoundRole.CLICK, SoundRole.CLICK), sounds);
        }
    }
}
