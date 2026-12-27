package org.taumc.velox.render;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Sources of the upscale passes ({@code assets/velox/shaders/upscale}): a full-screen triangle vertex shader and the
 * copy, EASU and RCAS fragment shaders. All are GLSL 1.20 for the compatibility contexts 1.8.9 runs on. EASU and RCAS
 * implement AMD FidelityFX Super Resolution 1.0 (MIT; notice in {@code LICENSE-FSR.txt} next to them).
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class UpscaleShaders {
    public static final String VERTEX = "fullscreen.vsh";
    public static final String COPY = "copy.fsh";
    public static final String EASU = "easu.fsh";
    public static final String RCAS = "rcas.fsh";

    /** Uniforms every fragment shader has. */
    public static final String U_SOURCE = "uSource";
    public static final String U_SRC_SIZE = "uSrcSize";
    public static final String U_TEX_SIZE = "uTexSize";
    public static final String U_DST_SIZE = "uDstSize";
    /** RCAS only. */
    public static final String U_SHARPNESS = "uSharpness";

    private static final String ROOT = "/assets/velox/shaders/upscale/";

    private UpscaleShaders() {
    }

    public static String source(String name) {
        try (InputStream in = UpscaleShaders.class.getResourceAsStream(ROOT + name)) {
            if (in == null) {
                throw new IllegalStateException("missing shader " + ROOT + name);
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;

            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }

            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("can't read shader " + ROOT + name, e);
        }
    }

    /** The passes a filter needs, in order: each draws the previous one's output (the first reads the world). */
    public static String[] passes(RenderScale.Filter filter) {
        switch (filter) {
            case RCAS:
                return new String[]{RCAS};
            case FSR:
                return new String[]{EASU, RCAS};
            default:
                return new String[]{COPY};
        }
    }

    /** Whether a pass samples its source with GL_LINEAR (the others sample texel centres with GL_NEAREST). */
    public static boolean linearSource(RenderScale.Filter filter, String pass) {
        if (COPY.equals(pass)) {
            return filter != RenderScale.Filter.NEAREST;
        }

        return RCAS.equals(pass) && filter == RenderScale.Filter.RCAS;
    }
}
