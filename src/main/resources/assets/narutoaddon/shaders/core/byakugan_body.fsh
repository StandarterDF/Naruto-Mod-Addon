#version 150

uniform float Time;
uniform float CameraY;
uniform float Fill;
uniform float Mode;
uniform vec2 Viewport;
uniform vec4 ColorModulator;
uniform sampler2D OwnDepth;

in vec4 vertexColor;
in vec3 viewPos;
in vec3 viewNormal;
in vec3 relPos;

out vec4 fragColor;

void main() {
    vec3 normal = normalize(viewNormal);
    vec3 viewDir = normalize(-viewPos);
    // 1 when a face looks straight at the camera, 0 when it is edge-on. Keep the shading gentle:
    // a blocky model has one flat normal per cube face, so a strong rim turns it into a patchwork
    // of white and dark squares instead of a single readable chams body.
    float facing = clamp(abs(dot(normal, viewDir)), 0.0, 1.0);
    float rim = pow(1.0 - facing, 2.0);

    // Slow chakra current rising along the body, attached to world height so it stays on the
    // creature while the camera moves.
    float worldY = relPos.y + CameraY;
    float flow = 0.90
            + 0.06 * sin(worldY * 5.5 - Time * 1.8)
            + 0.04 * sin(worldY * 13.0 + Time * 1.1 + relPos.x * 2.4 + relPos.z * 2.4);

    float body = mix(Fill, 1.0, rim * 0.45);
    vec3 tint = mix(vertexColor.rgb, vec3(1.0), rim * 0.12);
    vec3 colour = tint * (0.92 + 0.18 * rim) * flow * ColorModulator.rgb;
    float alpha = vertexColor.a * body * flow * ColorModulator.a;
    if (alpha < 0.002) {
        discard;
    }
    if (Mode > 0.5) {
        // The scratch target holds the nearest shell depth per pixel (written with the same bias by
        // the depth prepass). Only that nearest layer may draw: a far leg behind the near one, or an
        // inner cube behind clothes or a hat, is hidden by the creature itself, not by a wall, and
        // must not be painted as bright chams through it.
        float own = texture(OwnDepth, gl_FragCoord.xy / Viewport).r;
        if (gl_FragCoord.z > own + 2.0e-6) {
            discard;
        }
    }
    fragColor = vec4(colour, alpha);
}
