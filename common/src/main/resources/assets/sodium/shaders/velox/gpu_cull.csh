#version 430

// Velox (a fork of Celeritas), 2026-12-17: GPU-driven occlusion culling (-Dvelox.gpuCulling). One invocation per
// indirect draw command of one region: the command is copied to the output with instanceCount 1 if its section box
// may be visible behind the max-depth pyramid, or 0 if it is hidden. Mirrors org.taumc.velox.terrain.hiz.HiZMath;
// change both together.
//
// Phase 1 draws what passes; phase 2 runs after the pyramid is rebuilt and draws only what phase 1 dropped and now
// passes, so nothing is drawn twice and nothing hidden only by last frame's depth goes missing for a frame.

layout(local_size_x = 64) in;

struct DrawCommand {
    uint count;
    uint instanceCount;
    uint firstIndex;
    int baseVertex;
    uint baseInstance;
};

layout(std430, binding = 0) readonly buffer SourceCommands { DrawCommand u_Source[]; };
layout(std430, binding = 1) readonly buffer CommandSections { uint u_Sections[]; };
layout(std430, binding = 2) writeonly buffer OutputCommands { DrawCommand u_Output[]; };
layout(std430, binding = 3) readonly buffer PhaseOneCommands { DrawCommand u_PhaseOne[]; };

uniform int u_CommandCount;
uniform int u_Phase;
uniform vec3 u_RegionOffset;   // region origin minus the camera position the pyramid was drawn from
uniform mat4 u_ViewProj;       // the pyramid's view-projection, over positions relative to that camera
uniform sampler2D u_DepthPyramid;
uniform float u_ScreenWidth;
uniform float u_ScreenHeight;
uniform int u_PyramidLevels;
uniform float u_Grow;          // blocks to grow each box by (how far the camera moved since the pyramid was drawn)

const float DEPTH_EPSILON = 1.0 / 4194304.0;
const float MIN_W = 1.0e-3;

bool isHidden(vec3 boxMin, vec3 boxMax) {
    vec2 screenMin = vec2(1.0e30);
    vec2 screenMax = vec2(-1.0e30);
    float nearest = 1.0e30;
    vec2 screen = vec2(u_ScreenWidth, u_ScreenHeight);

    for (int corner = 0; corner < 8; corner++) {
        vec3 p = vec3((corner & 1) == 0 ? boxMin.x : boxMax.x,
                      (corner & 2) == 0 ? boxMin.y : boxMax.y,
                      (corner & 4) == 0 ? boxMin.z : boxMax.z);
        vec4 clip = u_ViewProj * vec4(p, 1.0);

        if (clip.w < MIN_W) {
            return false;
        }

        vec3 ndc = clip.xyz / clip.w;
        vec2 pixel = (ndc.xy * 0.5 + 0.5) * screen;
        screenMin = min(screenMin, pixel);
        screenMax = max(screenMax, pixel);
        nearest = min(nearest, ndc.z * 0.5 + 0.5);
    }

    if (screenMax.x < 0.0 || screenMax.y < 0.0 || screenMin.x >= screen.x || screenMin.y >= screen.y || nearest >= 1.0) {
        return false;
    }

    screenMin = max(screenMin, vec2(0.0));
    screenMax = min(screenMax, screen - 1.0);

    // Level k of the GPU pyramid has texels of 2^(k+1) pixels. Pick the finest level where the rectangle spans at most
    // two texels along each axis, so at most 3 x 3 texels are read.
    float extent = max(screenMax.x - screenMin.x, screenMax.y - screenMin.y);
    int level = 0;

    while (level < u_PyramidLevels - 1 && extent > 2.0 * float(2 << level)) {
        level++;
    }

    float texel = float(2 << level);
    ivec2 size = textureSize(u_DepthPyramid, level);
    ivec2 t0 = min(ivec2(screenMin / texel), size - 1);
    ivec2 t1 = min(ivec2(screenMax / texel), size - 1);
    float farthest = 0.0;

    for (int y = t0.y; y <= t1.y; y++) {
        for (int x = t0.x; x <= t1.x; x++) {
            farthest = max(farthest, texelFetch(u_DepthPyramid, ivec2(x, y), level).r);
        }
    }

    return nearest > farthest + DEPTH_EPSILON;
}

void main() {
    uint index = gl_GlobalInvocationID.x;

    if (index >= uint(u_CommandCount)) {
        return;
    }

    DrawCommand command = u_Source[index];
    uint section = u_Sections[index];

    // LocalSectionIndex: x in bits 5..7, y in bits 0..1, z in bits 2..4; sections are 16 blocks.
    vec3 origin = u_RegionOffset + vec3(float((section >> 5) & 7u), float(section & 3u), float((section >> 2) & 7u)) * 16.0;
    bool visible = u_PyramidLevels == 0 || !isHidden(origin - u_Grow, origin + 16.0 + u_Grow);

    if (u_Phase == 2) {
        visible = visible && u_PhaseOne[index].instanceCount == 0u;
    }

    command.instanceCount = visible ? 1u : 0u;
    command.baseInstance = 0u;
    u_Output[index] = command;
}
