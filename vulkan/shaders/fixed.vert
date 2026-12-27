layout(location = 0) in vec4 inPos;
layout(location = 1) in vec4 inColor;
layout(location = 2) in vec4 inUv0;
layout(location = 3) in vec4 inUv1;
layout(location = 4) in vec4 inNormal;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outUv0;
layout(location = 2) out vec2 outUv1;
layout(location = 3) out float outFog;
layout(location = 4) flat out uvec2 outRef; // environment, textures
layout(location = 5) flat out uint outTint;
// The same for the whole draw or part. Looking these up once per corner costs the card far less than once per pixel.
layout(location = 6) flat out vec4 outSame;  // colour of the fog, least alpha
layout(location = 7) flat out vec4 outLight; // from the light picture
layout(set = 0, binding = 0) uniform sampler2D textures[];
invariant gl_Position; // the glow has to land exactly on what it belongs to
void main() {
    Record r = Records(base).r[MODEL != 0u ? partRecord : uint(gl_InstanceIndex)];
    vec4 pos = inPos;
    vec3 normal = inNormal.xyz;
    Part part;
    if (MODEL != 0u) {
        part = Parts(parts).p[gl_InstanceIndex];
        pos = vec4(dot(part.row[0], inPos), dot(part.row[1], inPos), dot(part.row[2], inPos), 1.0);
        if (LIGHTING) normal = normalize(vec3(dot(part.row[0].xyz, normal), dot(part.row[1].xyz, normal), dot(part.row[2].xyz, normal)));
    }
    vec4 p = r.mvp * pos;
    gl_Position = vec4(p.xy, (p.z + p.w) * 0.5, p.w);
    gl_PointSize = 1.0;
    vec3 eye = vec3(dot(r.eye[0], pos), dot(r.eye[1], pos), dot(r.eye[2], pos));
    outFog = RADIAL ? length(eye) : abs(eye.z); // per corner, like OpenGL drivers do
    if (FOG == 1u) { vec4 fog = env(r.env).fog; outFog = (fog.y - outFog) / (fog.y - fog.x); }
    outRef = uvec2(r.env, r.tex);
    outTint = MODEL == 1u ? part.tint : 0u;
    vec4 c = HAS_COLOR ? inColor : unpackUnorm4x8(MODEL == 1u ? part.color : r.color);
    Env e = env(r.env);
    if (LIGHTING) {
        vec3 n = HAS_NORMAL ? normal : e.normal.xyz;
        vec3 a = r.eye[0].xyz, b = r.eye[1].xyz, d = r.eye[2].xyz;
        vec3 c0 = cross(b, d), c1 = cross(d, a), c2 = cross(a, b);
        float det = dot(a, c0);
        n = vec3(dot(c0, n), dot(c1, n), dot(c2, n));
        if (NORMALIZE) n = normalize(n) * sign(det);
        else {
            n /= det;
            if (RESCALE) n *= abs(det) / length(vec3(c0.z, c1.z, c2.z));
        }
        vec4 am = MATERIAL ? c : vec4(0.2, 0.2, 0.2, 1.0), di = MATERIAL ? c : vec4(0.8, 0.8, 0.8, 1.0);
        vec3 s = am.rgb * e.ambient.rgb;
        for (uint i = 0u; i < 2u; i++) if ((e.more.y & (1u << i)) != 0u)
            s += am.rgb * e.light[i].ambient.rgb + di.rgb * e.light[i].diffuse.rgb * max(dot(n, e.light[i].dir.xyz), 0.0);
        c = vec4(clamp(s, 0.0, 1.0), di.a);
    }
    outColor = c;
    vec4 uv = HAS_UV0 ? inUv0 : e.uv;
    if (TEXGEN) {
        vec4 ep = vec4(eye, 1.0);
        for (int i = 0; i < 4; i++) if (e.genMode[i] != 0u) uv[i] = dot(e.genMode[i] == 1u ? ep : pos, e.gen[i]);
    }
    if (MODEL == 2u || MODEL == 3u) { // what the game does with the texture matrix: a third of the size, turned, sliding with time
        float s = MODEL == 2u ? 0.5 : -0.5, c = 0.8660254037844386, w = uv.y + part.time * (MODEL == 2u ? 0.02 : 0.08);
        uv = vec4(vec2(c * uv.x - s * w, s * uv.x + c * w) * 0.33333334, 0.0, 1.0);
    }
    if (TEXMAT0) uv = e.texm[0] * uv;
    outUv0 = uv;
    if (((0x4Eu >> MODEL) & 1u) != 0u || HAS_UV1) { /* parts of these modes bring their light */  vec4 u = e.texm[1] * vec4(MODEL != 0u ? vec2(int(part.light << 16) >> 16, int(part.light) >> 16) : inUv1.xy, 0.0, 1.0); outUv1 = clamp(u.xy, 0.0, 1.0); /* GL_CLAMP: a lava drip asks for a light past the edge */ }
    else outUv1 = unpackHalf2x16(r.uv1);
    outSame = vec4(e.fogColor.rgb, e.normal.w);
    outLight = TEX1 && ONE_LIGHT ? textureLod(textures[r.tex >> 16], outUv1, 0.0) : vec4(1.0);
}
