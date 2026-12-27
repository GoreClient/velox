#version 120
// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: EASU (edge-adaptive spatial upsampling) from AMD FidelityFX Super
// Resolution 1.0, written from its public description; see LICENSE-FSR.txt.
//
// For each output pixel: take the 12 source texels around it, estimate the local edge direction and how strongly the
// area is an edge (from luma gradients in the four 2x2 cells around the sample point), and filter with a Lanczos-2-like
// kernel that is stretched along the edge and narrowed across it, then clamp to the nearest 2x2 texels (no ringing).
// The source is sampled at texel centres; the texture should use GL_NEAREST.

uniform sampler2D uSource;
uniform vec2 uSrcSize; // rendered part of the source, in texels
uniform vec2 uTexSize; // whole source texture, in texels
uniform vec2 uDstSize; // output, in pixels

vec3 texel(vec2 i) {
    i = clamp(i, vec2(0.0), uSrcSize - vec2(1.0));
    return texture2D(uSource, (i + vec2(0.5)) / uTexSize).rgb;
}

float luma2(vec3 c) {
    return c.b * 0.5 + (c.r * 0.5 + c.g);
}

// One 2x2 cell's contribution, weighted by the sample point's bilinear weight w for that cell. The cell is read as a
// plus sign around c:
//    a
//  b c d
//    e
void addCell(inout vec2 dir, inout float len, float w, float a, float b, float c, float d, float e) {
    float lenX = max(abs(d - c), abs(c - b));
    float dirX = d - b;
    lenX = lenX > 0.0 ? clamp(abs(dirX) / lenX, 0.0, 1.0) : 0.0;
    dir.x += dirX * w;
    len += lenX * lenX * w;

    float lenY = max(abs(e - c), abs(c - a));
    float dirY = e - a;
    lenY = lenY > 0.0 ? clamp(abs(dirY) / lenY, 0.0, 1.0) : 0.0;
    dir.y += dirY * w;
    len += lenY * lenY * w;
}

// Adds one texel with the rotated, stretched kernel: (25/16 (2/5 x^2 - 1)^2 - (25/16 - 1)) (lob x^2 - 1)^2.
void addTap(inout vec3 sum, inout float weight, vec2 off, vec2 dir, vec2 len2, float lob, float clp, vec3 colour) {
    vec2 v = vec2(off.x * dir.x + off.y * dir.y, off.y * dir.x - off.x * dir.y) * len2;
    float d2 = min(dot(v, v), clp);
    float wB = 0.4 * d2 - 1.0;
    float wA = lob * d2 - 1.0;
    wB *= wB;
    wA *= wA;
    float w = (1.5625 * wB - 0.5625) * wA;
    sum += colour * w;
    weight += w;
}

void main() {
    // Sample point in texel space, relative to texel centres; f is the texel at its lower-left.
    vec2 pp = gl_FragCoord.xy / uDstSize * uSrcSize - vec2(0.5);
    vec2 fp = floor(pp);
    pp -= fp;

    //    b c
    //  e f g h
    //  i j k l
    //    n o
    vec3 bC = texel(fp + vec2(0.0, -1.0));
    vec3 cC = texel(fp + vec2(1.0, -1.0));
    vec3 eC = texel(fp + vec2(-1.0, 0.0));
    vec3 fC = texel(fp);
    vec3 gC = texel(fp + vec2(1.0, 0.0));
    vec3 hC = texel(fp + vec2(2.0, 0.0));
    vec3 iC = texel(fp + vec2(-1.0, 1.0));
    vec3 jC = texel(fp + vec2(0.0, 1.0));
    vec3 kC = texel(fp + vec2(1.0, 1.0));
    vec3 lC = texel(fp + vec2(2.0, 1.0));
    vec3 nC = texel(fp + vec2(0.0, 2.0));
    vec3 oC = texel(fp + vec2(1.0, 2.0));

    float bL = luma2(bC);
    float cL = luma2(cC);
    float eL = luma2(eC);
    float fL = luma2(fC);
    float gL = luma2(gC);
    float hL = luma2(hC);
    float iL = luma2(iC);
    float jL = luma2(jC);
    float kL = luma2(kC);
    float lL = luma2(lC);
    float nL = luma2(nC);
    float oL = luma2(oC);

    vec2 dir = vec2(0.0);
    float len = 0.0;
    addCell(dir, len, (1.0 - pp.x) * (1.0 - pp.y), bL, eL, fL, gL, jL);
    addCell(dir, len, pp.x * (1.0 - pp.y), cL, fL, gL, hL, kL);
    addCell(dir, len, (1.0 - pp.x) * pp.y, fL, iL, jL, kL, nL);
    addCell(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);

    // Normalise the direction (a flat area gets the x axis).
    float dirR = dot(dir, dir);
    bool isFlat = dirR < 1.0 / 32768.0;
    dirR = isFlat ? 1.0 : inversesqrt(dirR);
    dir.x = isFlat ? 1.0 : dir.x;
    dir *= dirR;

    // Edge strength shapes the kernel: stretched along the edge, narrower and with a weaker negative lobe across it.
    len = len * 0.5;
    len *= len;
    float stretch = dot(dir, dir) / max(abs(dir.x), abs(dir.y));
    vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);
    float lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;
    float clp = 1.0 / lob;

    vec3 sum = vec3(0.0);
    float weight = 0.0;
    addTap(sum, weight, vec2(0.0, -1.0) - pp, dir, len2, lob, clp, bC);
    addTap(sum, weight, vec2(1.0, -1.0) - pp, dir, len2, lob, clp, cC);
    addTap(sum, weight, vec2(-1.0, 1.0) - pp, dir, len2, lob, clp, iC);
    addTap(sum, weight, vec2(0.0, 1.0) - pp, dir, len2, lob, clp, jC);
    addTap(sum, weight, vec2(0.0, 0.0) - pp, dir, len2, lob, clp, fC);
    addTap(sum, weight, vec2(-1.0, 0.0) - pp, dir, len2, lob, clp, eC);
    addTap(sum, weight, vec2(1.0, 1.0) - pp, dir, len2, lob, clp, kC);
    addTap(sum, weight, vec2(2.0, 1.0) - pp, dir, len2, lob, clp, lC);
    addTap(sum, weight, vec2(2.0, 0.0) - pp, dir, len2, lob, clp, hC);
    addTap(sum, weight, vec2(1.0, 0.0) - pp, dir, len2, lob, clp, gC);
    addTap(sum, weight, vec2(1.0, 2.0) - pp, dir, len2, lob, clp, oC);
    addTap(sum, weight, vec2(0.0, 2.0) - pp, dir, len2, lob, clp, nC);

    // De-ring: stay within the nearest 2x2 texels.
    vec3 mn = min(min(fC, gC), min(jC, kC));
    vec3 mx = max(max(fC, gC), max(jC, kC));
    vec3 colour = weight > 0.0 ? sum / weight : fC;
    gl_FragColor = vec4(clamp(colour, mn, mx), 1.0);
}
