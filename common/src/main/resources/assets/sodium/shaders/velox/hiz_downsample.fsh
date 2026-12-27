#version 130

// Velox (a fork of Celeritas), 2026-12-17: one level of the max-depth pyramid. Each texel keeps the farthest of the
// 2x2 source texels it covers; the last row and column of an odd-sized source are clamped, so they are covered too.
// The source is the copied depth buffer for level 0, otherwise the previous level.

uniform sampler2D u_Source;
uniform int u_SourceLevel;
uniform int u_SourceWidth;
uniform int u_SourceHeight;

out vec4 fragColor;

void main() {
    ivec2 base = ivec2(gl_FragCoord.xy) * 2;
    ivec2 last = ivec2(u_SourceWidth - 1, u_SourceHeight - 1);

    float d0 = texelFetch(u_Source, min(base, last), u_SourceLevel).r;
    float d1 = texelFetch(u_Source, min(base + ivec2(1, 0), last), u_SourceLevel).r;
    float d2 = texelFetch(u_Source, min(base + ivec2(0, 1), last), u_SourceLevel).r;
    float d3 = texelFetch(u_Source, min(base + ivec2(1, 1), last), u_SourceLevel).r;

    fragColor = vec4(max(max(d0, d1), max(d2, d3)), 0.0, 0.0, 1.0);
}
