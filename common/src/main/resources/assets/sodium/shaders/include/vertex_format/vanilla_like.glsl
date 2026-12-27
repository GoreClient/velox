// Modified by Velox (a fork of Celeritas), 2026-12-17: decodes the region slot for page multidraw (VELOX_PAGE_SLOTS)
// and the tiling of greedy-merged quads (VELOX_GREEDY).
vec3 _vert_decode_position(vec3 pos_id) {
    return pos_id;
}

vec2 _vert_decode_tex_coord(vec2 tex_coord, uint light_coord) {
    return tex_coord;
}

ivec2 _vert_decode_light_coord(uint light_coord) {
    return ivec2((uvec2((light_coord >> 16) & 0xFFFFu) >> uvec2(0, 8)) & uvec2(0xFFu));
}

void _vert_init() {
    _vert_fetch();

    _vert_position = _vert_decode_position(a_PosId);
    _vert_tex_diffuse_coord = _vert_decode_tex_coord(a_TexCoord, a_LightCoord);
    _vert_color = a_Color;
    _vert_rdh_factor = _get_rdh_factor();

    uint packed_draw_params = (a_LightCoord & 0xFFFFu);
    // Vertex Material
#ifdef VELOX_PAGE_SLOTS
    // Velox: materials use bits 0-2; bits 3-7 hold the region slot
    _material_params = (packed_draw_params) & 0x7u;
    _velox_region_slot = (packed_draw_params >> 3) & 0x1Fu;
#elif defined(VELOX_GREEDY)
    // Velox: bit 7 marks a greedy-merged quad, whose color correction bytes hold its tiling (GreedyTiling)
    _material_params = (packed_draw_params) & 0x7Fu;

    if ((packed_draw_params & 0x80u) != 0u) {
        vec4 tile = floor(a_RdhFactor * 127.0 + 0.5);
        _velox_tile = vec4(tile.xy, exp2(-tile.zw));
        _vert_rdh_factor = vec4(0.0);
    } else {
        _velox_tile = vec4(0.0);
    }
#else
    _material_params = (packed_draw_params) & 0xFFu;
#endif

    // Vertex Mesh ID
    _draw_id  = (packed_draw_params >> 8) & 0xFFu;

    // Vertex Light
    _vert_tex_light_coord = _vert_decode_light_coord(a_LightCoord);
}

#ifdef VERT_CAN_FETCH_CORNERS
// Decoded values of another corner of this vertex's primitive, which pulled vertex data makes available
vec3 _vert_corner_position(int corner) {
    return _vert_decode_position(_vert_fetch_corner(corner).a_PosId);
}

vec2 _vert_corner_tex_coord(int corner) {
    _VertInputs v = _vert_fetch_corner(corner);
    return _vert_decode_tex_coord(v.a_TexCoord, v.a_LightCoord);
}

vec4 _vert_corner_color(int corner) {
    return _vert_fetch_corner(corner).a_Color;
}

ivec2 _vert_corner_light_coord(int corner) {
    return _vert_decode_light_coord(_vert_fetch_corner(corner).a_LightCoord);
}
#endif
