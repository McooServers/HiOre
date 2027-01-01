package dev.hiore.adapter262;

import dev.hiore.components.IconKey;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.theme.ColorRole;
import dev.hiore.theme.SizeToken;
import dev.hiore.theme.TypeRole;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePreparationTest {
    @Test
    void layoutAndResolvedSizesAreOptionalAndDeduplicateWithTokens() {
        var model = SceneBuilder.create(880, 495).widget(ctx -> { throw new AssertionError(); }).build();
        var icon = IconKey.of("probe");
        var tint = ColorRole.ICON_PRIMARY;
        try (var warm = HiOreHost.prepareResources(model)) {
            assertEquals(0, warm.total());
            assertSame(warm, warm.layout().layout());
            assertEquals(3, warm.total());
            warm.svg(icon, SizeToken.ICON_MD, tint).svg(icon, 12f, tint)
                    .svg(icon, 13f, tint).svg(icon, 14f, tint).svg(icon, 13f, ColorRole.TEXT_PRIMARY);
            assertEquals(7, warm.total());
            for (float bad : new float[] {0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
                assertThrows(IllegalArgumentException.class, () -> warm.svg(icon, bad, tint));
            }
            assertEquals(7, warm.total());
        }
    }

    @Test
    void engineSampleNeedsNoGameOrHost() {
        LayoutPreparation.engine();
        assertNotNull(LayoutPreparation.controls().join());
    }

    @Test
    void planningDoesNotMountOrChangeGlobalScopeAndJobsAreDeduplicated() {
        var before = OreFonts.snapshot();
        var model = SceneBuilder.create(880, 495).preferredGuiScale(2)
                .widget(ctx -> { throw new AssertionError("factory invoked"); }).build();
        var warm = HiOreHost.prepareResources(model).font(OreFonts.Family.HARMONY)
                .glyphs(TypeRole.BODY, "AA中中").glyphs(TypeRole.BODY, "中")
                .svg(IconKey.of("probe"), SizeToken.ICON_LG, ColorRole.ICON_PRIMARY)
                .panels().panels().layers();
        assertEquals(11, warm.total());
        assertFalse(warm.advance(0, Duration.ofMillis(2)));
        assertFalse(warm.advance(1, Duration.ZERO));
        assertFalse(warm.isReady());
        assertEquals(0, warm.completed());
        assertThrows(IllegalArgumentException.class, () -> warm.advance(-1, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> warm.advance(1, Duration.ofMillis(-1)));
        warm.close();
        warm.close();
        assertFalse(warm.isReady());
        assertThrows(IllegalStateException.class, () -> warm.advance(1, Duration.ofMillis(2)));
        assertEquals(before, OreFonts.snapshot());
    }
}
