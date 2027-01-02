package dev.hiore.adapter262;

import net.minecraft.client.renderer.texture.DynamicTexture;

import java.util.Arrays;

/** Per-context geometry only. All text runs in the extraction share the same backing storage. */
final class TextGlyphTable {
    private static final int FIELDS = 10;
    private static final int ROW = 64 * FIELDS;
    private int[] values = new int[ROW];
    private int size;
    private boolean dirty;
    private DynamicTexture texture;

    void begin() { size = 0; }

    int size() { return size / FIELDS; }

    void append(TextEffectState.Quad glyph, int scale) {
        if (size == values.length) values = Arrays.copyOf(values, size * 2);
        put(glyph.x * scale);
        put(glyph.y * scale);
        put(glyph.ux * scale);
        put(glyph.uy * scale);
        put(glyph.vx * scale);
        put(glyph.vy * scale);
        put(glyph.u0);
        put(glyph.v0);
        put(glyph.u1);
        put(glyph.v1);
    }

    private void put(float value) {
        int bits = Float.floatToRawIntBits(value);
        if (values[size] != bits) {
            values[size] = bits;
            dirty = true;
        }
        size++;
    }

    /** Only called from GUI mesh preparation, after all runs have been extracted. */
    DynamicTexture texture() {
        if (texture == null || texture.getPixels().getHeight() < values.length / ROW) {
            close();
            texture = new DynamicTexture("HiOre glyph geometry", ROW, values.length / ROW, false);
            dirty = true;
        }
        if (dirty) {
            var pixels = texture.getPixels();
            for (int i = 0; i < size; ++i) pixels.setPixel(i % ROW, i / ROW, values[i]);
            texture.upload();
            dirty = false;
        }
        return texture;
    }

    void close() {
        if (texture != null) texture.close();
        texture = null;
    }
}
