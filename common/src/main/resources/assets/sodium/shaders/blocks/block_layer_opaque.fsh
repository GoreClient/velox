#version 330 core
// Modified by Velox (a fork of Celeritas), 2026-12-17: texture tiling of greedy-merged quads (VELOX_GREEDY).

#ifdef LEGACY
#extension GL_EXT_gpu_shader4 : require
#endif

#import <sodium:include/fog.glsl>
#import <sodium:include/terrain_sampling.glsl>

in vec4 v_Color;
in vec4 v_RdhFactor;
in vec2 v_QuadCoord;
in vec2 v_TexCoord;
#ifdef VELOX_GREEDY
in vec4 v_VeloxTile;
#endif

#if defined(USE_FOG) && defined(USE_CHUNK_FADE_IN)
in float v_ChunkFade;
#endif

in float v_MaterialMipBias;
#ifdef USE_FRAGMENT_DISCARD
in float v_MaterialAlphaCutoff;
#endif

#if defined(USE_FOG_POSTMODERN)
in float v_SphericalFragDistance;
in float v_CylindricalFragDistance;
#elif defined(USE_FOG)
in float v_FragDistance;
#endif

uniform sampler2D u_BlockTex; // The block texture

#ifdef VELOX_VIGNETTE
uniform sampler2D u_VeloxVignetteTex;
uniform vec4 u_VeloxVignette; // colour, on/off
uniform vec4 u_VeloxVignetteScale; // 1 / window size
#endif

#ifndef LEGACY
out vec4 fragColor; // The output fragment for the color framebuffer
#else
#define fragColor gl_FragColor
#endif

void main() {
#ifdef VELOX_GREEDY
    // Velox: a greedy-merged quad repeats its texture rectangle (origin in v_TexCoord, size in v_VeloxTile.zw). The
    // derivatives come from the unwrapped tiling coordinate, so mip selection doesn't jump at each repeat.
    vec2 tileDx = dFdx(v_VeloxTile.xy) * v_VeloxTile.zw;
    vec2 tileDy = dFdy(v_VeloxTile.xy) * v_VeloxTile.zw;
    vec4 diffuseColor;

    if (v_VeloxTile.z > 0.0) {
        vec2 uv = v_TexCoord + min(fract(v_VeloxTile.xy), vec2(0.99999)) * v_VeloxTile.zw;
        diffuseColor = _velox_sample_terrain_grad(u_BlockTex, uv, tileDx, tileDy, v_MaterialMipBias);
    } else {
        diffuseColor = _sample_terrain(u_BlockTex, v_TexCoord, v_MaterialMipBias);
    }
#else
    vec4 diffuseColor = _sample_terrain(u_BlockTex, v_TexCoord, v_MaterialMipBias);
#endif

#ifdef USE_FRAGMENT_DISCARD
    if (diffuseColor.a < v_MaterialAlphaCutoff) {
        discard;
    }
#endif

    vec4 m_color = v_Color;
    // Apply correction factor to make the resulting color very close to what true bilinear interpolation would obtain
    // min(x, y) * (1 - max(x, y)) == min(x, y) - (x * y)
    float correctionWeight = min(v_QuadCoord.x, v_QuadCoord.y)
            - (v_QuadCoord.x * v_QuadCoord.y);
    m_color += v_RdhFactor * correctionWeight;

    // Apply per-vertex color. AO shade is applied ahead of time on the CPU.
    diffuseColor *= m_color;

#ifdef USE_FOG

#if defined(USE_CHUNK_FADE_IN)
    // Make chunk fade in over a short duration
    if (v_ChunkFade < 1.0) {
        diffuseColor = vec4(mix(_fogBackground(u_FogColor), diffuseColor.rgb, v_ChunkFade), diffuseColor.a);
    }
#endif

#if defined(USE_FOG_POSTMODERN)
    if (v_SphericalFragDistance <= u_EnvFogStart && v_CylindricalFragDistance <= u_RenderDistFogStart) {
        fragColor = diffuseColor;
    } else {
        fragColor = _blendFog(diffuseColor,
                              _linearFogValue(v_SphericalFragDistance, u_EnvFogStart, u_EnvFogEnd),
                              _linearFogValue(v_CylindricalFragDistance, u_RenderDistFogStart, u_RenderDistFogEnd),
                              u_FogColor);
    }
#else // Legacy fog
    float fragDistance;
    if (u_FogShape == FOG_SHAPE_PLANAR) {
        fragDistance = gl_FragCoord.z / gl_FragCoord.w;
    } else {
        fragDistance = v_FragDistance;
    }
#if defined(USE_FOG_EXP2)
    fragColor = _exp2Fog(diffuseColor, fragDistance, u_FogColor, u_FogDensity);
#elif defined(USE_FOG_EXP)
    fragColor = _expFog(diffuseColor, fragDistance, u_FogColor, u_FogDensity);
#elif defined(USE_FOG_SMOOTH)
    fragColor = _linearFog(diffuseColor, fragDistance, u_FogColor, u_FogStart, u_FogEnd);
#endif
#endif

#else // No fog
    fragColor = diffuseColor;
#endif

#ifdef VELOX_VIGNETTE
    // Velox: what the game blends over the finished image, dst * (1 - texel * colour), applied before the write
    if (u_VeloxVignette.w > 0.0) {
        vec2 vignetteUv = gl_FragCoord.xy * u_VeloxVignetteScale.xy;
        fragColor.rgb *= 1.0 - texture(u_VeloxVignetteTex, vec2(vignetteUv.x, 1.0 - vignetteUv.y)).rgb * u_VeloxVignette.rgb;
    }
#endif
}
