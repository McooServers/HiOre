package dev.hiore.adapter262;

import dev.hiore.components.SvgDocument;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared client-thread cache. Extract only submits a request. Upload and eviction run between frames. */
final class SvgTextureCache {
    private static final Logger LOG = LoggerFactory.getLogger("hiore-svg");
    private static final int PIXEL_BUDGET = 4096 * 4096;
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

    static Identifier request(SvgDocument svg, int width, int height, int color) {
        Entry free = null;
        Entry best = null;
        int distance = Integer.MAX_VALUE;
        boolean pending = false;
        for (Entry e : SLOTS) {
            if (e.svg == null) {
                free = e;
            } else if (e.svg == svg && e.color == color) {
                int delta = Math.abs(e.width - width) + Math.abs(e.height - height);
                if (delta == 0) {
                    e.used = tick;
                    if (e.ready) {
                        return e.id;
                    }
                    pending = true;
                } else if (e.ready && delta < distance) {
                    distance = delta;
                    best = e;
                }
            }
        }
        if (!pending && free != null) {
            free.svg = svg;
            free.width = width;
            free.height = height;
            free.color = color;
            free.used = tick;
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
            if (tick - e.used > 100) {
                e.release(manager);
            } else if (!e.ready && !e.failed && uploads < 8 && makeRoom(manager, e.width * e.height)) {
                uploads++;
                try {
                    e.upload(manager);
                } catch (RuntimeException error) {
                    e.failed = true;
                    LOG.warn("SVG upload failed for {}", e.id, error);
                }
            }
        }
    }

    private static boolean makeRoom(TextureManager manager, int area) {
        while (pixels + area > PIXEL_BUDGET) {
            Entry oldest = null;
            for (Entry e : SLOTS) {
                if (e.ready && e.used < tick - 1 && (oldest == null || e.used < oldest.used)) {
                    oldest = e;
                }
            }
            if (oldest == null) {
                return false;
            }
            oldest.release(manager);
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

        void upload(TextureManager manager) {
            int[] data = svg.rasterize(width, height, color);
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
