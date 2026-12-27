// Modified by Velox (a fork of Celeritas), 2026-12-17: region slot for page multidraw (VELOX_PAGE_SLOTS); 2026-12-17: tiling of greedy-merged quads (VELOX_GREEDY).
// The position of the vertex around the model origin
vec3 _vert_position;

// The block texture coordinate of the vertex
vec2 _vert_tex_diffuse_coord;

// The light texture coordinate of the vertex
ivec2 _vert_tex_light_coord;

// The color of the vertex
vec4 _vert_color;

// The "rdh factor" of the vertex, used when applying AO correction
vec4 _vert_rdh_factor;

// The index of the draw command which this vertex belongs to
uint _draw_id;

// The material bits for the primitive
uint _material_params;

#ifdef VELOX_PAGE_SLOTS
// Velox: the vertex's region slot in its geometry page (-Dvelox.pageMultidraw); with _draw_id it names the section
uint _velox_region_slot;
#endif

#ifdef VELOX_GREEDY
// Velox: a greedy-merged quad's tiling (-Dvelox.greedyMeshing): xy = the corner's tiling coordinate, in repeats of the
// texture rectangle; zw = the rectangle's size in texture coordinates (zero for quads that are not merged)
vec4 _velox_tile;
#endif

#define REGION_SIZE 256

uvec3 _get_relative_chunk_coord(uint pos) {
    // Packing scheme is defined by LocalSectionIndex
    return uvec3(pos) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u);
}

vec3 _get_draw_translation(uint pos) {
    return _get_relative_chunk_coord(pos) * vec3(16.0);
}

#import <sodium:generated/vertex_fetch.glsl>

vec4 _get_rdh_factor() {
#ifdef VERT_HAS_a_RdhFactor
    return a_RdhFactor;
#else
    return vec4(0.0);
#endif
}

#import <sodium:generated/vertex_format.glsl>
