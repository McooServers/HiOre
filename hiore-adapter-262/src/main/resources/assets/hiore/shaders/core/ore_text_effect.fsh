#version 330

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
in vec2 uv;
flat in vec4 tint;
flat in ivec2 span;
flat in float effect;
flat in int grayscale;
out vec4 fragColor;

// Same lossless RGBA8 storage convention as ore_stroke. One row holds 64 affine glyphs.
float field(int i, int j) {
    ivec2 slot = ivec2((i % 64) * 10 + j, i / 64);
    uvec4 b = uvec4(round(texelFetch(Sampler1, slot, 0) * 255.0));
    return uintBitsToFloat((b.a << 24u) | (b.r << 16u) | (b.g << 8u) | b.b);
}

float mask(vec2 p, vec4 cell) {
    if (any(lessThan(p, vec2(0.0))) || any(greaterThanEqual(p, vec2(1.0)))) return 0.0;
    vec4 value = textureLod(Sampler0, mix(cell.xy, cell.zw, p), 0.0);
    return grayscale != 0 ? value.r : value.a;
}

void main() {
    if (effect == 0.0) {
        vec4 ink = texture(Sampler0, uv);
        fragColor = tint * (grayscale != 0 ? ink.rrrr : ink);
        return;
    }

    float coverage = 0.0;
    float interior = 0.0;
    for (int i = span.x; i < span.x + span.y; ++i) {
        vec2 origin = vec2(field(i, 0), field(i, 1));
        mat2 edges = mat2(field(i, 2), field(i, 3), field(i, 4), field(i, 5));
        if (determinant(edges) == 0.0) continue;
        mat2 toLocal = inverse(edges);
        vec2 p = toLocal * (uv - origin);
        vec2 sx = toLocal[0];
        vec2 sy = toLocal[1];
        vec4 cell = vec4(field(i, 6), field(i, 7), field(i, 8), field(i, 9));
        float ink = mask(p, cell);
        if (effect < 0.0) {
            // Integer translation is in the mesh. Interpolate only the fractional screen pixel.
            int part = int(-effect) - 1;
            vec2 f = vec2(part % 256, part / 256) / 256.0;
            float a = ink;
            if (part != 0) {
                a = mix(mix(ink, mask(p - sx, cell), f.x),
                        mix(mask(p - sy, cell), mask(p - sx - sy, cell), f.x), f.y);
            }
            coverage = max(coverage, a);
        } else {
            // Dilate the union in physical pixels, then remove the original ink exactly once.
            interior = max(interior, ink);
            if (interior >= 1.0) discard;
            int radius = int(ceil(effect));
            for (int y = -radius; y <= radius && coverage < 1.0; ++y) {
                for (int x = -radius; x <= radius; ++x) {
                    float weight = min(1.0, effect + 1.0 - length(vec2(x, y)));
                    if (weight <= coverage) continue;
                    float a = mask(p + float(x) * sx + float(y) * sy, cell);
                    coverage = max(coverage, a * weight);
                }
            }
        }
    }
    fragColor = vec4(tint.rgb, tint.a * max(0.0, coverage - interior));
}
