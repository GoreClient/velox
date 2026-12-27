#version 330 core
// Modified by Velox (a fork of Celeritas), 2026-12-17: per-region offsets by slot for page multidraw (VELOX_PAGE_SLOTS);
// tiling of greedy-merged quads (VELOX_GREEDY).

#ifdef LEGACY
#extension GL_EXT_gpu_shader4 : require
#endif

#import <sodium:include/fog.glsl>
#import <sodium:include/chunk_vertex.glsl>
#import <sodium:include/chunk_matrices.glsl>
#import <sodium:include/chunk_material.glsl>
#import <sodium:include/terrain_lighting.glsl>

// Avoid z-fighting between the solid and cutout copies of this program
invariant gl_Position;

out vec4 v_Color;
out vec4 v_RdhFactor;
out vec2 v_QuadCoord;
out vec2 v_TexCoord;
#ifdef VELOX_GREEDY
out vec4 v_VeloxTile;
#endif

#if defined(USE_FOG) && defined(USE_CHUNK_FADE_IN)
out float v_ChunkFade;
#endif

out float v_MaterialMipBias;
#ifdef USE_FRAGMENT_DISCARD
out float v_MaterialAlphaCutoff;
#endif

#if defined(USE_FOG_POSTMODERN)
out float v_SphericalFragDistance;
out float v_CylindricalFragDistance;
#elif defined(USE_FOG)
out float v_FragDistance;
#endif

uniform vec3 u_RegionOffset;

#ifdef VELOX_PAGE_SLOTS
// Velox: camera-relative offset of each region in the page being drawn, by region slot (zero for per-region draws,
// which set u_RegionOffset instead; adding 0.0 leaves the result bit-identical)
uniform vec3 u_VeloxRegionOffsets[VELOX_PAGE_SLOT_COUNT];
#endif

#if defined(USE_FOG) && defined(USE_CHUNK_FADE_IN)
uniform float celeritas_ChunkFade[REGION_SIZE];
#endif

void main() {
#ifdef VELOX_GREEDY
    _velox_tile = vec4(0.0);
#endif
    _vert_init();

    // Transform the chunk-local vertex position into world model space
    vec3 translation = u_RegionOffset + _get_draw_translation(_draw_id);
#ifdef VELOX_PAGE_SLOTS
    translation += u_VeloxRegionOffsets[_velox_region_slot];
#endif
    vec3 position = _vert_position + translation;

#if defined(USE_FOG_POSTMODERN)
    v_SphericalFragDistance = getFragDistance(FOG_SHAPE_SPHERICAL, position);
    v_CylindricalFragDistance = getFragDistance(FOG_SHAPE_CYLINDRICAL, position);
#elif defined(USE_FOG)
    v_FragDistance = getFragDistance(u_FogShape, position);
#endif

    // Transform the vertex position into model-view-projection space
    gl_Position = u_ProjectionMatrix * u_ModelViewMatrix * vec4(position, 1.0);

    // Add the light color to the vertex color, and pass the texture coordinates to the fragment shader
    vec4 lightColor = _light_color(_vert_tex_light_coord);
    v_Color = _vert_color * lightColor;
    v_RdhFactor = _vert_lit_rdh_factor(lightColor);

    int corner = _vert_corner;
    v_QuadCoord = vec2(corner >= 2 ? 1.0 : 0.0,
            corner == 1 || corner == 2 ? 1.0 : 0.0);
    v_TexCoord = _vert_tex_diffuse_coord;
#ifdef VELOX_GREEDY
    v_VeloxTile = _velox_tile;
#endif

    v_MaterialMipBias = _material_mip_bias(_material_params);
#ifdef USE_FRAGMENT_DISCARD
    v_MaterialAlphaCutoff = _material_alpha_cutoff(_material_params);
#endif
#if defined(USE_FOG) && defined(USE_CHUNK_FADE_IN)
    v_ChunkFade = celeritas_ChunkFade[_draw_id];
#endif
}
