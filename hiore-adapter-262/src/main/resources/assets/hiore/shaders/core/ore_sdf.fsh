#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

in vec4 vertexColor;
in vec2 localPos;
flat in vec2 halfSize;
flat in vec2 shapeParams;

out vec4 fragColor;

float boxDistance(vec2 p, vec2 extent, float radius) {
    float r = clamp(radius, 0.0, min(extent.x, extent.y));
    vec2 q = abs(p) - extent + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float coverage(float distanceToEdge, float aa) {
    return 1.0 - smoothstep(-aa, aa, distanceToEdge);
}

float strokeCoverage(float dist, float aa, float width) {
    if (width >= min(halfSize.x, halfSize.y)) return coverage(dist, aa);
    return coverage(dist, aa) - coverage(dist + width, aa);
}

#ifdef PANEL_MATERIAL
uniform sampler2D Sampler0; // RGBA8_UNORM parameter table, see PanelTable
uniform sampler2D Sampler1; // optional panel image

uint word(int row, int column) {
    uvec4 c = uvec4(round(texelFetch(Sampler0, ivec2(column, row), 0) * 255.0));
    return (c.a << 24u) | (c.r << 16u) | (c.g << 8u) | c.b;
}

float scalar(int row, int column) {
    return uintBitsToFloat(word(row, column));
}

vec4 premultiply(vec4 rgba) {
    return vec4(rgba.rgb * rgba.a, rgba.a);
}

vec4 paint(int row, int column) {
    return premultiply(texelFetch(Sampler0, ivec2(column, row), 0));
}

vec4 over(vec4 front, vec4 back) {
    return front + back * (1.0 - front.a);
}

vec4 gradient(int row, inout int cursor, float t) {
    int count = int(word(row, cursor));
    int first = cursor + 1;
    cursor = first + count * 2;
    float a = scalar(row, first);
    vec4 left = paint(row, first + 1);
    for (int i = 1; i < count; ++i) {
        float b = scalar(row, first + 2 * i);
        vec4 right = paint(row, first + 2 * i + 1);
        if (t <= b) return mix(left, right, clamp((t - a) / (b - a), 0.0, 1.0));
        a = b;
        left = right;
    }
    return left;
}

vec4 material(int row, vec2 p, vec2 uv) {
    vec4 result = vec4(0.0);
    int count = int(word(row, 0));
    int cursor = 1;
    for (int i = 0; i < count; ++i) {
        int kind = int(word(row, cursor++));
        vec4 layer = vec4(0.0);
        if (kind == 1) {
            layer = paint(row, cursor++);
        } else if (kind == 2) {
            vec2 axis = vec2(scalar(row, cursor), scalar(row, cursor + 1));
            cursor += 2;
            float t = 0.5 + 0.5 * dot(p, axis) / dot(halfSize, abs(axis));
            layer = gradient(row, cursor, t);
        } else if (kind == 3) {
            vec2 light = vec2(scalar(row, cursor), scalar(row, cursor + 1));
            vec2 axes = vec2(scalar(row, cursor + 2), scalar(row, cursor + 3));
            float intensity = scalar(row, cursor + 4);
            float falloff = scalar(row, cursor + 5);
            cursor += 6;
            float t = clamp(length((uv - light) / axes), 0.0, 1.0);
            layer = gradient(row, cursor, 1.0 - pow(1.0 - t, falloff));
            layer *= min(intensity, 1.0 / max(layer.a, 0.000001));
        } else if (kind == 4) {
            float opacity = scalar(row, cursor++);
            if (shapeParams.y > 0.0) {
                layer = premultiply(textureLod(Sampler1, clamp(uv, 0.0, 1.0), 0.0)) * opacity;
            }
        }
        result = over(layer, result);
    }
    return result;
}

void shadows(int row, vec2 p, float aa, out vec4 outer, out vec4 inner) {
    outer = vec4(0.0);
    inner = vec4(0.0);
    int count = int(word(row, 0));
    for (int i = 0; i < count; ++i) {
        int base = 1 + 6 * i;
        bool inset = word(row, base) != 0u;
        vec2 offset = vec2(scalar(row, base + 1), scalar(row, base + 2));
        float blur = max(aa, scalar(row, base + 3));
        float spread = scalar(row, base + 4) * (inset ? -1.0 : 1.0);
        vec2 extent = halfSize + spread;
        float mask = 0.0;
        if (min(extent.x, extent.y) > 0.0) {
            float d = boxDistance(p - offset, extent, shapeParams.x + spread);
            mask = coverage(d, blur);
        }
        vec4 color = paint(row, base + 5);
        if (inset) inner = over(color * (1.0 - mask), inner);
        else outer = over(color * mask, outer);
    }
}
#endif

void main() {
    vec2 p = localPos - halfSize;
    float dist = boxDistance(p, halfSize, shapeParams.x);
#ifdef PANEL_MATERIAL
    float aa = max(0.5 * fwidth(dist), 0.0001);
    float mask = coverage(dist, aa);
    ivec3 rows = ivec3(round(vertexColor.rgb * 255.0));
    vec4 outer;
    vec4 inner;
    shadows(rows.b, p, aa, outer, inner);
    vec4 result = outer * (1.0 - mask);
    if (mask > 0.0) {
        vec2 uv = localPos / (2.0 * halfSize);
        vec4 body = over(inner, material(rows.r, p, uv));
        float width = scalar(rows.g, 0);
        if (width > 0.0) {
            float fraction = strokeCoverage(dist, aa, width) / mask;
            body = over(paint(rows.g, 1) * fraction, body);
        }
        result += mask * body;
    }
    if (result.a <= 0.0) discard;
    // GUI blending expects straight alpha. Apply parent opacity once to the whole stack.
    fragColor = vec4(result.rgb / result.a, result.a * vertexColor.a) * ColorModulator;
#else
    float aa = max(fwidth(dist), 0.75);
    float mask = shapeParams.y > 0.0 ? strokeCoverage(dist, aa, shapeParams.y) : coverage(dist, aa);
    if (mask <= 0.0) discard;
    fragColor = vec4(vertexColor.rgb, vertexColor.a * mask) * ColorModulator;
#endif
}
