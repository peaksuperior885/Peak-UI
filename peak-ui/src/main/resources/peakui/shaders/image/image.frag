#version 120

#include "/peakui/shaders/common/ui_corners.glsl"

uniform sampler2D uTexture;
uniform vec4 uTint;
uniform vec2 uBoxSize;
uniform float uRadius;
varying vec2 vTexCoord;
varying vec2 vLocalPosition;

void main() {
    vec4 tex = texture2D(uTexture, vTexCoord);
    vec3 rgb = tex.rgb * uTint.rgb;
    float a = tex.a * uTint.a;

    if (uRadius > 0.001) {
        vec2 halfSize = uBoxSize * 0.5;
        float sdf = roundedBoxSDF(vLocalPosition, halfSize, uRadius);
        a *= 1.0 - smoothstep(0.0, 1.0, sdf);
    }

    gl_FragColor = vec4(rgb, a);
}