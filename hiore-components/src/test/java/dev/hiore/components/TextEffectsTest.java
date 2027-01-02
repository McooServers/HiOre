package dev.hiore.components;

import dev.hiore.components.platform.IText;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.OreTokens;
import dev.hiore.theme.TextEffects;
import dev.hiore.theme.TextPaint;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEffectsTest {
    private static final TextPaint PAINT = new TextPaint(0x7F142345, OreTokens.HUD_TEXT);
    private static final IText VALUE = new LiteralText("迎角 +16.8°");

    @Test
    void anOlderBackendGetsOneOriginalCallWithTheRightForeground() {
        var legacy = new TestRenderContext() {
            int explicit;
            @Override public void submitTextArgb(IText value, float x, float y, TypeRole type, int color) {
                assertSame(VALUE, value);
                assertEquals(4, x);
                assertEquals(9, y);
                assertEquals(TypeRole.HEADING, type);
                assertEquals(PAINT.argb(), color);
                explicit++;
            }
        };
        legacy.submitTextArgb(VALUE, 4, 9, TypeRole.HEADING, PAINT.argb(), PAINT.effects());
        legacy.submitText(VALUE, 4, 9, TypeRole.HEADING, ColorRole.TEXT_ON_LIGHT, PAINT.effects());
        assertEquals(1, legacy.explicit);
        assertEquals(1, legacy.textCount());
    }

    @Test
    void customViewUsesTheOriginalBaselineAndPassesTheSameStyleOnce() {
        var surface = new OreSurface(TestFixtures.context(), SurfaceVariant.PANEL).setCustomRender(view -> {
            view.text(view.bounds(), VALUE, TypeRole.BODY, ColorRole.TEXT_PRIMARY);
            view.text(view.bounds(), VALUE, TypeRole.BODY, ColorRole.TEXT_SECONDARY, PAINT.effects());
            view.textArgb(view.bounds(), VALUE, TypeRole.BODY, PAINT);
        });
        surface.layoutNode().frame().set(20, 10, 80, 50);
        surface.syncFrames();
        var trace = new TestRenderContext() {
            int count;
            float baseline;
            @Override public void submitText(IText text, float x, float y, TypeRole role, ColorRole color) {
                baseline = y;
                count++;
            }
            @Override public void submitText(IText text, float x, float y, TypeRole role, ColorRole color, TextEffects fx) {
                assertSame(ColorRole.TEXT_SECONDARY, color);
                check(text, x, y, role, fx);
            }
            @Override public void submitTextArgb(IText text, float x, float y, TypeRole role, int color, TextEffects fx) {
                assertEquals(PAINT.argb(), color);
                check(text, x, y, role, fx);
            }
            private void check(IText text, float x, float y, TypeRole role, TextEffects fx) {
                assertSame(VALUE, text);
                assertEquals(20, x);
                assertEquals(baseline, y);
                assertSame(TypeRole.BODY, role);
                assertSame(PAINT.effects(), fx);
                count++;
            }
        };
        var tree = new ComponentTree(surface);
        tree.renderForeground(trace);
        assertTrue(tree.failures().isEmpty());
        assertEquals(3, trace.count);
    }
}
