package dev.hiore.components;

import dev.hiore.components.platform.IText;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SegmentLabelColorsTest {
    private static class TextTrace extends TestRenderContext {
        final List<ColorRole> roles = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        int depth;
        @Override public void pushClip(Rect2f area) { assertFalse(area.isEmpty()); depth++; }
        @Override public void popClip() { depth--; }
        @Override public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
            roles.add(color);
            names.add(text.key());
        }
    }

    @Test
    void independentTokensAndMovingBoundaryBothFollowTheSpringOnEitherAxis() {
        for (Orientation direction : Orientation.values()) {
            var picker = new OreSegmentedControl(TestFixtures.context(), direction, List.of())
                    .setItems(List.of("FIRST", "OTHER", "MUTED", "BLOCK"))
                    .setLabelColors(ColorRole.TEXT_PRIMARY, ColorRole.TEXT_ON_LIGHT,
                            ColorRole.TEXT_MUTED, ColorRole.TEXT_DISABLED)
                    .setItemMuted(2, true).setItemEnabled(3, false).setAnimated(true);
            boolean horizontal = direction == Orientation.HORIZONTAL;
            picker.bounds().set(0, 0, horizontal ? 320 : 64, horizontal ? 24 : 160);
            picker.update(0);
            var initial = new TextTrace();
            picker.renderForeground(initial);
            assertEquals(List.of(ColorRole.TEXT_ON_LIGHT, ColorRole.TEXT_PRIMARY,
                    ColorRole.TEXT_MUTED, ColorRole.TEXT_DISABLED), initial.roles);
            picker.select(1);
            var before = new TextTrace();
            picker.renderForeground(before);
            assertEquals(initial.roles, before.roles);
            boolean split = false;
            for (int i = 0; i < 150; i++) {
                picker.update(0.001f);
                var frame = new TextTrace();
                picker.renderForeground(frame);
                assertEquals(0, frame.depth);
                assertEquals(ColorRole.TEXT_DISABLED, frame.roles.getLast());
                if (frame.names.lastIndexOf("FIRST") > 0) {
                    assertEquals(ColorRole.TEXT_PRIMARY, frame.roles.getFirst());
                    assertEquals(ColorRole.TEXT_ON_LIGHT, frame.roles.get(1));
                    split = true;
                    float position = picker.selectionPosition();
                    picker.select(0);
                    assertEquals(position, picker.selectionPosition());
                    break;
                }
            }
            assertTrue(split);
            picker.setAnimated(false).select(2);
            var muted = new TextTrace();
            picker.renderForeground(muted);
            assertEquals(ColorRole.TEXT_ON_LIGHT, muted.roles.get(2));
            picker.setEnabled(false);
            var disabled = new TextTrace();
            picker.renderForeground(disabled);
            assertTrue(disabled.roles.stream().allMatch(role -> role == ColorRole.TEXT_DISABLED));
        }
    }
}
