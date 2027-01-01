package dev.hiore.components;

import dev.hiore.api.FitPolicy;
import dev.hiore.components.scene.SceneBuilder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class SceneWidgetFactoryTest {
    @Test
    void factoryUsesLiveContextForEachMountWithoutChangingFit() {
        var contexts = new ArrayList<ComponentContext>();
        var scene = SceneBuilder.create(880, 495).fitPolicy(FitPolicy.CONTAIN)
                .minFitScale(0.4f).maxFitScale(1.6f).preferredGuiScale(2)
                .widget(ctx -> {
                    contexts.add(ctx);
                    return new OreModelPreview(ctx);
                }).build().withTransparentRoot();
        assertTrue(contexts.isEmpty());
        var first = TestFixtures.context();
        var second = TestFixtures.context();
        var one = scene.instantiate(first);
        var two = scene.instantiate(second);
        assertSame(first, contexts.get(0));
        assertSame(second, contexts.get(1));
        assertNotSame(one.root().children().getFirst(), two.root().children().getFirst());
        assertEquals(880, scene.width());
        assertEquals(495, scene.height());
        assertEquals(2, scene.preferredGuiScale());
        assertEquals(FitPolicy.CONTAIN, scene.fitPolicy());
        assertEquals(0.4f, scene.minFitScale());
        assertEquals(1.6f, scene.maxFitScale());
        assertThrows(NullPointerException.class, () -> SceneBuilder.column().widget(null));
    }
}
