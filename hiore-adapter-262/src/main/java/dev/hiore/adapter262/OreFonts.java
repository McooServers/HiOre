package dev.hiore.adapter262;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Runtime HiOre font selection. Leaving the family as {@link Family#DEFAULT} keeps vanilla fonts
 * untouched. Selecting {@link Family#HARMONY} or registering any custom TTF/OTF font via
 * {@code setCustomBodyFont(...)} automatically activates {@link HiOreHdFont} so custom fonts
 * render crisply at physical pixel resolution.
 */
public final class OreFonts {
    public enum Family {
        DEFAULT,
        HARMONY
    }

    public record Snapshot(Family family, String customFontId) {
    }

    private static final ThreadLocal<Family> LOCAL = new ThreadLocal<>();

    static Family pushScope(Family family) {
        Family previous = LOCAL.get();
        LOCAL.set(family);
        return previous;
    }

    static void popScope(Family previous) {
        LOCAL.set(previous);
    }

    private static Family bodyFamily = Family.DEFAULT;
    private static String customFontId;
    private static int generation;

    private OreFonts() {
    }

    public static Family bodyFamily() {
        Family family = LOCAL.get();
        return family == null ? bodyFamily : family;
    }

    public static String customFontId() {
        return LOCAL.get() == null ? customFontId : null;
    }

    public static boolean isHdFontActive() {
        return customFontId() != null || bodyFamily() == Family.HARMONY;
    }

    public static int generation() {
        Family family = LOCAL.get();
        return family == null ? generation : -1 - family.ordinal();
    }

    public static Snapshot snapshot() {
        return new Snapshot(bodyFamily, customFontId);
    }

    public static void restore(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        if (snapshot.customFontId() != null && HiOreHdFont.loaded(snapshot.customFontId())) {
            bodyFamily = snapshot.family() == null ? Family.DEFAULT : snapshot.family();
            customFontId = snapshot.customFontId();
            generation++;
            MinecraftFonts.invalidateBody();
            return;
        }
        setBodyFamily(snapshot.family() == null ? Family.DEFAULT : snapshot.family());
    }

    public static void setBodyFamily(Family family) {
        if (family == null || (family == bodyFamily && customFontId == null)) {
            return;
        }
        bodyFamily = family;
        customFontId = null;
        if (family == Family.HARMONY) HiOreHdFont.isAvailable();
        generation++;
        MinecraftFonts.invalidateBody();
    }

    /**
     * Loads and activates a custom TTF/OTF body font from raw bytes, automatically enabling
     * {@link HiOreHdFont}. Returns {@code false} if the bytes are invalid without altering state.
     */
    public static boolean setCustomBodyFont(String id, byte[] ttfBytes) {
        if (id == null || id.isBlank() || ttfBytes == null || ttfBytes.length == 0) {
            return false;
        }
        if (!HiOreHdFont.registerCustom(id, ttfBytes)) {
            return false;
        }
        customFontId = id;
        generation++;
        MinecraftFonts.invalidateBody();
        return true;
    }

    /**
     * Loads and activates a custom TTF/OTF body font from a local file path, automatically
     * enabling {@link HiOreHdFont}. Returns {@code false} on I/O failure or invalid font data.
     */
    public static boolean setCustomBodyFont(String id, Path ttfPath) {
        if (id == null || id.isBlank() || ttfPath == null) {
            return false;
        }
        try {
            return setCustomBodyFont(id, Files.readAllBytes(ttfPath));
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    /**
     * Loads and activates a custom TTF/OTF body font from a Minecraft resource {@link Identifier}
     * (falling back to classpath {@code /assets/<namespace>/<path>}), automatically enabling
     * {@link HiOreHdFont}.
     */
    public static boolean setCustomBodyFont(Identifier fontResource) {
        if (fontResource == null) {
            return false;
        }
        byte[] bytes = readResourceBytes(fontResource);
        return bytes != null && setCustomBodyFont(fontResource.toString(), bytes);
    }

    private static byte[] readResourceBytes(Identifier id) {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.getResourceManager() != null) {
                Optional<Resource> resource = client.getResourceManager().getResource(id);
                if (resource.isPresent()) {
                    try (InputStream in = resource.get().open()) {
                        return in.readAllBytes();
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Fall through to classpath lookup.
        }
        String cpPath = "/assets/" + id.getNamespace() + "/" + id.getPath();
        try (InputStream in = OreFonts.class.getResourceAsStream(cpPath)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }
}