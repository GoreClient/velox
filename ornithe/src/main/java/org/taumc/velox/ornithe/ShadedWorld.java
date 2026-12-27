package org.taumc.velox.ornithe;

import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.taumc.velox.fullscreen.ShadedVignette;

/**
 * The fragment stage for everything Minecraft draws in the world with fixed function while the vignette is applied in
 * place ({@code -Dvelox.shadedVignette}). Vertices still go through fixed function. The program repeats the texture
 * environments 1.8.9 uses (modulate by texture and lightmap, and the hurt and creeper flash) and the three fog
 * equations, then darkens the colour the way the vignette would have darkened the finished pixel. Blending is linear in
 * the source colour, so for ordinary blend functions the result is the same as darkening afterwards. Which of these
 * apply is one integer, kept up to date from GlStateManager's calls.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-21. Render thread only.
 */
public final class ShadedWorld {
    private static final int TEXTURE = 1, LIGHTMAP = 2, OVERLAY = 4;

    private static final String SOURCE = "#version 130\n"
            + "uniform sampler2D tex, light, vignette; uniform int mode; uniform vec4 shade; uniform vec4 size;\n"
            + "void main() {\n"
            + "  vec4 c = gl_Color;\n"
            + "  if ((mode & 4) != 0) {\n" // LivingEntityRenderer.setupOverlayColor
            + "    vec4 t = texture2DProj(tex, gl_TexCoord[0]);\n"
            + "    vec4 k = gl_TextureEnvColor[1];\n"
            + "    c = vec4(mix(c.rgb * t.rgb, k.rgb, k.a), t.a);\n"
            + "    c.rgb *= texture2DProj(light, gl_TexCoord[1]).rgb;\n"
            + "  } else {\n"
            + "    if ((mode & 1) != 0) c *= texture2DProj(tex, gl_TexCoord[0]);\n"
            + "    if ((mode & 2) != 0) c *= texture2DProj(light, gl_TexCoord[1]);\n"
            + "  }\n"
            + "  int fog = (mode >> 3) & 3;\n"
            + "  if (fog != 0) {\n"
            + "    float d = gl_FogFragCoord;\n"
            + "    float f = fog == 1 ? (gl_Fog.end - d) * gl_Fog.scale : fog == 2 ? exp(-gl_Fog.density * d)\n"
            + "        : exp(-(gl_Fog.density * d) * (gl_Fog.density * d));\n"
            + "    c.rgb = mix(gl_Fog.color.rgb, c.rgb, clamp(f, 0.0, 1.0));\n"
            + "  }\n"
            + "  int how = mode >> 5;\n"
            + "  if (how != 0) {\n"
            + "    vec2 p = gl_FragCoord.xy * size.xy;\n"
            + "    vec3 v = 1.0 - texture2D(vignette, vec2(p.x, 1.0 - p.y)).rgb * shade.rgb;\n"
            + "    c.rgb = clamp(c.rgb, 0.0, 1.0) * (how == 1 ? v : sqrt(v));\n"
            + "  }\n"
            + "  gl_FragColor = c;\n"
            + "}\n";

    private static int program;
    private static int modeUniform, shadeUniform, sizeUniform;
    private static boolean on, held;
    private static int unit, textures, fogMode, source, uploaded;
    private static boolean fog, blend, watching, added, addedLast;
    private static float[][] view;
    private static final org.taumc.velox.fullscreen.SkyLights LIGHTS = new org.taumc.velox.fullscreen.SkyLights();

    private ShadedWorld() {
    }

    /** Binds the program for the world pass. */
    public static void begin() {
        if (ShadedVignette.engine != null) {
            ShadedVignette.hooks(ShadedWorld::query, ShadedWorld::hold, ShadedWorld::fill);
            float[] v = ShadedVignette.value(), s = ShadedVignette.scale();
            ShadedVignette.engine.begin(v[0], v[1], v[2], ShadedVignette.texture(), Math.round(1 / s[0]), Math.round(1 / s[1]));
            return;
        }

        if (program == 0 && !build()) {
            ShadedVignette.fail();
            return;
        }

        ShadedVignette.program(program);
        GL20.glUseProgram(program);
        float[] v = ShadedVignette.value(), s = ShadedVignette.scale();
        GL20.glUniform4f(shadeUniform, v[0], v[1], v[2], v[3]);
        GL20.glUniform4f(sizeUniform, s[0], s[1], 0, 0);
        on = true;
        held = false;
        uploaded = -1;
        query();
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + ShadedVignette.UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, ShadedVignette.texture());
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
    }

    public static void end() {
        if (ShadedVignette.engine != null && ShadedVignette.active()) {
            addedLast |= ShadedVignette.engine.end();
        }

        if (on) {
            on = false;
            GL20.glUseProgram(0);
        }
    }

    /** Reads the state from GL instead of from the calls seen so far. */
    public static void query() {
        if (!on) {
            return;
        }

        unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) - GL13.GL_TEXTURE0;
        textures = 0;

        for (int i = 2; i >= 0; i--) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);

            if (GL11.glIsEnabled(GL11.GL_TEXTURE_2D)) {
                textures |= 1 << i;
            }
        }

        if (unit != 0) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        }

        fog = GL11.glIsEnabled(GL11.GL_FOG);
        fogMode = GL11.glGetInteger(GL11.GL_FOG_MODE);
        blend = GL11.glIsEnabled(GL11.GL_BLEND);
        source = GL11.glGetInteger(GL11.GL_BLEND_SRC);
        update();
    }

    private static void hold(boolean value) {
        held = value;

        if (!value) {
            update();
        }
    }

    /**
     * Whether the last world pass added light: sun or moon, glint, lightning, spider eyes, world border. The card stops
     * such a sum at full brightness, and the vignette then darkens that; with the vignette applied first it would stop
     * too late and come out brighter. No blend function gives min(d + s, 1) * v, and GL_MIN afterwards costs more than
     * the vignette, so these frames get the game's own vignette. A new light is therefore in place for one frame.
     */
    public static boolean addedLight() {
        return addedLast;
    }

    /** Before any world pass, in place or not. */
    public static void watch() {
        watching = true;
        added = false;
    }

    /** After it. */
    public static void unwatch() {
        watching = false;
        addedLast = added;
    }

    /** The four side planes of the view, in directions of the world and distances from the eye. */
    public static void view(float[][] planes) {
        view = planes;
    }

    /** After the sky. Its stars are too dark to reach full brightness, so only the sun and the moon count. */
    public static void skyDone(float angle) {
        // An engine makes only the exception that can be seen: the sun near the edge of the window. Glint, spider eyes and
        // cracks in blocks come out a few shades brighter where they reach full brightness inside the dark edge.
        if (watching && ShadedVignette.engine != null) {
            added = view == null || LIGHTS.sunInView(view, angle);
        } else if (watching && added) {
            added = view == null || LIGHTS.inView(view, angle);
        }
    }

    private static void fill(float r, float g, float b) {
        push();
        draw(r, g, b, 0);
    }

    private static void push() {
        // Texture and fog enables don't matter to the program; everything else is put back by the attribute stack.
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TRANSFORM_BIT);
        if (on) {
            GL20.glUniform1i(modeUniform, 1 << 5);
            uploaded = -1;
        }

        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(false);
    }

    private static void draw(float r, float g, float b, float a) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glColor4f(r, g, b, a);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glVertex3f(-1, -1, 1);
        GL11.glVertex3f(3, -1, 1);
        GL11.glVertex3f(-1, 3, 1);
        GL11.glEnd();
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        update();
    }

    private static void update() {
        if (!on || held) {
            return;
        }

        int mode = textures;

        if (fog) {
            mode |= (fogMode == GL11.GL_LINEAR ? 1 : fogMode == GL11.GL_EXP ? 2 : 3) << 3;
        }

        mode |= shading() << 5;

        if (mode != uploaded) {
            uploaded = mode;
            GL20.glUniform1i(modeUniform, mode);
        }
    }

    /** How the source colour has to be darkened so that the blended pixel comes out darkened: 0 not at all, 1 by v, 2 by sqrt(v). */
    private static int shading() {
        if (!blend) {
            return 1;
        }

        // The pixel underneath already carries the vignette, so a source multiplied by it must not.
        if (source == GL11.GL_DST_COLOR || source == GL11.GL_ZERO) {
            return 0;
        }

        // The enchantment glint adds the square of its colour.
        return source == GL11.GL_SRC_COLOR ? 2 : 1;
    }

    public static void activeTexture(int name) {
        unit = name - GL13.GL_TEXTURE0;
    }

    public static void texture(boolean enabled) {
        if (on && unit >= 0 && unit < 3) {
            textures = enabled ? textures | 1 << unit : textures & ~(1 << unit);
            update();
        }
    }

    public static void fog(boolean enabled) {
        if (on) {
            fog = enabled;
            update();
        }
    }

    public static void fogMode(int mode) {
        if (on) {
            fogMode = mode;
            update();
        }
    }

    public static void blend(boolean enabled) {
        if (on) {
            blend = enabled;
            update();
        }
    }

    public static void blendFunc(int src, int dst) {
        added |= watching && dst == GL11.GL_ONE && ShadedVignette.engine == null;

        if (on) {
            source = src;
            update();
        }
    }

    private static boolean build() {
        ShadedVignette.hooks(ShadedWorld::query, ShadedWorld::hold, ShadedWorld::fill);
        int shader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        int name = GL20.glCreateProgram();

        try {
            GL20.glShaderSource(shader, SOURCE);
            GL20.glCompileShader(shader);
            GL20.glAttachShader(name, shader);
            GL20.glLinkProgram(name);

            if (GL20.glGetProgrami(name, GL20.GL_LINK_STATUS) == 0) {
                LogManager.getLogger("Velox").warn("Velox: the world vignette program did not build; the vignette is drawn over the image: {}",
                        GL20.glGetShaderInfoLog(shader, 2000) + GL20.glGetProgramInfoLog(name, 2000));
                GL20.glDeleteProgram(name);
                return false;
            }
        } finally {
            GL20.glDeleteShader(shader);
        }

        program = name;
        GL20.glUseProgram(name);
        GL20.glUniform1i(GL20.glGetUniformLocation(name, "tex"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(name, "light"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(name, "vignette"), ShadedVignette.UNIT);
        modeUniform = GL20.glGetUniformLocation(name, "mode");
        shadeUniform = GL20.glGetUniformLocation(name, "shade");
        sizeUniform = GL20.glGetUniformLocation(name, "size");
        LogManager.getLogger("Velox").info("Velox: vignette applied while the world is drawn");
        return true;
    }
}
