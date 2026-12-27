package org.taumc.velox.gl;

/**
 * A CPU copy of the fixed-function projection and modelview matrix stacks, fed by the front end from the calls that
 * change them (1.8.9: {@code GlStateManager}'s matrix calls and {@code Project.gluPerspective}). It lets terrain take
 * its matrices from where the game sets them instead of reading them back from GL ({@code -Dvelox.noGlGet}).
 *
 * <p>Tracking runs only inside a window the front end opens (from the camera setup to the end of the world pass) and
 * can be paused inside it (the entity and particle passes, which only push and pop around their own changes). Each stack
 * entry carries a "known" flag: {@link #loadIdentity()} makes the top known; an operation with no matrix mode chosen
 * since the window opened, a pop below the window's first entry or a stack overflow makes it unknown. {@link #read}
 * answers only when both tops are known. Calls the mirror can't see (direct {@code GL11} matrix calls, other mods)
 * make it wrong without it knowing: {@code -Dvelox.noGlGet=verify} and the periodic check exist for that.</p>
 *
 * <p>Matrices are column-major, as GL keeps them. Render thread only. Velox (a fork of Celeritas, LGPL-3.0), added
 * 2026-12-17.</p>
 */
public final class GlMatrixMirror {
    public static final int GL_MODELVIEW = 0x1700;
    public static final int GL_PROJECTION = 0x1701;
    public static final int GL_TEXTURE = 0x1702;

    private static final int MODE_UNKNOWN = -1;
    private static final int MODE_OTHER = 2;
    private static final int MODELVIEW = 0;
    private static final int PROJECTION = 1;

    private static final int[] DEPTHS = { 64, 16 };

    private final float[][][] stacks = new float[2][][];
    private final boolean[][] known = new boolean[2][];
    private final int[] depth = new int[2];

    private int mode = MODE_UNKNOWN;
    private boolean open;
    private int pauseDepth;
    private long lostTracking;

    private final float[] op = new float[16];
    private final float[] product = new float[16];

    public GlMatrixMirror() {
        for (int s = 0; s < 2; s++) {
            this.stacks[s] = new float[DEPTHS[s]][16];
            this.known[s] = new boolean[DEPTHS[s]];
        }
    }

    /** Opens a tracking window (1.8.9: the camera setup). Forgets everything; the game loads identities next. */
    public void beginWindow() {
        this.open = true;
        this.pauseDepth = 0;
        this.mode = MODE_UNKNOWN;

        for (int s = 0; s < 2; s++) {
            this.depth[s] = 0;
            this.known[s][0] = false;
        }
    }

    /** Closes the window. {@link #read} answers false until the next one. */
    public void endWindow() {
        this.open = false;
        this.pauseDepth = 0;
    }

    /** Stops tracking until {@link #resume()}, assuming the calls in between leave both stacks as they found them. */
    public void pause() {
        this.pauseDepth++;
    }

    public void resume() {
        if (this.pauseDepth > 0) {
            this.pauseDepth--;
        }
    }

    private boolean tracking() {
        return this.open && this.pauseDepth == 0;
    }

    /** How often tracking was lost inside a window (unknown mode, pop below the window's first entry, overflow). */
    public long lostTracking() {
        return this.lostTracking;
    }

    /**
     * Copies the top of both stacks, if both are known and a window is open (paused or not).
     *
     * @return false, writing nothing, when either matrix isn't known
     */
    public boolean read(float[] projection, float[] modelView) {
        if (!this.open || !this.known[PROJECTION][this.depth[PROJECTION]] || !this.known[MODELVIEW][this.depth[MODELVIEW]]) {
            return false;
        }

        System.arraycopy(this.stacks[PROJECTION][this.depth[PROJECTION]], 0, projection, 0, 16);
        System.arraycopy(this.stacks[MODELVIEW][this.depth[MODELVIEW]], 0, modelView, 0, 16);
        return true;
    }

    public void matrixMode(int glMode) {
        if (!tracking()) {
            return;
        }

        switch (glMode) {
            case GL_MODELVIEW:
                this.mode = MODELVIEW;
                break;
            case GL_PROJECTION:
                this.mode = PROJECTION;
                break;
            default:
                this.mode = MODE_OTHER;
                break;
        }
    }

    // A change to an unknown stack: both tops become unknown.
    private boolean unknownMode() {
        if (this.mode == MODE_UNKNOWN) {
            this.known[MODELVIEW][this.depth[MODELVIEW]] = false;
            this.known[PROJECTION][this.depth[PROJECTION]] = false;
            this.lostTracking++;
            return true;
        }

        return false;
    }

    public void loadIdentity() {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float[] top = this.stacks[this.mode][this.depth[this.mode]];
        identity(top);
        this.known[this.mode][this.depth[this.mode]] = true;
    }

    public void pushMatrix() {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        int s = this.mode;
        int d = this.depth[s];

        if (d + 1 >= DEPTHS[s]) {
            // deeper than the mirror keeps: the entry is lost, and so is everything popped back to
            this.known[s][d] = false;
            this.lostTracking++;
            return;
        }

        System.arraycopy(this.stacks[s][d], 0, this.stacks[s][d + 1], 0, 16);
        this.known[s][d + 1] = this.known[s][d];
        this.depth[s] = d + 1;
    }

    public void popMatrix() {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        int s = this.mode;

        if (this.depth[s] == 0) {
            // popping back past where the window started: GL restores something the mirror never saw
            this.known[s][0] = false;
            this.lostTracking++;
            return;
        }

        this.depth[s]--;
    }

    public void translate(double x, double y, double z) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float fx = (float) x;
        float fy = (float) y;
        float fz = (float) z;
        float[] m = this.stacks[this.mode][this.depth[this.mode]];

        m[12] += m[0] * fx + m[4] * fy + m[8] * fz;
        m[13] += m[1] * fx + m[5] * fy + m[9] * fz;
        m[14] += m[2] * fx + m[6] * fy + m[10] * fz;
        m[15] += m[3] * fx + m[7] * fy + m[11] * fz;
    }

    public void scale(double x, double y, double z) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float fx = (float) x;
        float fy = (float) y;
        float fz = (float) z;
        float[] m = this.stacks[this.mode][this.depth[this.mode]];

        for (int i = 0; i < 4; i++) {
            m[i] *= fx;
            m[4 + i] *= fy;
            m[8 + i] *= fz;
        }
    }

    /** {@code glRotatef}: angle in degrees about (x, y, z), which GL normalizes. */
    public void rotate(float angleDegrees, float x, float y, float z) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float len = (float) Math.sqrt(x * x + y * y + z * z);

        if (len == 0.0F) {
            return;
        }

        if (len != 1.0F) {
            x /= len;
            y /= len;
            z /= len;
        }

        double radians = Math.toRadians(angleDegrees);
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        float t = 1.0F - c;
        float[] r = this.op;

        identity(r);
        r[0] = x * x * t + c;
        r[1] = y * x * t + z * s;
        r[2] = x * z * t - y * s;
        r[4] = x * y * t - z * s;
        r[5] = y * y * t + c;
        r[6] = y * z * t + x * s;
        r[8] = x * z * t + y * s;
        r[9] = y * z * t - x * s;
        r[10] = z * z * t + c;
        multiply(r);
    }

    /** {@code glMultMatrixf}: multiplies by 16 column-major values starting at {@code offset}. */
    public void multMatrix(float[] values, int offset) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        System.arraycopy(values, offset, this.op, 0, 16);
        multiply(this.op);
    }

    /** {@code glOrtho}. */
    public void ortho(double left, double right, double bottom, double top, double zNear, double zFar) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float[] o = this.op;
        identity(o);
        o[0] = (float) (2.0 / (right - left));
        o[5] = (float) (2.0 / (top - bottom));
        o[10] = (float) (-2.0 / (zFar - zNear));
        o[12] = (float) (-(right + left) / (right - left));
        o[13] = (float) (-(top + bottom) / (top - bottom));
        o[14] = (float) (-(zFar + zNear) / (zFar - zNear));
        multiply(o);
    }

    /**
     * {@code gluPerspective} as LWJGL 2's {@code Project} computes it (float maths, no change when the arguments are
     * degenerate), multiplied onto the current matrix.
     */
    public void perspective(float fovy, float aspect, float zNear, float zFar) {
        if (!tracking() || unknownMode() || this.mode == MODE_OTHER) {
            return;
        }

        float radians = fovy / 2.0F * (float) Math.PI / 180.0F;
        float deltaZ = zFar - zNear;
        float sine = (float) Math.sin(radians);

        if (deltaZ == 0.0F || sine == 0.0F || aspect == 0.0F) {
            return;
        }

        float cotangent = (float) Math.cos(radians) / sine;
        float[] p = this.op;

        identity(p);
        p[0] = cotangent / aspect;
        p[5] = cotangent;
        p[10] = -(zFar + zNear) / deltaZ;
        p[11] = -1.0F;
        p[14] = -2.0F * zNear * zFar / deltaZ;
        p[15] = 0.0F;
        multiply(p);
    }

    // top = top * n
    private void multiply(float[] n) {
        float[] m = this.stacks[this.mode][this.depth[this.mode]];
        float[] r = this.product;

        for (int col = 0; col < 4; col++) {
            float n0 = n[col * 4];
            float n1 = n[col * 4 + 1];
            float n2 = n[col * 4 + 2];
            float n3 = n[col * 4 + 3];

            for (int row = 0; row < 4; row++) {
                r[col * 4 + row] = m[row] * n0 + m[4 + row] * n1 + m[8 + row] * n2 + m[12 + row] * n3;
            }
        }

        System.arraycopy(r, 0, m, 0, 16);
    }

    private static void identity(float[] m) {
        for (int i = 0; i < 16; i++) {
            m[i] = (i % 5 == 0) ? 1.0F : 0.0F;
        }
    }
}
