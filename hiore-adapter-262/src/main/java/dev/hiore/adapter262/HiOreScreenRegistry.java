package dev.hiore.adapter262;

import dev.hiore.components.IconKey;
import dev.hiore.components.platform.IText;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Cross-mod registry for HiOre-aware GUI screens (E6). Mods register an {@link Entry}; a single
 * global keybinding (see {@link HiOreClientInit}) and the {@code OreModSwitcherDrawer} let the player
 * jump between them MASA-style. Thread-safe: arbitrary client threads may register/open.
 */
public final class HiOreScreenRegistry {
    private static final Comparator<Entry> ORDER =
            Comparator.comparingInt(Entry::priority).thenComparing(Entry::id);
    private static final ConcurrentHashMap<String, Entry> ENTRIES = new ConcurrentHashMap<>();
    private static volatile String lastOpenedId;

    private HiOreScreenRegistry() {
    }

    public record Entry(
            String id,
            IText title,
            IconKey icon,
            String textureIconId,
            int priority,
            BooleanSupplier available,
            Runnable opener) {
        public Entry {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("entry id must be non-blank");
            }
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(opener, "opener");
        }
    }

    /** Registers an entry, replacing any existing entry with the same id. */
    public static void register(Entry entry) {
        Objects.requireNonNull(entry, "entry");
        ENTRIES.put(entry.id(), entry);
    }

    public static void unregister(String id) {
        if (id != null) {
            ENTRIES.remove(id);
        }
    }

    /** Immutable ordered snapshot of all registered entries (priority asc, then id). */
    public static List<Entry> entries() {
        List<Entry> snapshot = new ArrayList<>(ENTRIES.values());
        snapshot.sort(ORDER);
        return List.copyOf(snapshot);
    }

    /** Immutable ordered snapshot of the currently available entries. */
    public static List<Entry> availableEntries() {
        List<Entry> snapshot = new ArrayList<>();
        for (Entry entry : ENTRIES.values()) {
            if (isAvailable(entry)) {
                snapshot.add(entry);
            }
        }
        snapshot.sort(ORDER);
        return List.copyOf(snapshot);
    }

    public static void recordOpened(String id) {
        if (id != null) {
            lastOpenedId = id;
        }
    }

    public static String lastOpenedId() {
        return lastOpenedId;
    }

    /**
     * Opens the entry with the given id when it exists and is available. Any exception thrown by the
     * opener is isolated (logged) so a broken consumer never crashes the switcher.
     */
    public static boolean open(String id) {
        Entry entry = id == null ? null : ENTRIES.get(id);
        if (entry == null || !isAvailable(entry)) {
            return false;
        }
        try {
            entry.opener().run();
            recordOpened(id);
            return true;
        } catch (RuntimeException exception) {
            org.slf4j.LoggerFactory.getLogger("hiore-adapter")
                    .warn("[hiore] screen opener failed for {}", id, exception);
            return false;
        }
    }

    static void logLauncherFailure(String id, RuntimeException exception) {
        org.slf4j.LoggerFactory.getLogger("hiore-adapter")
                .warn("[hiore] catalogue launcher failed for {}", id, exception);
    }

    /** Opens the last-opened entry when available, otherwise the first available entry. */
    public static boolean openLastOrDefault() {
        String last = lastOpenedId;
        if (last != null) {
            Entry entry = ENTRIES.get(last);
            if (entry != null && isAvailable(entry)) {
                return open(last);
            }
        }
        List<Entry> available = availableEntries();
        return !available.isEmpty() && open(available.get(0).id());
    }

    private static boolean isAvailable(Entry entry) {
        if (entry.available() == null) {
            return true;
        }
        try {
            return entry.available().getAsBoolean();
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
