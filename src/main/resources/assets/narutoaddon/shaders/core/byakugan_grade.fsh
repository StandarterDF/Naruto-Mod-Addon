#version 150

uniform sampler2D Sampler0;
uniform float Fade;

in vec2 texCoord0;
out vec4 fragColor;

const vec3 GRAY = vec3(0.299, 0.587, 0.114);
const vec3 RED_MATRIX = vec3(0.19, 0.176, 0.034);
const vec3 GREEN_MATRIX = vec3(0.108, 0.311, 0.041);
const vec3 BLUE_MATRIX = vec3(0.165, 0.323, 0.163);
const vec3 OFFSET = vec3(0.006, 0.012, 0.028);
const vec3 COLOR_SCALE = vec3(1.15);
const float SATURATION = 1.0;

void main() {
    vec4 texel = texture(Sampler0, texCoord0);

    // Cold desaturated grade, matching the old color_convolve parameters.
    vec3 graded = vec3(
            dot(texel.rgb, RED_MATRIX),
            dot(texel.rgb, GREEN_MATRIX),
            dot(texel.rgb, BLUE_MATRIX));
    graded = graded * COLOR_SCALE + OFFSET;
    float luma = dot(graded, GRAY);
    graded = mix(vec3(luma), graded, SATURATION);

    fragColor = vec4(mix(texel.rgb, graded, clamp(Fade, 0.0, 1.0)), texel.a);
}
