package dev.hiore.adapter262;

import dev.hiore.components.SvgDocument;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared client-thread cache. Uploads immediately on render-thread miss and falls back to tick prep. */
final class SvgTextureCache {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-svg");
    private static final int PIXEL_BUDGET = 4096 * 4096;
    private static final long EVICT_IDLE_TICKS = 6000;
    private static final int MAX_TICK_UPLOADS = 64;
    private static final Entry[] SLOTS = new Entry[256];
    private static int pixels;
    private static long tick;

    static {
        for (int i = 0; i < SLOTS.length; i++) {
            SLOTS[i] = new Entry(Identifier.fromNamespaceAndPath("hiore", "svg/cache_" + i));
        }
    }

    private SvgTextureCache() {
    }

    static void invalidate(Minecraft client) {
        for (Entry entry : SLOTS) {
            if (entry.svg != null) entry.release(client.getTextureManager());
        }
    }

    static int physicalSize(float logical, int gui, double scale) {
        return Math.clamp(Math.round(logical * gui * scale), 1, 4096);
    }

    static boolean ready(SvgDocument svg, int size, int color) {
        for (Entry e : SLOTS) {
            if (e.ready && e.svg == svg && e.width == size && e.height == size && e.color == color) {
                e.used = tick;
                return true;
            }
        }
        return false;
    }

    static Identifier request(SvgDocument svg, int width, int height, int color, int[] prepared) {
        Entry free = null;
        Entry exactPending = null;
        Entry best = null;
        int distance = Integer.MAX_VALUE;
        for (Entry e : SLOTS) {
            if (e.svg == null) {
                if (free == null) {
                    free = e;
                }
            } else if (e.svg == svg && e.color == color) {
                int delta = Math.abs(e.width - width) + Math.abs(e.height - height);
                if (delta == 0) {
                    e.used = tick;
                    if (e.ready) {
                        return e.id;
                    }
                    if (e.failed) {
                        return null;
                    }
                    exactPending = e;
                } else if (e.ready && delta < distance) {
                    distance = delta;
                    best = e;
                }
            }
        }
        Entry target = exactPending;
        Minecraft client = Minecraft.getInstance();
        TextureManager manager = (client != null && client.isSameThread()) ? client.getTextureManager() : null;
        if (target == null) {
            if (free == null && manager != null) {
                free = evictOldest(manager, null);
            }
            if (free != null) {
                free.svg = svg;
                free.width = width;
                free.height = height;
                free.color = color;
                free.used = tick;
                target = free;
            }
        }
        if (target != null && !target.ready && !target.failed && manager != null
                && makeRoom(manager, width * height, target)) {
            try {
                target.upload(manager, prepared);
                return target.id;
            } catch (RuntimeException error) {
                target.failed = true;
                LOG.warn("SVG upload failed for {}", target.id, error);
            }
        }
        return best == null ? null : best.id;
    }

    static void prepare(Minecraft client) {
        tick++;
        var manager = client.getTextureManager();
        int uploads = 0;
        for (Entry e : SLOTS) {
            if (e.svg == null) {
                continue;
            }
            if (tick - e.used > EVICT_IDLE_TICKS) {
                e.release(manager);
            } else if (!e.ready && !e.failed && uploads < MAX_TICK_UPLOADS
                    && makeRoom(manager, e.width * e.height, e)) {
                uploads++;
                try {
                    e.upload(manager, null);
                } catch (RuntimeException error) {
                    e.failed = true;
                    LOG.warn("SVG upload failed for {}", e.id, error);
                }
            }
        }
    }

    private static Entry evictOldest(TextureManager manager, Entry preserve) {
        Entry oldest = null;
        for (Entry e : SLOTS) {
            if (e != preserve && e.ready && e.used <= tick && (oldest == null || e.used < oldest.used)) {
                oldest = e;
            }
        }
        if (oldest != null) {
            oldest.release(manager);
        }
        return oldest;
    }

    private static boolean makeRoom(TextureManager manager, int area, Entry preserve) {
        while (pixels + area > PIXEL_BUDGET) {
            if (evictOldest(manager, preserve) == null) {
                return false;
            }
        }
        return true;
    }

    private static final class Entry {
        private final Identifier id;
        private SvgDocument svg;
        private int width;
        private int height;
        private int color;
        private long used;
        private boolean ready;
        private boolean failed;

        Entry(Identifier id) {
            this.id = id;
        }

        void upload(TextureManager manager, int[] prepared) {
            int[] data = prepared == null ? svg.rasterize(width, height, color) : prepared;
            var texture = new DynamicTexture(id::toString, width, height, false);
            try {
                var image = texture.getPixels();
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        image.setPixel(x, y, data[y * width + x]);
                    }
                }
                texture.upload();
                manager.register(id, texture);
                ready = true;
                pixels += width * height;
            } finally {
                if (!ready) {
                    texture.close();
                }
            }
        }

        void release(TextureManager manager) {
            if (ready) {
                manager.release(id);
                pixels -= width * height;
            }
            ready = false;
            failed = false;
            svg = null;
        }
    }
}
