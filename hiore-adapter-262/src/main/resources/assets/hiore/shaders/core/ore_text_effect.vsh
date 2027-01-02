#version 330
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
layout(std140) uniform Projection { mat4 ProjMat; };

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in float LineWidth;

out vec2 uv;
flat out vec4 tint;
flat out ivec2 span;
flat out float effect;
flat out int grayscale;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    tint = Color * ColorModulator;
    uv = UV0;
    span = ivec2((UV1.x & 65535) | (UV1.y << 16), UV2.x & 65535);
    grayscale = UV2.y;
    effect = LineWidth;
}
