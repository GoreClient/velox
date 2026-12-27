#version 460
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_scalar_block_layout : require
#extension GL_EXT_buffer_reference_uvec2 : require
#extension GL_EXT_nonuniform_qualifier : require
struct Light { vec4 dir, diffuse, ambient; };
layout(buffer_reference, scalar, buffer_reference_align = 16) readonly buffer Env {
    mat4 texm[3];
    vec4 fogColor;
    vec4 fog;        // start, end, density, -
    vec4 ambient;
    Light light[2];
    vec4 envColor[3];
    uvec4 combine[3]; // mode | rgb/alpha scale, rgb sources+operands, alpha sources+operands, -
    vec4 gen[4];
    uvec4 genMode;
    vec4 normal;      // current normal; w = alpha reference
    vec4 uv;          // current texture coordinate
    uvec4 more;       // texture of unit 2, lighting flags, -, -
};
struct Record {
    mat4 mvp;
    vec4 eye[3];     // rows of the model-view matrix
    uint color, env, tex, uv1;
};
layout(buffer_reference, scalar, buffer_reference_align = 16) readonly buffer Records { Record r[]; };
layout(push_constant, scalar) uniform Push {
    uvec2 base;
    float shade; // vignette: its colour, a grey; its picture; 1 / window size
    uint shadeTex;
    vec2 shadeScale;
    uvec2 parts;     // body parts (models.rs) and the record they all use
    uint partRecord;
};
struct Part {
    vec4 row[3];     // from the part to the eye, before the model-view matrix
    uint color;
    uint light;      // two whole numbers for the light picture
    float time;      // of the enchantment glow, in ticks
    uint tint;       // hurt: mixed in before the light of the world, its last byte says how much; mode 1 only
};
layout(buffer_reference, scalar, buffer_reference_align = 16) readonly buffer Parts { Part p[]; };
layout(constant_id = 0) const uint V = 0;
layout(constant_id = 1) const uint F = 0;
Env env(uint at) { uint lo = base.x + at * 16u; return Env(uvec2(lo, base.y + (lo < base.x ? 1u : 0u))); }
#define HAS_COLOR ((V & 1u) != 0u)
#define HAS_UV0 ((V & 2u) != 0u)
#define HAS_UV1 ((V & 4u) != 0u)
#define HAS_NORMAL ((V & 8u) != 0u)
#define LIGHTING ((V & 16u) != 0u)
#define TEXMAT0 ((V & 32u) != 0u)
#define TEXGEN ((V & 64u) != 0u)
#define RESCALE ((V & 128u) != 0u)
#define NORMALIZE ((V & 256u) != 0u)
#define MATERIAL ((V & 512u) != 0u)
#define UV1INT ((V & 1024u) != 0u)
#define PROJECT ((V & 2048u) != 0u)
#define MODEL ((V >> 12) & 7u) /* 0 no, 1 a body part, 2 and 3 its glow, 4 a part with the colour and light of the record, 5 text, 6 a part with the colour of the record and its own light */
#define ONE_LIGHT (MODEL != 0u || !HAS_UV1) /* the same place in the light picture for all corners */
#define TEX0 ((F & 1u) != 0u)
#define TEX1 ((F & 2u) != 0u)
#define TEX2 ((F & 4u) != 0u)
#define ALPHA_FUNC ((F >> 3) & 7u)
#define FOG ((F >> 6) & 3u)
#define COMBINE ((F & 256u) != 0u)
#define RADIAL ((F & 512u) != 0u)
#define SHADE ((F >> 10) & 3u)
