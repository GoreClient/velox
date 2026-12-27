package org.taumc.velox.gl;

import org.joml.Matrix4f;

/**
 * Supplies the projection and modelview matrices terrain is drawn with, either read back from GL (two
 * {@code glGetFloat} per layer, as upstream) or, with {@code -Dvelox.noGlGet=on}, copied from the matrices vanilla
 * itself read from GL a moment earlier to build its frustum.
 *
 * <p>The front end calls {@link #capture} where vanilla's frustum has just been computed, and {@link #beginFrame}
 * before the frame's terrain layers. A capture is used for one frame only; a frame with no capture reads from GL.
 * Whether the capture equals what GL holds when terrain is drawn depends on the game not changing the matrices in
 * between; {@code verify} mode checks exactly that.</p>
 *
 * <p>A front end that mirrors the game's matrix calls can add that mirror as a live source ({@link #setSource}). When
 * it knows both matrices at the moment a layer is drawn, it is used (and compared) instead of the frustum capture,
 * which then only fills in when the mirror doesn't know.</p>
 *
 * <p>Render thread only. Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17; live source added 2026-12-17 (round 3).</p>
 */
public final class MatrixReadbackCache {
    /** Reads both matrices from GL, column-major, into the given 16-element arrays. */
    @FunctionalInterface
    public interface Reader {
        void read(float[] projection, float[] modelView);
    }

    /** The matrices as the game set them, without a GL read, or false when they aren't known right now. */
    @FunctionalInterface
    public interface Source {
        boolean read(float[] projection, float[] modelView);
    }

    private final Reader reader;
    private final GlReadbackGuard guard;

    private final float[] capturedProjection = new float[16];
    private final float[] capturedModelView = new float[16];
    private boolean captured;

    private final float[] frameProjection = new float[16];
    private final float[] frameModelView = new float[16];
    private boolean frameValid;

    private final float[] liveProjection = new float[16];
    private final float[] liveModelView = new float[16];

    private Source source;
    private final float[] sourceProjection = new float[16];
    private final float[] sourceModelView = new float[16];
    private long sourceMisses;

    public MatrixReadbackCache(Reader reader, GlReadbackGuard guard) {
        this.reader = reader;
        this.guard = guard;
    }

    /**
     * Records the matrices vanilla just read from GL for its frustum. Copies them; nothing is kept. Does nothing when
     * {@code -Dvelox.noGlGet} is off.
     */
    public void capture(float[] projection, float[] modelView) {
        if (!this.guard.isEnabled()) {
            return;
        }

        System.arraycopy(projection, 0, this.capturedProjection, 0, 16);
        System.arraycopy(modelView, 0, this.capturedModelView, 0, 16);
        this.captured = true;
    }

    /** Called once per frame, before its terrain layers: the latest capture becomes this frame's. */
    public void beginFrame() {
        if (this.captured) {
            System.arraycopy(this.capturedProjection, 0, this.frameProjection, 0, 16);
            System.arraycopy(this.capturedModelView, 0, this.frameModelView, 0, 16);
            this.captured = false;
            this.frameValid = true;
        } else {
            this.frameValid = false;
        }
    }

    /** Adds (or, with null, removes) a live source of the matrices, preferred over the frustum capture. */
    public void setSource(Source source) {
        this.source = source;
    }

    /** How many layers had a live source that didn't know the matrices (and so used the frustum capture or GL). */
    public long sourceMisses() {
        return this.sourceMisses;
    }

    /** {@return true if this frame has a capture} */
    public boolean hasFrameCapture() {
        return this.frameValid;
    }

    /** Writes the matrices for the terrain layer about to be drawn. */
    public void get(Matrix4f projection, Matrix4f modelView) {
        boolean fromSource = false;

        if (this.source != null && this.guard.isEnabled()) {
            fromSource = this.source.read(this.sourceProjection, this.sourceModelView);

            if (!fromSource) {
                this.sourceMisses++;
            }
        }

        if (this.guard.useCached()) {
            if (fromSource) {
                projection.set(this.sourceProjection);
                modelView.set(this.sourceModelView);
                return;
            }

            if (this.frameValid) {
                projection.set(this.frameProjection);
                modelView.set(this.frameModelView);
                return;
            }
        }

        this.reader.read(this.liveProjection, this.liveModelView);

        if (this.guard.comparing()) {
            if (fromSource) {
                this.compare("projection matrix (mirror)", this.liveProjection, this.sourceProjection);
                this.compare("modelview matrix (mirror)", this.liveModelView, this.sourceModelView);
            } else if (this.frameValid) {
                this.compare("projection matrix", this.liveProjection, this.frameProjection);
                this.compare("modelview matrix", this.liveModelView, this.frameModelView);
            }
        }

        projection.set(this.liveProjection);
        modelView.set(this.liveModelView);
    }

    private void compare(String what, float[] live, float[] cached) {
        int worst = -1;
        float worstDiff = 0.0F;

        for (int i = 0; i < 16; i++) {
            if (!GlReadbackGuard.sameMatrixElement(live[i], cached[i])) {
                float diff = Math.abs(live[i] - cached[i]);

                if (worst < 0 || diff > worstDiff || Float.isNaN(diff)) {
                    worst = i;
                    worstDiff = diff;
                }
            }
        }

        if (worst < 0) {
            this.guard.matched();
        } else {
            this.guard.mismatched(what, "element " + worst + ": GL " + live[worst] + ", Velox " + cached[worst]);
        }
    }
}
