package org.taumc.velox.particle;

/**
 * GLSL for {@code -Dvelox.gpuParticles}: one instance record ({@link ParticleInstanceBuffer}) expands to the four corners
 * of vanilla's camera-facing quad ({@link ParticleQuad}) as a 4-vertex triangle strip, and the fragment stage reproduces
 * the fixed-function path vanilla's particles take: texture unit 0 modulated by the vertex colour and the lightmap on
 * unit 1 (through the current texture matrices), then fog. Alpha test and blending stay fixed-function (they apply after
 * a fragment shader in a compatibility context). Needs GL 3.3 (instanced attributes, {@code gl_VertexID}) in a
 * compatibility context (the fixed-function matrices and fog state are read through the built-in uniforms).
 *
 * <p>Fog distance: radial ({@code length} of the eye position) when the driver has {@code GL_NV_fog_distance}, since
 * 1.8.9 asks for radial fog there; otherwise {@code |z|} of the eye position, which is what most drivers use for
 * fixed-function fog (assumed; the GL spec allows either).</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class ParticleShaders {
    public static final int ATTRIB_CENTER_SIZE = 0;
    public static final int ATTRIB_UV = 1;
    public static final int ATTRIB_COLOR = 2;
    public static final int ATTRIB_LIGHT = 3;

    /** {@code u_FogMode}: no fog. */
    public static final int FOG_OFF = 0;
    public static final int FOG_LINEAR = 1;
    public static final int FOG_EXP = 2;
    public static final int FOG_EXP2 = 3;

    public static final String VERTEX = String.join("\n",
            "#version 330 compatibility",
            "layout(location = 0) in vec4 a_CenterSize;",
            "layout(location = 1) in vec4 a_Uv;", // minU, maxU, minV, maxV
            "layout(location = 2) in vec4 a_Color;",
            "layout(location = 3) in vec2 a_Light;",
            "uniform vec3 u_AxisA;", // (p1, 0, p3)
            "uniform vec3 u_AxisB;", // (p4, p2, p5)
            "uniform int u_FogRadial;",
            "out vec2 v_Uv;",
            "out vec4 v_Color;",
            "out vec2 v_Light;",
            "out float v_FogDistance;",
            "void main() {",
            "    float as = ((gl_VertexID & 2) != 0 ? 1.0 : -1.0) * a_CenterSize.w;",
            "    float bs = ((gl_VertexID & 1) != 0 ? 1.0 : -1.0) * a_CenterSize.w;",
            "    vec4 position = vec4(a_CenterSize.xyz + as * u_AxisA + bs * u_AxisB, 1.0);",
            "    vec2 uv = vec2(as < 0.0 ? a_Uv.y : a_Uv.x, bs < 0.0 ? a_Uv.w : a_Uv.z);",
            "    v_Uv = (gl_TextureMatrix[0] * vec4(uv, 0.0, 1.0)).xy;",
            "    v_Light = (gl_TextureMatrix[1] * vec4(a_Light, 0.0, 1.0)).xy;",
            "    v_Color = a_Color;",
            "    vec4 eye = gl_ModelViewMatrix * position;",
            "    v_FogDistance = u_FogRadial != 0 ? length(eye.xyz) : abs(eye.z);",
            "    gl_Position = gl_ModelViewProjectionMatrix * position;",
            "}",
            "");

    public static final String FRAGMENT = String.join("\n",
            "#version 330 compatibility",
            "uniform sampler2D u_Texture;",
            "uniform sampler2D u_Lightmap;",
            "uniform int u_FogMode;",
            "in vec2 v_Uv;",
            "in vec4 v_Color;",
            "in vec2 v_Light;",
            "in float v_FogDistance;",
            "out vec4 f_Color;",
            "void main() {",
            "    vec4 color = texture(u_Texture, v_Uv) * v_Color * texture(u_Lightmap, v_Light);",
            "    if (u_FogMode != 0) {",
            "        float c = v_FogDistance;",
            "        float f;",
            "        if (u_FogMode == 1) {",
            "            f = (gl_Fog.end - c) * gl_Fog.scale;",
            "        } else if (u_FogMode == 2) {",
            "            f = exp(-gl_Fog.density * c);",
            "        } else {",
            "            float d = gl_Fog.density * c;",
            "            f = exp(-d * d);",
            "        }",
            "        color.rgb = mix(gl_Fog.color.rgb, color.rgb, clamp(f, 0.0, 1.0));",
            "    }",
            "    f_Color = color;",
            "}",
            "");

    private ParticleShaders() {
    }

    /** {@code u_FogMode} for a GL fog mode (GL_LINEAR 0x2601, GL_EXP 0x0800, GL_EXP2 0x0801) and whether fog is on. */
    public static int fogMode(boolean enabled, int glMode) {
        if (!enabled) {
            return FOG_OFF;
        }

        switch (glMode) {
            case 0x0800:
                return FOG_EXP;
            case 0x0801:
                return FOG_EXP2;
            default:
                return FOG_LINEAR;
        }
    }
}
