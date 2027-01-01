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
