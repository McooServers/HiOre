#version 330
in vec2 point;
flat in vec4 tint;
flat in ivec4 params;
out vec4 fragColor;

#ifdef STROKE_PATH
uniform sampler2D Sampler0;
float field(int i, int j) {
    uvec4 b = uvec4(round(texelFetch(Sampler0, ivec2(j, i), 0) * 255.0));
    return uintBitsToFloat((b.a << 24u) | (b.r << 16u) | (b.g << 8u) | b.b);
}
float cross2(vec2 a, vec2 b) { return a.x*b.y - a.y*b.x; }
float distanceToStroke(float aa) {
    float h = float(params.x) / 16.0;
    float limit = float(params.y) / 128.0;
    float distanceToPath = aa;
    float pad = aa + max(1.0, limit)*h;
    for (int i = 0; i < params.z; ++i) {
        vec2 a = vec2(field(i, 0), field(i, 1));
        vec2 b = vec2(field(i, 2), field(i, 3));
        if (any(lessThan(point, min(a,b)-pad)) || any(greaterThan(point, max(a,b)+pad))) continue;
        vec2 p = point-a;
        float len = length(b-a);
        if (len <= 0.0) continue;
        vec2 v = (b-a)/len;
        float t = dot(p,v);
        float d = length(p-v*clamp(t, 0.0, len)) - h;
        int flags = int(field(i,6));
        if ((flags & 1) != 0) d = max(d,-t);
        if ((flags & 2) != 0) d = max(d,t-len);
        if ((flags & 4) != 0) {
            vec2 u = vec2(field(i,4),field(i,5));
            // The intersection of the two outer half-planes reaches h / cos(turn/2).
            float cosHalfSquared = 0.5*(1.0+dot(u,v));
            if (cosHalfSquared*limit*limit >= 1.0 && dot(p,u) > 0.0 && t < 0.0) {
                d = min(d, max(abs(cross2(p,u)),abs(cross2(p,v))) - h);
            }
        }
        distanceToPath = min(distanceToPath,d);
        if (distanceToPath <= -aa) break;
    }
    return distanceToPath;
}
#else
float distanceToStroke(float aa) {
    float radius = float(params.x) / 8.0;
    float h = abs(float(params.y)) / 16.0;
    float start = radians(float(params.z) / 64.0);
    float sweep = radians(float(params.w) / 64.0);
    float ring = abs(length(point) - radius) - h;
    if (abs(params.w) >= 23040) return ring;
    vec2 u = vec2(cos(start),sin(start));
    vec2 v = vec2(cos(start+sweep),sin(start+sweep));
    vec2 sides = vec2(dot(point,vec2(u.y,-u.x)), dot(point,vec2(-v.y,v.x))) * sign(sweep);
    float cut = abs(params.w) <= 11520 ? max(sides.x,sides.y) : min(sides.x,sides.y);
    float d = max(ring,cut);
    if (params.y > 0) d = min(d,min(length(point-u*radius),length(point-v*radius))-h);
    return d;
}
#endif

void main() {
    float aa = max(0.0001, 0.5*max(length(dFdx(point)),length(dFdy(point))));
    float d = distanceToStroke(aa);
    if (d >= aa) discard;
    fragColor = vec4(tint.rgb,tint.a * (1.0-smoothstep(-aa,aa,d)));
}
