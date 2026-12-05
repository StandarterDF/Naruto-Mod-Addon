#version 150

uniform sampler2D Sampler0;
uniform vec2 Center;
uniform float Radius;
uniform float Aspect;
uniform float Strength;
uniform float Spin;
uniform float Pull;
uniform float Darken;

in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 d = texCoord0 - Center;
    d.x *= Aspect;

    float dist = length(d);
    if (dist >= Radius || Radius <= 0.0001) {
        fragColor = texture(Sampler0, texCoord0);
        return;
    }

    // Smooth falloff from 1.0 in the centre down to 0.0 at the Radius edge.
    float normDist = dist / Radius;
    float factor = 1.0 - smoothstep(0.0, 1.0, normDist);
    float swirlFactor = factor * factor;

    // 1. Twist (rotate around the centre). Spin keeps growing while the caster holds the technique,
    //    so the vortex never freezes on screen; Strength carries the direction and the fixed bite.
    float angle = (Strength + Spin) * swirlFactor;
    float s = sin(angle);
    float c = cos(angle);
    vec2 rotated = vec2(d.x * c - d.y * s, d.x * s + d.y * c);

    // 2. Pinch towards the centre (sampling further out squeezes the image inwards).
    float pullScale = mix(1.0, 1.0 + Pull * 1.5, swirlFactor);
    rotated *= pullScale;

    // 3. Undo the aspect correction before turning the offset back into uv space.
    rotated.x /= Aspect;
    vec2 uv = clamp(Center + rotated, vec2(0.001), vec2(0.999));

    // Slight chromatic aberration at the edge of the vortex.
    vec2 chromaOffset = normalize(d + vec2(0.0001)) * (0.004 * swirlFactor);
    chromaOffset.x /= Aspect;
    float r = texture(Sampler0, clamp(uv + chromaOffset, vec2(0.001), vec2(0.999))).r;
    float g = texture(Sampler0, uv).g;
    float b = texture(Sampler0, clamp(uv - chromaOffset, vec2(0.001), vec2(0.999))).b;
    vec3 col = vec3(r, g, b);

    // Darken the core of the vortex (the black hole in the very centre).
    float core = pow(factor, 3.0) * Darken;
    col *= (1.0 - clamp(core, 0.0, 0.95));

    fragColor = vec4(col, 1.0);
}
