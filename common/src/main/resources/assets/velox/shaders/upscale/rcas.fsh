#version 120
// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: RCAS (robust contrast-adaptive sharpening) from AMD FidelityFX
// Super Resolution 1.0, written from its public description; see LICENSE-FSR.txt.
//
// Reads a 5-tap cross around each output pixel. If the source is smaller than the output (bilinear + RCAS), each tap is
// a bilinear sample of the source at that output pixel's position; if it is the same size (after EASU), the taps are
// the pixels themselves. Sharpening is limited so the result never leaves the neighbours' range of 0..1.

uniform sampler2D uSource;
uniform vec2 uSrcSize;
uniform vec2 uTexSize;
uniform vec2 uDstSize;
uniform float uSharpness; // linear: 1.0 is the sharpest, exp2(-stops)

// The most negative lobe weight RCAS allows (0.25 - 1/16).
const float RCAS_LIMIT = 0.1875;

vec3 tapAt(vec2 dstPixel) {
    vec2 p = dstPixel / uDstSize * uSrcSize;
    p = clamp(p, vec2(0.5), uSrcSize - vec2(0.5));
    return texture2D(uSource, p / uTexSize).rgb;
}

// Luma times two, as RCAS uses it.
float luma2(vec3 c) {
    return c.b * 0.5 + (c.r * 0.5 + c.g);
}

void main() {
    vec2 c = gl_FragCoord.xy;
    //    b
    //  d e f
    //    h
    vec3 b = tapAt(c + vec2(0.0, 1.0));
    vec3 d = tapAt(c + vec2(-1.0, 0.0));
    vec3 e = tapAt(c);
    vec3 f = tapAt(c + vec2(1.0, 0.0));
    vec3 h = tapAt(c + vec2(0.0, -1.0));

    // Noise detection: lower the sharpening where the centre stands out from a flat neighbourhood.
    float bL = luma2(b);
    float dL = luma2(d);
    float eL = luma2(e);
    float fL = luma2(f);
    float hL = luma2(h);
    float range = max(max(max(bL, dL), max(eL, fL)), hL) - min(min(min(bL, dL), min(eL, fL)), hL);
    float nz = 0.25 * (bL + dL + fL + hL) - eL;
    nz = range > 0.0 ? clamp(abs(nz) / range, 0.0, 1.0) : 0.0;
    nz = 1.0 - 0.5 * nz;

    // The lobe weight that would just reach 0 or 1 in some channel; take the least negative of the limits.
    vec3 mn4 = min(min(b, d), min(f, h));
    vec3 mx4 = max(max(b, d), max(f, h));
    vec3 hitMin = min(mn4, e) / max(4.0 * mx4, vec3(1.0e-5));
    vec3 hitMax = (vec3(1.0) - max(mx4, e)) / min(4.0 * mn4 - vec3(4.0), vec3(-1.0e-5));
    vec3 lobeRGB = max(-hitMin, hitMax);
    float lobe = max(-RCAS_LIMIT, min(max(lobeRGB.r, max(lobeRGB.g, lobeRGB.b)), 0.0)) * uSharpness;
    lobe *= nz;

    vec3 colour = (lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0);
    gl_FragColor = vec4(colour, 1.0);
}
