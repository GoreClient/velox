#version 120
// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: one triangle that covers the viewport, for the upscale passes.
// The fragment shaders work from gl_FragCoord, so no texture coordinate is passed.

void main() {
    gl_Position = vec4(gl_Vertex.xy, 0.0, 1.0);
}
