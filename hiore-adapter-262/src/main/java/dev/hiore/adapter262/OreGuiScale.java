package dev.hiore.adapter262;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;

/**
 * HiOre's own GUI scale. By default it follows the vanilla GUI scale; an explicit override lets
 * the library render at a different scale without touching the vanilla options.
 */
public final class OreGuiScale {
    public static final int SYNC = 0;
    private static final int FALLBACK_MAX = 5;
    private static final Logger LOG = LoggerFactory.getLogger("hiore-adapter");

    private static final ThreadLocal<Integer> SCOPED = new ThreadLocal<>();

    private static int override;
    private static int maxCap = -1;

    private OreGuiScale() {
    }

    public static int override() {
        return override;
    }

    public static void setOverride(int scale) {
        override = Math.max(0, scale);
    }

    /**
     * Scopes the GUI scale to the calling thread for one screen host. {@code 0} restores the
     * process-wide scale (override or vanilla), so a host can pin its own scale without touching
     * {@link #setOverride(int)} for other screens (issue 3). Returns the previous scoped value;
     * pass it to {@link #popScope(int)} to support nesting (e.g. input dispatch inside a render pass).
     */
    public static int pushScope(int scale) {
        int previous = scope();
        if (scale > SYNC) {
            SCOPED.set(scale);
        } else {
            SCOPED.set(SYNC);
        }
        return previous;
    }

    public static void popScope(int previous) {
        if (previous > SYNC) {
            SCOPED.set(previous);
        } else {
            SCOPED.set(SYNC);
        }
    }

    /** Scoped scale for the current thread, or {@link #SYNC} when none was pushed. */
    static int scope() {
        Integer scoped = SCOPED.get();
        return scoped == null ? SYNC : scoped;
    }

    public static int minecraftScale() {
        return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
    }

    public static int scale() {
        return resolve(scope());
    }

    static int resolve(int scoped) {
        if (scoped > SYNC) {
            return scoped;
        }
        return override > 0 ? override : minecraftScale();
    }

    public static int width() {
        Window window = Minecraft.getInstance().getWindow();
        return Math.max(1, Math.round(window.getGuiScaledWidth() * (float) minecraftScale() / scale()));
    }

    public static int height() {
        Window window = Minecraft.getInstance().getWindow();
        return Math.max(1, Math.round(window.getGuiScaledHeight() * (float) minecraftScale() / scale()));
    }

    public static float renderScale() {
        return scale() / (float) minecraftScale();
    }

    public static float toOreX(float guiX) {
        return guiX * minecraftScale() / (float) scale();
    }

    public static float toOreY(float guiY) {
        return guiY * minecraftScale() / (float) scale();
    }

    public static int maxScale() {
        Window window = Minecraft.getInstance().getWindow();
        int fit = window.calculateScale(Integer.MAX_VALUE, false);
        return Math.max(1, Math.min(maxCap(), fit));
    }

    public static int[] availableScales() {
        int max = maxScale();
        int[] scales = new int[max];
        for (int i = 0; i < max; i++) {
            scales[i] = i + 1;
        }
        return scales;
    }

    private static int maxCap() {
        if (maxCap > 0) {
            return maxCap;
        }
        try {
            Field field = Options.class.getDeclaredField("MAX_GUI_SCALE_INCLUSIVE");
            field.setAccessible(true);
            maxCap = Math.max(1, field.getInt(null));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOG.warn("[hiore] vanilla max GUI scale unavailable: {}", exception.toString());
            maxCap = FALLBACK_MAX;
        }
        return maxCap;
    }
}
