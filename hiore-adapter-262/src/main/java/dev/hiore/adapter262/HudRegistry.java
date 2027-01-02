package dev.hiore.adapter262;

import dev.hiore.components.layout.HudSnapshot;
import dev.hiore.components.layout.HudSnapshot.Area;
import dev.hiore.components.layout.HudSnapshot.Source;
import dev.hiore.core.geom.Rect2f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/** Client-thread registry. Freeze all sources in vanilla GUI space before the first layout callback. */
final class HudRegistry {
    private final LongSupplier clock;
    private final List<HudReservation> registrations = new ArrayList<>();
    private final List<Area> frame = new ArrayList<>();
    private final EnumSet<Source> unknown = EnumSet.noneOf(Source.class);
    private final EnumSet<Source> previousUnknown = EnumSet.noneOf(Source.class);
    private final Rect2f window = new Rect2f();
    private final Rect2f scratch = new Rect2f();
    private int count;
    private int vanillaScale;
    private boolean visible;
    private long revision;
    private long capturedAt;

    HudRegistry(LongSupplier clock) {
        this.clock = clock;
    }

    long now() { return clock.getAsLong(); }
    long capturedAt() { return capturedAt; }
    boolean visible() { return visible; }

    HudReservation register(IntSupplier owner, String id, int priority) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Missing HUD id");
        int index = 0;
        for (int i = 0; i < registrations.size(); i++) {
            var other = registrations.get(i);
            if (other.id.equals(id)) throw new IllegalArgumentException("Duplicate HUD id: " + id);
            if (HudReservation.precedes(other.priority, other.id, priority, id)) index++;
        }
        var result = new HudReservation(this, owner, id, priority);
        registrations.add(index, result);
        return result;
    }

    void remove(HudReservation entry) { registrations.remove(entry); }

    void release(IntSupplier owner) {
        for (int i = registrations.size() - 1; i >= 0; i--) {
            var entry = registrations.get(i);
            if (entry.ownedBy(owner)) entry.close();
        }
    }

    void clear() {
        while (!registrations.isEmpty()) registrations.getLast().close();
        frame.clear();
        unknown.clear();
        previousUnknown.clear();
        visible = false;
        revision++;
    }

    void begin(int width, int height, int scale, boolean show) {
        if (visible != show || vanillaScale != scale) revision++;
        visible = show;
        vanillaScale = scale;
        window.set(0, 0, width, height);
        capturedAt = now();
        count = 0;
        unknown.clear();
        unknown.add(Source.UNREGISTERED);
    }

    void unknown(Source source) { unknown.add(source); }

    void vanilla(Source source, float x, float y, float width, float height) {
        if (!Float.isFinite(x + width) || !Float.isFinite(y + height) || width <= 0 || height <= 0) {
            unknown(source);
            return;
        }
        add(source, source.name(), Integer.MAX_VALUE, Area.THIS_FRAME, scratch.set(x, y, width, height));
    }

    private void add(Source source, String id, int priority, long expiry, Rect2f bounds) {
        if (!visible || !bounds.intersect(window)) return;
        if (count < frame.size()) {
            Area last = frame.get(count);
            var b = last.bounds();
            if (last.source() == source && last.id().equals(id) && last.priority() == priority
                    && last.expiresAtMillis() == expiry && b.x() == bounds.x() && b.y() == bounds.y()
                    && b.width() == bounds.width() && b.height() == bounds.height()) {
                count++;
                return;
            }
        }
        var area = new Area(source, id, priority, expiry, bounds.snapshot());
        if (count == frame.size()) frame.add(area);
        else frame.set(count, area);
        count++;
        revision++;
    }

    void freeze() {
        if (visible) {
            for (int i = 0; i < registrations.size(); i++) {
                var entry = registrations.get(i);
                if (entry.expiresAt <= capturedAt || entry.bounds.isEmpty()) continue;
                var b = entry.bounds;
                float ratio = (float) entry.scale(vanillaScale) / vanillaScale;
                add(Source.REGISTERED, entry.id, entry.priority, entry.expiresAt,
                        scratch.set(b.x() * ratio, b.y() * ratio, b.width() * ratio, b.height() * ratio));
            }
        }
        if (frame.size() > count) {
            while (frame.size() > count) frame.removeLast();
            revision++;
        }
        if (!previousUnknown.equals(unknown)) {
            previousUnknown.clear();
            previousUnknown.addAll(unknown);
            revision++;
        }
    }

    /** One cache per subscriber. Retained snapshots stay valid when the next frame is assembled. */
    final class View {
        private long seen;
        private int scale;
        private HudSnapshot snapshot;

        HudSnapshot read(int width, int height, int hostScale) {
            if (snapshot != null && seen == revision && scale == hostScale
                    && snapshot.viewport().width() == width && snapshot.viewport().height() == height) {
                return snapshot;
            }
            float ratio = (float) vanillaScale / hostScale;
            var viewport = new Rect2f(0, 0, width, height);
            List<Area> areas = new ArrayList<>(frame.size());
            for (int i = 0; i < frame.size(); i++) {
                Area area = frame.get(i);
                var b = area.bounds();
                if (ratio == 1) {
                    areas.add(area);
                } else if (scratch.set(b.x() * ratio, b.y() * ratio,
                        b.width() * ratio, b.height() * ratio).intersect(viewport)) {
                    areas.add(new Area(area.source(), area.id(), area.priority(), area.expiresAtMillis(), scratch.snapshot()));
                }
            }
            snapshot = new HudSnapshot(viewport.snapshot(), visible, areas, unknown);
            seen = revision;
            scale = hostScale;
            return snapshot;
        }
    }
}
