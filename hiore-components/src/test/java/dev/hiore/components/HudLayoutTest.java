package dev.hiore.components;

import dev.hiore.components.layout.HudAnchor;
import dev.hiore.components.layout.HudEntry;
import dev.hiore.components.layout.HudLayout;
import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.layout.HudSpec;
import dev.hiore.components.scene.SceneBuilder;
import dev.hiore.core.geom.Insets;
import dev.hiore.core.geom.Rect2f;
import dev.hiore.theme.Space;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HudLayoutTest {
    @Test
    void transparentSceneKeepsAllFourCornersOnResize() {
        var entries = new ArrayList<HudEntry>();
        var scene = SceneBuilder.create(216, 116).padding(Space.NONE).widget(context -> {
            for (var anchor : List.of(HudAnchor.TOP_LEFT, HudAnchor.TOP_RIGHT,
                    HudAnchor.BOTTOM_LEFT, HudAnchor.BOTTOM_RIGHT)) {
                var block = new OreSurface(context, SurfaceVariant.PANEL);
                block.style().padding(Insets.uniform(Space.NONE.value())).width(34).height(16);
                entries.add(HudEntry.of(anchor, block));
            }
            return HudLayout.create(context, HudSpec.of(entries)).fillParent().root();
        }).build().withTransparentRoot().instantiate(TestFixtures.context());

        for (var view : List.of(new Rect2f(0, 0, 801, 450), new Rect2f(0, 0, 960, 270),
                new Rect2f(0, 0, 534, 300), new Rect2f(0, 0, 800, 450))) {
            scene.root().style().width(view.width()).height(view.height());
            scene.layout(view);
            assertEquals(view.snapshot(), scene.root().children().getFirst().bounds().snapshot());
            for (var entry : entries) {
                var block = entry.widget().bounds();
                boolean left = entry.anchor() == HudAnchor.TOP_LEFT || entry.anchor() == HudAnchor.BOTTOM_LEFT;
                boolean top = entry.anchor() == HudAnchor.TOP_LEFT || entry.anchor() == HudAnchor.TOP_RIGHT;
                assertEquals(left ? 8 : view.width() - 42, block.x());
                assertEquals(top ? 8 : view.height() - 24, block.y());
                assertEquals(34, block.width());
                assertEquals(16, block.height());
            }
            assertTrue(scene.tree().failures().isEmpty());
            assertFalse(scene.root().layoutNode().isDirty());
        }
    }

    @Test
    void snapshotRetainsNeitherMutableBoundsNorCollections() {
        var box = new Rect2f(0, 0, 34, 16);
        var areas = new ArrayList<HudSnapshot.Area>();
        areas.add(new HudSnapshot.Area(HudSnapshot.Source.CHAT, "chat", 1, 0, box.snapshot()));
        var unknown = EnumSet.of(HudSnapshot.Source.TOAST);
        var snapshot = new HudSnapshot(box.snapshot(), true, areas, unknown);
        box.offset(8, 8);
        areas.clear();
        unknown.clear();
        assertEquals(0, snapshot.viewport().x());
        assertEquals(34, snapshot.areas().getFirst().bounds().right());
        assertTrue(snapshot.unknownSources().contains(HudSnapshot.Source.TOAST));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.areas().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.unknownSources().clear());
    }
}
