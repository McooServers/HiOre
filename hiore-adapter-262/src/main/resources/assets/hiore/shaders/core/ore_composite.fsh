#version 330
#moj_import <minecraft:dynamictransforms.glsl>
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 size = ColorModulator.xy;
    vec2 pixel = vec2(texCoord.x, 1.0-texCoord.y) * size;
    vec2 local = mat2(ModelViewMat) * (pixel - ModelViewMat[3].xy);
    float w = 1.0 - dot(ModelViewMat[2].xy, local);
    if (w <= 0.0) discard;
    vec2 uv = (vec2(ModelViewMat[0].z, ModelViewMat[1].z) + local/w) / size;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) discard;
    vec4 color = texture(InSampler, vec2(uv.x, 1.0-uv.y));
    if (ColorModulator.w > 0.0) color.a = 1.0;
    fragColor = color * ColorModulator.z;
}
