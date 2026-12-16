#version 150

in vec3 Position;
in vec4 Color;
in vec3 Normal;

uniform mat4 ProjMat;
uniform mat4 ViewMat;
uniform float DepthBias;

out vec4 vertexColor;
out vec3 viewPos;
out vec3 viewNormal;
out vec3 relPos;

void main() {
    mat3 viewRot = mat3(ViewMat);
    viewPos = viewRot * Position;
    vec4 clip = ProjMat * vec4(viewPos, 1.0);
    // Pull the shell a hair towards the camera so a face sitting exactly on the creature's own
    // depth deterministically passes the visible (LEQUAL) pass and fails the occluded (GREATER) one.
    clip.z -= DepthBias * clip.w;
    gl_Position = clip;
    viewNormal = viewRot * Normal;
    relPos = Position;
    vertexColor = Color;
}
