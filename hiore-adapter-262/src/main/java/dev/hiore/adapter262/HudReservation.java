package dev.hiore.adapter262;

import dev.hiore.components.layout.HudSnapshot.Area;
import dev.hiore.components.layout.HudSnapshot.Source;
import dev.hiore.core.geom.Rect2f;

import java.time.Duration;
import java.util.function.IntSupplier;

/**
 * One client-thread reservation. Publish window coordinates in the owner's logical units.
 * A lease is inactive until updated. Updates made during layout take effect next frame.
 */
public final class HudReservation implements AutoCloseable {
    private HudRegistry registry;
    private IntSupplier owner;
    final String id;
    final int priority;
    final Rect2f bounds = new Rect2f();
    long expiresAt;

    HudReservation(HudRegistry registry, IntSupplier owner, String id, int priority) {
        this.registry = registry;
        this.owner = owner;
        this.id = id;
        this.priority = priority;
    }

    /** For external HUDs using vanilla GUI units. For HiOre units use HiOreHost.reserveHud. */
    public static HudReservation register(String id, int priority) {
        return HiOreHost.HUD.register(null, id, priority);
    }

    /** Copy a preferred rectangle until the next update, close, host removal or world exit. */
    public void update(Rect2f rectangle) {
        publish(rectangle, Area.UNTIL_RELEASED);
    }

    /** Publish for a positive duration with millisecond precision. A timed-out lease can be renewed. */
    public void update(Rect2f rectangle, Duration lifetime) {
        long millis = lifetime.toMillis();
        if (millis <= 0) throw new IllegalArgumentException("HUD lifetime must be at least one millisecond");
        publish(rectangle, Math.addExact(requireOpen().now(), millis));
    }

    private void publish(Rect2f rectangle, long end) {
        requireOpen();
        if (rectangle.isEmpty() || !Float.isFinite(rectangle.x()) || !Float.isFinite(rectangle.y())
                || !Float.isFinite(rectangle.right()) || !Float.isFinite(rectangle.bottom())) {
            throw new IllegalArgumentException("Expected a finite, nonempty HUD rectangle");
        }
        bounds.set(rectangle);
        expiresAt = end;
    }

    /** Always yield to vanilla. A stable total order prevents two registrants following each other. */
    public boolean yieldsTo(Area other) {
        return other.source() != Source.REGISTERED || (!id.equals(other.id())
                && precedes(other.priority(), other.id(), priority, id));
    }

    static boolean precedes(int priority, String id, int otherPriority, String otherId) {
        return priority > otherPriority || priority == otherPriority && id.compareTo(otherId) < 0;
    }

    boolean ownedBy(IntSupplier candidate) { return owner == candidate; }
    int scale(int vanillaScale) { return owner == null ? vanillaScale : owner.getAsInt(); }
    public boolean isClosed() { return registry == null; }

    private HudRegistry requireOpen() {
        if (isClosed()) throw new IllegalStateException("HUD reservation closed");
        return registry;
    }

    @Override
    public void close() {
        if (registry != null) {
            registry.remove(this);
            registry = null;
            owner = null;
        }
    }
}
