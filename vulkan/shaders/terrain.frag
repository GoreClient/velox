#version 460
// Terrain. Ported to Vulkan from block_layer_opaque.fsh and its includes in Velox, a fork of Celeritas (LGPL-3.0-only).
// Modified for Gore Client, 2026-12-24: specialization constants instead of defines, and the game's alpha test in the shader.
#extension GL_EXT_scalar_block_layout : require
#extension GL_EXT_nonuniform_qualifier : require
// bit 0: cutout; bits 1-3: alpha test (0 off, else Vulkan's compare number, 7 = never); bits 4-5: fog (1 linear, 2 exp, 3 exp2); bit 6: fade in; bits 7-8: vignette (1 as it is, 2 its root)
layout(constant_id = 1) const uint F = 0;
#define CUTOUT ((F & 1u) != 0u)
#define ALPHA_FUNC ((F >> 1) & 7u)
#define FOG ((F >> 4) & 3u)
#define FADE ((F & 64u) != 0u)
#define SHADE ((F >> 7) & 3u)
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
layout(location = 0) in vec4 inColor;
layout(location = 1) in vec3 inRdh;
layout(location = 2) in vec2 inCorner;
layout(location = 3) in vec2 inUv;
layout(location = 4) in float inDistance;
layout(location = 5) flat in float inFade;
layout(location = 6) flat in uint inMaterial;
layout(location = 0) out vec4 outColor;
const float CUTOFF[4] = float[](0.0, 0.01, 0.1, 0.5);
void main() {
    vec4 c = texture(textures[tex & 0xffffu], inUv, (inMaterial & 1u) != 0u ? 0.0 : -4.0);
    if (CUTOUT && c.a < CUTOFF[(inMaterial >> 1) & 3u]) discard;
    // Close to what true bilinear interpolation over the quad would give.
    vec4 light = inColor;
    if ((inMaterial & 128u) != 0u) light.rgb += inRdh * (min(inCorner.x, inCorner.y) - inCorner.x * inCorner.y);
    c *= light;
    float alphaRef = float(fogColor.y >> 16) / 65535.0;
    bool pass = true;
    switch (ALPHA_FUNC) {
        case 1u: pass = c.a < alphaRef; break;
        case 2u: pass = c.a == alphaRef; break;
        case 3u: pass = c.a <= alphaRef; break;
        case 4u: pass = c.a > alphaRef; break;
        case 5u: pass = c.a != alphaRef; break;
        case 6u: pass = c.a >= alphaRef; break;
        case 7u: pass = false; break;
    }
    if (!pass) discard;
    if (FOG != 0u) {
        vec3 fogColor = vec3(unpackUnorm2x16(fogColor.x), float(fogColor.y & 0xffffu) / 65535.0);
        if (FADE && inFade < 1.0) c.rgb = mix(fogColor, c.rgb, inFade);
        if (FOG == 1u && (inMaterial & 256u) == 0u) {
            // Too near for it.
        } else if (FOG == 1u) {
            vec2 fog = vec2(fog & 0xffffu, fog >> 16) - 8192.0;
            float f = inDistance <= fog.x ? 0.0 : inDistance >= fog.y ? 1.0 : smoothstep(fog.x, fog.y, inDistance);
            c.rgb = mix(c.rgb, fogColor, f);
        } else {
            float d = inDistance * uintBitsToFloat(fog);
            c.rgb = mix(fogColor, c.rgb, clamp(FOG == 2u ? 1.0 / exp(d) : 1.0 / exp2(d * d), 0.0, 1.0));
        }
    }
    if (SHADE != 0u) {
        // The numbers come ready to use: unpacking them here cost more than the darkening.
        vec3 v = 1.0 - textureLod(textures[uint(packed) >> 16], gl_FragCoord.xy * scale, 0.0).rgb * shade;
        c.rgb = clamp(c.rgb, 0.0, 1.0) * (SHADE == 1u ? v : sqrt(v));
    }
    outColor = c;
}
