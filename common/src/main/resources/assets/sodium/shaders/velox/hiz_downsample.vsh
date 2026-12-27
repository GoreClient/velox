#version 130

// Velox (a fork of Celeritas), 2026-12-17: one triangle covering the viewport, for the depth pyramid passes.
void main() {
    vec2 position = vec2(float((gl_VertexID & 1) << 2) - 1.0, float((gl_VertexID & 2) << 1) - 1.0);
    gl_Position = vec4(position, 0.0, 1.0);
}
