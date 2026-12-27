#version 120
// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: plain upscale (the texture's own filter: nearest or bilinear).

uniform sampler2D uSource;
uniform vec2 uSrcSize; // rendered part of the source, in texels (from its lower-left corner)
uniform vec2 uTexSize; // whole source texture, in texels
uniform vec2 uDstSize; // output, in pixels

void main() {
    vec2 p = gl_FragCoord.xy / uDstSize * uSrcSize;
    // Stay half a texel inside the rendered part, so bilinear taps never read the unused rest of the texture.
    p = clamp(p, vec2(0.5), uSrcSize - vec2(0.5));
    gl_FragColor = vec4(texture2D(uSource, p / uTexSize).rgb, 1.0);
}
