// Velox (a fork of Celeritas), 2026-12-17: decodes QuadRecordChunkVertex, 48-byte quad records (-Dvelox.quadRecords).
// The layout is documented on org.taumc.velox.terrain.quad.QuadRecordChunkVertex; QuadRecordCodec has a reference
// decoder that the unit tests check, so keep the two in step.

#ifndef VERT_CAN_FETCH_CORNERS
#error "QuadRecordChunkVertex can only be pulled"
#endif

vec3 _vq_position(uint corner_word) {
    uvec3 offset = (uvec3(corner_word) >> uvec3(0u, 10u, 20u)) & uvec3(0x3FFu);
    ivec3 origin = (ivec3((uvec3(a_QuadA.x) >> uvec3(0u, 7u, 14u)) & uvec3(0x7Fu)) - 32) << 7;
    int shift = int((a_QuadA.x >> 21u) & 0x7u);
    // Summed as integers so the only rounding is the conversion to float
    return vec3(origin + (ivec3(offset) << shift)) * (1.0 / 512.0);
}

vec2 _vq_tex_coord(int corner) {
    uint pair = (corner < 2 ? a_QuadB.y : a_QuadB.z) >> uint((corner & 1) * 16);
    uvec2 offset = uvec2(pair, pair >> 8u) & uvec2(0xFFu);
    uint shift = (a_QuadA.y >> 4u) & 0xFu;
    uvec2 origin = uvec2(a_QuadA.z, a_QuadA.w) & uvec2(0xFFFFFu);
    // The atlas's far edge is stored exactly; keep it just below 1.0, as the attribute formats do
    return min(vec2(origin + (offset << shift)) * (1.0 / 1048576.0), vec2(0.99999994));
}

vec4 _vq_color(int corner) {
    vec3 base = vec3((uvec3(a_QuadA.y) >> uvec3(8u, 16u, 24u)) & uvec3(0xFFu)) * (1.0 / 255.0);
    float brightness = float((a_QuadB.x >> uint(corner * 8)) & 0xFFu) * (1.0 / 255.0);
    float alpha = float(a_QuadB.w >> 24u) * (1.0 / 255.0);
    return vec4(base * brightness, alpha);
}

ivec2 _vq_light(int corner, uint corner_word) {
    uint high;
    if (corner == 0) {
        high = a_QuadA.z >> 20u;
    } else if (corner == 1) {
        high = a_QuadA.w >> 20u;
    } else {
        high = a_QuadB.w >> uint((corner - 2) * 12);
    }
    high = high & 0xFFFu;
    uvec2 level = ((uvec2(high, high >> 6u) & uvec2(0x3Fu)) << 1u) | ((uvec2(corner_word) >> uvec2(30u, 31u)) & uvec2(1u));
    return ivec2(level << 1u);
}

void _vert_init() {
    _vert_fetch();

    int corner = _vert_corner;
    _vert_position = _vq_position(a_Corner);
    _vert_tex_diffuse_coord = _vq_tex_coord(corner);
    _vert_color = _vq_color(corner);
    // The attribute formats precompute this per quad (RdhFactor); here all four corners are at hand
    _vert_rdh_factor = (_vq_color(3) + _vq_color(1) - _vq_color(0) - _vq_color(2)) * 0.5;

    _material_params = a_QuadA.y & 0xFu;
    _draw_id = a_QuadA.x >> 24u;
    _vert_tex_light_coord = _vq_light(corner, a_Corner);
}

vec3 _vert_corner_position(int corner) {
    return _vq_position(_vert_fetch_corner(corner).a_Corner);
}

vec2 _vert_corner_tex_coord(int corner) {
    return _vq_tex_coord(corner);
}

vec4 _vert_corner_color(int corner) {
    return _vq_color(corner);
}

ivec2 _vert_corner_light_coord(int corner) {
    return _vq_light(corner, _vert_fetch_corner(corner).a_Corner);
}
