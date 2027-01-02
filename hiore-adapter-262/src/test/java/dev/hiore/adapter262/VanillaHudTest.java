package dev.hiore.adapter262;

import dev.hiore.components.OreWidget;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.layout.HudSnapshot.Source;
import dev.hiore.core.geom.Rect2f;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VanillaHudTest {
    private final HudRegistry registry = new HudRegistry(() -> 100);

    private List<HudSnapshot.Area> areas() {
        registry.freeze();
        return registry.new View().read(534, 300, 3).areas();
    }

    @Test
    void layoutStartsAtZeroAndStableRootDoesNotReinvalidate() {
        var root = new OreWidget(null) { };
        var tree = new dev.hiore.components.ComponentTree(root);
        var driver = new SceneTickDriver(() -> 0, tree::layout, dt -> {
            assertEquals(801, root.style().width());
            assertEquals(450, root.style().height());
        });
        root.style().width(216).height(116);
        driver.layout(801, 450, 216, 116);
        assertEquals(new Rect2f.Snapshot(292.5f, 167, 216, 116), root.bounds().snapshot());
        SceneTickDriver.sizeRoot(root, 801, 450);
        driver.tick(801, 450, 801, 450);
        assertEquals(new Rect2f.Snapshot(0, 0, 801, 450), root.bounds().snapshot());
        SceneTickDriver.sizeRoot(root, 801, 450);
        assertFalse(root.layoutNode().isDirty());
    }

    @Test
    void toastUsesActualSlotPositionAndSlideWithoutAdvancingOrRendering() {
        Toast toast = new Toast() {
            @Override public Visibility getWantedVisibility() { throw new AssertionError(); }
            @Override public void update(ToastManager manager, long elapsed) { fail(); }
            @Override public void extractRenderState(GuiGraphicsExtractor g, Font font, long time) { fail(); }
            @Override public int width() { return 190; }
            @Override public int height() { return 42; }
            @Override public float yPos(int slot) { return slot * 32; }
        };
        registry.begin(534, 300, 3, true);
        VanillaHud.toast(registry, 534, toast, 0, 0);
        VanillaHud.toast(registry, 534, toast, 0.5f, 2);
        var occupied = areas();
        assertEquals(1, occupied.size());
        assertEquals(Source.TOAST, occupied.getFirst().source());
        assertEquals(new Rect2f.Snapshot(439, 64, 95, 42), occupied.getFirst().bounds());
        registry.begin(534, 300, 3, true);
        assertTrue(areas().isEmpty());
    }

    @Test
    void chatAndSubtitlesFollowVisibleLineCountScaleAndRounding() {
        registry.begin(534, 300, 3, true);
        VanillaHud.chatRows(registry, 300, 320, 1, 9, 1, false);
        VanillaHud.subtitleRows(registry, 534, 300, 55, 0);
        assertEquals(new Rect2f.Snapshot(0, 251, 332, 9), areas().getFirst().bounds());

        registry.begin(534, 300, 3, true);
        VanillaHud.chatRows(registry, 300, 320, 0.75f, 12, 2, true);
        VanillaHud.subtitleRows(registry, 534, 300, 55, 2);
        var blocks = areas();
        assertEquals(3, blocks.size());
        assertEquals(new Rect2f.Snapshot(0, 241.5f, 329.25f, 18), blocks.getFirst().bounds());
        assertEquals(259.5f, blocks.get(1).bounds().y());
        assertEquals(new Rect2f.Snapshot(477, 250, 56, 20), blocks.getLast().bounds());
    }

    @Test
    void includeEffectRowsHotbarExtensionsAndPartialMountRows() {
        registry.begin(534, 300, 3, true);
        VanillaHud.effectRows(registry, 534, false, 2, 1);
        VanillaHud.hotbar(registry, 534, 300, 8, true, true, true);
        VanillaHud.mountRows(registry, 534, 261, 32);
        var blocks = areas();
        assertEquals(5, blocks.size());
        assertEquals(new Rect2f.Snapshot(484, 1, 49, 24), blocks.get(0).bounds());
        assertEquals(new Rect2f.Snapshot(509, 27, 24, 24), blocks.get(1).bounds());
        assertEquals(new Rect2f.Snapshot(147, 277, 235, 23), blocks.get(2).bounds());
        assertEquals(new Rect2f.Snapshot(277, 261, 81, 9), blocks.get(3).bounds());
        assertEquals(new Rect2f.Snapshot(309, 251, 49, 9), blocks.get(4).bounds());
    }
}
