package dev.hiore.adapter262;

import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.layout.HudSnapshot.Area;
import dev.hiore.components.layout.HudSnapshot.Source;
import dev.hiore.core.geom.Rect2f;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

class HudRegistryTest {
    private long now = 100;
    private int scale = 2;
    private final IntSupplier owner = () -> scale;
    private final HudRegistry registry = new HudRegistry(() -> now);
    private final HudRegistry.View vanilla = registry.new View();
    private final HudRegistry.View local = registry.new View();

    private HudSnapshot frame(boolean visible) {
        registry.begin(534, 300, 3, visible);
        registry.freeze();
        return vanilla.read(534, 300, 3);
    }

    @Test
    void freezeBeforeCallbacksAndConvertEachHostExactlyOnce() {
        var box = new Rect2f(90, 60, 45, 30);
        var item = registry.register(owner, "panel", 1);
        item.update(box);
        box.offset(30, 60);
        var first = frame(true);
        var copy = first.areas().getFirst();
        assertEquals(new Rect2f.Snapshot(60, 40, 30, 20), copy.bounds());
        item.update(box);
        // The second host still sees the rectangle captured at the start of this frame.
        assertEquals(new Rect2f.Snapshot(90, 60, 45, 30), local.read(801, 450, 2).areas().getFirst().bounds());
        assertEquals(new Rect2f.Snapshot(80, 80, 30, 20), frame(true).areas().getFirst().bounds());
        scale = 3;
        assertEquals(box.snapshot(), frame(true).areas().getFirst().bounds());
        assertEquals(60, copy.bounds().x());
    }

    @Test
    void precedenceIsIndependentOfRegistrationOrderAndNeverMutual() {
        var b = registry.register(null, "b", 50);
        var c = registry.register(null, "c", 51);
        var a = registry.register(owner, "a", 50);
        var entries = List.of(c, a, b);
        for (var entry : entries) entry.update(new Rect2f(0, 0, 34, 16));
        var all = frame(true).areas();
        assertEquals(List.of("c", "a", "b"), all.stream().map(Area::id).toList());
        for (int i = 0; i < all.size(); i++) {
            for (int j = 0; j < all.size(); j++) assertEquals(j < i, entries.get(i).yieldsTo(all.get(j)));
        }
        assertThrows(IllegalArgumentException.class, () -> registry.register(null, "a", 2));
        assertThrows(IllegalArgumentException.class, () -> registry.register(null, " ", 2));
        c.close();
        c.close();
        assertEquals(List.of("a", "b"), frame(true).areas().stream().map(Area::id).toList());
    }

    @Test
    void samePriorityPeersConvergeAndRestoreFromTheirPreferredPosition() {
        var right = registry.register(null, "right", 10);
        var left = registry.register(null, "left", 10);
        var preferred = new Rect2f(8, 8, 34, 16);
        left.update(preferred);
        right.update(preferred);
        for (int i = 0; i < 10; i++) {
            var snapshot = frame(true);
            var first = place(left, snapshot, preferred);
            left.update(first);
            var second = place(right, snapshot, preferred);
            right.update(second);
            assertEquals(8, first.y());
            assertEquals(24, second.y());
        }
        left.close();
        assertEquals(8, place(right, frame(true), preferred).y());
    }

    private static Rect2f place(HudReservation self, HudSnapshot frame, Rect2f preferred) {
        Rect2f result = new Rect2f().set(preferred);
        for (var area : frame.areas()) {
            if (self.yieldsTo(area) && result.intersects(area.bounds().copyTo(new Rect2f()))) {
                result.offset(0, area.bounds().bottom() - result.y());
            }
        }
        return result;
    }

    @Test
    void expiryHiddenUnmountAndDisconnectAreIndependent() {
        var box = new Rect2f(8, 8, 34, 16);
        var shortLived = registry.register(owner, "hint", 100);
        var other = registry.register(null, "external", 0);
        other.update(box);
        shortLived.update(box, Duration.ofMillis(25));
        var first = frame(true);
        assertEquals(125, first.areas().getFirst().expiresAtMillis());
        assertEquals(Area.UNTIL_RELEASED, first.areas().getLast().expiresAtMillis());
        now = 124;
        var hidden = frame(false);
        assertFalse(hidden.visible());
        assertTrue(hidden.areas().isEmpty());
        assertEquals(first, frame(true));
        now++;
        assertEquals(1, frame(true).areas().size());
        shortLived.update(box);
        assertEquals(2, frame(true).areas().size());
        registry.release(owner);
        assertTrue(shortLived.isClosed());
        assertFalse(other.isClosed());
        assertEquals("external", frame(true).areas().getFirst().id());
        registry.clear();
        assertTrue(other.isClosed());
        assertThrows(IllegalStateException.class, () -> other.update(box));
        assertTrue(frame(true).areas().isEmpty());
    }

    @Test
    void clipVisiblePortionAndRetainUnknownSourcesWithoutDirtyingStableFrames() {
        var lease = registry.register(owner, "other", Integer.MAX_VALUE);
        var original = new Rect2f(-8, 16, 42, 32);
        lease.update(original);
        HudSnapshot previous = null;
        for (int i = 0; i < 1000; i++) {
            registry.begin(534, 300, 3, true);
            registry.vanilla(Source.TOAST, 500, 0, 160, 32);
            registry.vanilla(Source.TOAST, 534, 32, 160, 32);
            registry.vanilla(Source.SUBTITLES, Float.NaN, 0, 160, 32);
            registry.unknown(Source.CHAT);
            registry.freeze();
            var current = local.read(801, 450, 2);
            if (previous != null) assertSame(previous, current);
            previous = current;
        }
        assertNotNull(previous);
        assertEquals(2, previous.areas().size());
        assertEquals(Set.of(Source.CHAT, Source.SUBTITLES, Source.UNREGISTERED), previous.unknownSources());
        var toast = previous.areas().getFirst();
        assertTrue(lease.yieldsTo(toast));
        assertEquals(Area.THIS_FRAME, toast.expiresAtMillis());
        assertEquals(new Rect2f.Snapshot(750, 0, 51, 48), toast.bounds());
        assertEquals(34, previous.areas().getLast().bounds().width(), 0.001);
        assertThrows(IllegalArgumentException.class, () -> lease.update(original, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> lease.update(new Rect2f(0, 0, Float.NaN, 16)));
        assertThrows(IllegalArgumentException.class, () -> lease.update(new Rect2f()));
        assertEquals(Set.of(Source.UNREGISTERED), frame(true).unknownSources());
    }
}
