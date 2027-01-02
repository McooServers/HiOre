package dev.hiore.components.layout;

import dev.hiore.core.geom.Rect2f;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable pre-layout observations in logical window coordinates, before any scene Fit or
 * projection. The viewport is the outer limit. Callers choose how to avoid areas inside it.
 * An absent area is inconclusive for an unknown source. Unregistered overlays are always unknown.
 */
public record HudSnapshot(Rect2f.Snapshot viewport, boolean visible, List<Area> areas, Set<Source> unknownSources) {
    public HudSnapshot {
        Objects.requireNonNull(viewport);
        areas = List.copyOf(areas);
        unknownSources = Set.copyOf(unknownSources);
    }

    public enum Source {
        TOAST, STATUS_EFFECTS, CHAT, SUBTITLES, HOTBAR, MOUNT_HEALTH, REGISTERED, UNREGISTERED
    }

    /**
     * Vanilla areas are rechecked every frame. Timed registrations use the adapter's monotonic
     * millisecond clock. Higher priorities win, then lexicographically smaller IDs.
     */
    public record Area(Source source, String id, int priority, long expiresAtMillis, Rect2f.Snapshot bounds) {
        public static final long THIS_FRAME = 0;
        public static final long UNTIL_RELEASED = Long.MAX_VALUE;

        public Area {
            Objects.requireNonNull(source);
            Objects.requireNonNull(id);
            Objects.requireNonNull(bounds);
        }
    }
}
