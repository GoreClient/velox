#version 460
// Terrain. Ported to Vulkan from block_layer_opaque.vsh and its includes in Velox, a fork of Celeritas (LGPL-3.0-only).
// Modified for Gore Client, 2026-12-24: region origins and fade starts come from a table, everything else from push constants.
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_buffer_reference_uvec2 : require
#extension GL_EXT_scalar_block_layout : require
#extension GL_EXT_nonuniform_qualifier : require
layout(constant_id = 0) const uint FADE_TIME = 0; // 0 = nothing is fading in; tenths of a millisecond
struct Region { ivec3 origin; uint pad; uint start[256]; };
layout(buffer_reference, scalar, buffer_reference_align = 16) readonly buffer Regions { Region r[]; };
layout(push_constant, scalar) uniform Push {
    mat4 mvp;
    int cameraX;
    int packed;     // the camera's y | picture of the vignette << 16
    int cameraZ;
    vec3 fraction;
    uvec2 fogColor; // red, green, blue, alpha reference in 16 bits each
    uint fog;       // start and end as whole numbers + 8192, or density
    uint tex;       // atlas | light map << 16
    uvec2 regions;
    uint now;       // tenths of a millisecond
    float shade;    // vignette: its colour, a grey
    vec2 scale;     // 1 / window size
};
layout(set = 0, binding = 0) uniform sampler2D textures[];
layout(location = 0) in vec3 inPos;
layout(location = 1) in vec4 inColor;
layout(location = 2) in vec2 inUv;
layout(location = 3) in uint inBits; // material 0-7, section 8-15, block light 16-23, sky light 24-31
layout(location = 4) in vec4 inRdh;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec3 outRdh;
layout(location = 2) out vec2 outCorner;
layout(location = 3) out vec2 outUv;
layout(location = 4) out float outDistance;
layout(location = 5) flat out float outFade;
layout(location = 6) flat out uint outMaterial; // bits 0-6 material, 7 the light is uneven, 8 linear fog reaches the section
// Grass sides are drawn twice in the same place, by two pipelines.
invariant gl_Position;
void main() {
    uint section = (inBits >> 8) & 255u;
    Regions table = Regions(regions);
    vec3 offset = vec3(table.r[gl_InstanceIndex].origin - ivec3(cameraX, bitfieldExtract(packed, 0, 16), cameraZ)) - fraction + vec3((uvec3(section) >> uvec3(5u, 0u, 2u)) & uvec3(7u, 3u, 7u)) * 16.0;
    vec3 position = inPos + offset;
    vec4 p = mvp * vec4(position, 1.0);
    gl_Position = vec4(p.xy, (p.z + p.w) * 0.5, p.w); // OpenGL's depth range, as in fixed.vert
    outDistance = length(position);
    vec2 light = vec2((uvec2(inBits) >> uvec2(16u, 24u)) & 255u);
    vec4 lit = textureLod(textures[tex >> 16], clamp(light / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)), 0.0);
    outColor = inColor * lit;
    outRdh = inRdh.rgb * 2.0 * lit.rgb; // the corners of a block's quad never differ in alpha
    uint corner = uint(gl_VertexIndex) & 3u;
    outCorner = vec2(corner >= 2u ? 1.0 : 0.0, corner == 1u || corner == 2u ? 1.0 : 0.0);
    outUv = inUv;
    // What the fragment shader can leave out, the same for all corners of a quad.
    outMaterial = inBits & 127u;
    if (inRdh.rgb != vec3(0.0)) outMaterial |= 128u;
    vec3 far = max(abs(offset - 2.0), abs(offset + 18.0)); // blocks may reach out of their section a little
    float fogStart = max(float(fog & 0xffffu) - 8192.0, 0.0);
    if (dot(far, far) > fogStart * fogStart) outMaterial |= 256u;
    outFade = 1.0;
    if (FADE_TIME != 0u) {
        uint start = table.r[gl_InstanceIndex].start[section];
        if (start != 0u) {
            int age = int(now - start); // a start just after "now" counts as zero, a very old one as finished
            outFade = age < 0 && age > -100000 ? 0.0 : uint(age) >= FADE_TIME ? 1.0 : float(age) / float(FADE_TIME);
        }
    }
}
