layout(set = 0, binding = 0) uniform sampler2D textures[];
layout(location = 0) in vec4 inColor;
layout(location = 1) in vec4 inUv0;
layout(location = 2) in vec2 inUv1;
layout(location = 3) in float inFog;
layout(location = 4) flat in uvec2 inRef;
layout(location = 5) flat in uint inTint;
layout(location = 6) flat in vec4 inSame;
layout(location = 7) flat in vec4 inLight;
layout(location = 0) out vec4 outColor;
vec4 t0, t1, t2;
vec4 source(uint s, vec4 own, vec4 constant, vec4 previous) {
    switch (s) { case 0u: return own; case 1u: return constant; case 2u: return inColor; case 3u: return previous; case 4u: return t0; case 5u: return t1; default: return t2; }
}
vec4 unit(uvec4 k, vec4 own, vec4 constant, vec4 prev) {
    uint mode = k.x & 15u;
    if (mode == 0u) return prev * own;                                            // MODULATE
    if (mode == 1u) return own;                                                   // REPLACE
    if (mode == 2u) return vec4(mix(prev.rgb, own.rgb, own.a), prev.a);           // DECAL
    if (mode == 3u) return vec4(mix(prev.rgb, constant.rgb, own.rgb), prev.a * own.a); // BLEND
    if (mode == 4u) return vec4(min(prev.rgb + own.rgb, 1.0), prev.a * own.a);    // ADD
    vec3 a[3]; float b[3];
    for (uint i = 0u; i < 3u; i++) {
        uint x = k.y >> (i * 8u), y = k.z >> (i * 8u);
        vec4 s = source(x & 15u, own, constant, prev);
        uint o = (x >> 4) & 3u;
        a[i] = o == 0u ? s.rgb : o == 1u ? 1.0 - s.rgb : o == 2u ? s.aaa : vec3(1.0 - s.a);
        float z = source(y & 15u, own, constant, prev).a;
        b[i] = ((y >> 4) & 1u) == 0u ? z : 1.0 - z;
    }
    uint mc = (k.x >> 4) & 15u, ma = (k.x >> 8) & 15u;
    vec3 c = mc == 0u ? a[0] : mc == 1u ? a[0] * a[1] : mc == 2u ? a[0] + a[1] : mc == 3u ? a[0] + a[1] - 0.5 : mc == 4u ? mix(a[1], a[0], a[2]) : mc == 5u ? a[0] - a[1] : vec3(4.0 * dot(a[0] - 0.5, a[1] - 0.5));
    float d = ma == 0u ? b[0] : ma == 1u ? b[0] * b[1] : ma == 2u ? b[0] + b[1] : ma == 3u ? b[0] + b[1] - 0.5 : ma == 4u ? mix(b[1], b[0], b[2]) : b[0] - b[1];
    return clamp(vec4(c * float(1u << ((k.x >> 12) & 3u)), d * float(1u << ((k.x >> 14) & 3u))), 0.0, 1.0);
}
void hurt(inout vec4 c) { if (MODEL == 1u) { vec4 tint = unpackUnorm4x8(inTint); c.rgb = mix(c.rgb, tint.rgb, tint.a); } }
void main() {
    vec4 c = inColor;
    Env e = env(inRef.x);
    if (TEX0) t0 = PROJECT ? textureProj(textures[inRef.y & 0xffffu], inUv0) : texture(textures[inRef.y & 0xffffu], inUv0.xy);
    if (MODEL == 5u && inUv0.x < 0.0) t0 = vec4(1.0); // a line under or through the text, or the plate behind a name
    if (TEX1) t1 = ONE_LIGHT ? inLight : texture(textures[inRef.y >> 16], inUv1);
    if (COMBINE) {
        if (TEX2) t2 = texture(textures[e.more.x], inUv1);
        if (TEX0) c = unit(e.combine[0], t0, e.envColor[0], c);
        hurt(c);
        if (TEX1) c = unit(e.combine[1], t1, e.envColor[1], c);
        if (TEX2) c = unit(e.combine[2], t2, e.envColor[2], c);
    } else {
        if (TEX0) c *= t0;
        hurt(c);
        if (TEX1) c *= t1;
    }
    float ref = inSame.w;
    bool pass = true;
    switch (ALPHA_FUNC) { // 0 = off
        case 1u: pass = c.a < ref; break;
        case 2u: pass = c.a == ref; break;
        case 3u: pass = c.a <= ref; break;
        case 4u: pass = c.a > ref; break;
        case 5u: pass = c.a != ref; break;
        case 6u: pass = c.a >= ref; break;
        case 7u: pass = false; break;
    }
    if (!pass) discard;
    if (FOG != 0u) {
        float z = inFog;
        float f = FOG == 1u ? z : FOG == 2u ? exp(-e.fog.z * z) : exp(-e.fog.z * e.fog.z * z * z);
        c.rgb = mix(inSame.rgb, c.rgb, clamp(f, 0.0, 1.0));
    }
    if (SHADE != 0u) { // the vignette, 1 as it is, 2 its root
        vec3 v = 1.0 - textureLod(textures[shadeTex], gl_FragCoord.xy * shadeScale, 0.0).rgb * shade;
        c.rgb = clamp(c.rgb, 0.0, 1.0) * (SHADE == 1u ? v : sqrt(v));
    }
    outColor = c;
}
