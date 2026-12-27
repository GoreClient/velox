package org.taumc.velox.ornithe;

import org.lwjgl.opengl.GL11;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.gl.FogReadbackCache;
import org.taumc.velox.gl.FogStateMirror;
import org.taumc.velox.gl.GlMatrixMirror;
import org.taumc.velox.gl.GlReadbackGuard;
import org.taumc.velox.gl.MatrixReadbackCache;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * The front end's GL read-backs for terrain, routed through Velox's caches in {@code :common}
 * ({@code -Dvelox.layerFogMemo}, {@code -Dvelox.noGlGet}). Uses only LWJGL's {@code GL11}, so it is the same for every
 * Stonecutter version.
 *
 * <p>Call order each frame: vanilla computes its frustum ({@code FrustumMixin} captures the matrices), then
 * {@link #beginFrame()} (from {@code CeleritasWorldRenderer.setupTerrain}), then the terrain layers.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17. Render thread only.</p>
 */
public final class VeloxGlReadback {
    private VeloxGlReadback() {
    }

    /** Decides per frame between cached values and GL reads ({@code -Dvelox.noGlGet}). */
    public static final GlReadbackGuard GUARD = GlReadbackGuard.create(VeloxFrontendTuning.NO_GL_GET, VeloxFrontendTuning.NO_GL_GET_CHECK_INTERVAL);

    /** Fixed-function fog state, remembered within one terrain layer (or one frame with noGlGet=on). */
    public static final FogReadbackCache FOG = new FogReadbackCache(VeloxGlReadback::readFog, VeloxFrontendTuning.LAYER_FOG_MEMO, GUARD);

    /** Projection and modelview for terrain: from GL, or from vanilla's frustum capture with noGlGet=on. */
    public static final MatrixReadbackCache MATRICES = new MatrixReadbackCache(VeloxGlReadback::readMatrices, GUARD);

    // Round 3: the game's own matrix and fog calls, mirrored on the CPU by the 1.8.9 "glmirror" mixins (applied only
    // with noGlGet on or verify and -Dvelox.noGlGetSource=mirror). Each becomes a source the first time a hook runs,
    // so a mixin that didn't apply leaves the caches as they were.
    private static final GlMatrixMirror MATRIX_MIRROR = new GlMatrixMirror();
    private static final FogStateMirror FOG_MIRROR = new FogStateMirror();
    private static boolean matrixMirrorInstalled;
    private static boolean fogMirrorInstalled;

    /** The matrix mirror, for the hooks; installs it as the terrain matrices' source on first use. */
    public static GlMatrixMirror matrixMirror() {
        if (!matrixMirrorInstalled) {
            matrixMirrorInstalled = true;
            MATRICES.setSource(MATRIX_MIRROR::read);
        }

        return MATRIX_MIRROR;
    }

    /** The fog mirror, for the hooks; installs it as the fog capture on first use. */
    public static FogStateMirror fogMirror() {
        if (!fogMirrorInstalled) {
            fogMirrorInstalled = true;
            FOG.setCapture(FOG_MIRROR);
        }

        return FOG_MIRROR;
    }

    /** The F3 line for {@code -Dvelox.noGlGet}, or null when it is off. */
    public static String debugLine() {
        String line = GUARD.debugLine();

        if (line == null || !matrixMirrorInstalled && !fogMirrorInstalled) {
            return line;
        }

        return line + " (mirror" + (fogMirrorInstalled ? "+fog" : "") + ", " + MATRIX_MIRROR.lostTracking() + " lost, "
                + MATRICES.sourceMisses() + " misses)";
    }

    // Direct, native-order buffers, as LWJGL needs (the same kind MemoryTracker.createFloatBuffer makes).
    private static final FloatBuffer PROJECTION = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private static final FloatBuffer MODELVIEW = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

    /** Starts a frame for the caches. Call before the frame's terrain layers, after vanilla computed its frustum. */
    public static void beginFrame() {
        GUARD.beginFrame();
        FOG.beginFrame();
        MATRICES.beginFrame();
    }

    private static float readFog(int field) {
        switch (field) {
            case FogReadbackCache.ENABLED:
                return GL11.glGetBoolean(GL11.GL_FOG) ? 1.0F : 0.0F;
            case FogReadbackCache.MODE:
                return GL11.glGetInteger(GL11.GL_FOG_MODE);
            // Upstream reads start and end as integers. Kept, so the shader sees the same values as before.
            case FogReadbackCache.START:
                return GL11.glGetInteger(GL11.GL_FOG_START);
            case FogReadbackCache.END:
                return GL11.glGetInteger(GL11.GL_FOG_END);
            case FogReadbackCache.DENSITY:
                return GL11.glGetFloat(GL11.GL_FOG_DENSITY);
            default:
                throw new IllegalArgumentException("Unknown fog field " + field);
        }
    }

    // The two glGetFloat calls upstream's PrimitiveChunkMatrixGetter made for every terrain layer.
    private static void readMatrices(float[] projection, float[] modelView) {
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW);

        int p = PROJECTION.position();
        int m = MODELVIEW.position();

        for (int i = 0; i < 16; i++) {
            projection[i] = PROJECTION.get(p + i);
            modelView[i] = MODELVIEW.get(m + i);
        }
    }
}
