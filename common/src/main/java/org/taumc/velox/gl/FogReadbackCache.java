package org.taumc.velox.gl;

/**
 * Remembers the fixed-function fog values a front end reads back from GL for terrain.
 *
 * <p>Celeritas asks for the fog state (on, mode, start, end, density) each time a terrain pass sets up its shader, and
 * the old front ends answer every question with a {@code glGet}, which makes the driver catch up with queued work
 * first. While one layer is drawn only the chunk renderer runs, and it never changes fixed-function fog, so a value
 * read once stays valid until the layer ends. Outside a layer every read goes to GL, as upstream.</p>
 *
 * <p>With {@code -Dvelox.noGlGet=on} (see {@link GlReadbackGuard}) a value read in the frame's first layer is also
 * used by its later layers. That assumes the game sets the same fog before each layer of a frame, which
 * {@code verify} mode checks.</p>
 *
 * <p>A front end that captures fog where the game sets it can add that capture as an exact source
 * ({@link #setCapture}). Then {@code on} answers every read from the capture (inside and outside layers, so no fog
 * {@code glGet} at all), and {@code verify} compares every GL read with the capture. Without one, {@code on} falls back
 * to the frame's first read as above.</p>
 *
 * <p>Render thread only. Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17; capture source added 2026-12-17
 * (round 3).</p>
 */
public final class FogReadbackCache {
    /** {@code GL_FOG} enabled: 1 or 0. */
    public static final int ENABLED = 0;
    /** {@code GL_FOG_MODE}, as a GL enum value. */
    public static final int MODE = 1;
    /** {@code GL_FOG_START}. */
    public static final int START = 2;
    /** {@code GL_FOG_END}. */
    public static final int END = 3;
    /** {@code GL_FOG_DENSITY}. */
    public static final int DENSITY = 4;

    static final int FIELD_COUNT = 5;

    /** Reads one fog value from GL. Integer values are returned exactly (GL enums fit a float's mantissa). */
    @FunctionalInterface
    public interface Reader {
        float read(int field);
    }

    private final Reader reader;
    private final boolean memoize;
    private final GlReadbackGuard guard;

    // Fog as captured where the game sets it, or null when the front end has no capture.
    private Reader capture;

    private final float[] layerValues = new float[FIELD_COUNT];
    private int layerValid;
    private boolean inLayer;

    // The first value read for each field in this frame's layers: what later layers use (on) or are compared with
    // (verify, and check frames of on).
    private final float[] frameValues = new float[FIELD_COUNT];
    private int frameValid;

    /**
     * @param reader  reads a value from GL
     * @param memoize whether to remember values within a layer; {@code false} makes every read go to GL
     * @param guard   decides per frame whether to use the frame's values or GL ({@code -Dvelox.noGlGet})
     */
    public FogReadbackCache(Reader reader, boolean memoize, GlReadbackGuard guard) {
        this.reader = reader;
        this.memoize = memoize;
        this.guard = guard;
    }

    /**
     * Adds (or, with null, removes) a capture of the fog state taken where the game sets it. It must answer exactly as
     * {@link #reader} would (same rounding).
     */
    public void setCapture(Reader capture) {
        this.capture = capture;
    }

    public boolean hasCapture() {
        return this.capture != null;
    }

    /** Called once per frame, before its terrain layers (after {@link GlReadbackGuard#beginFrame()}). */
    public void beginFrame() {
        this.frameValid = 0;
    }

    /** Called before a terrain layer's passes are drawn. */
    public void beginLayer() {
        this.inLayer = true;
        this.layerValid = 0;
    }

    /** Called after a terrain layer's passes are drawn, also when drawing threw. */
    public void endLayer() {
        this.inLayer = false;
        this.layerValid = 0;
    }

    public boolean isInLayer() {
        return this.inLayer;
    }

    /** {@return the value of one fog field: from GL, or remembered from earlier in the same layer or frame} */
    public float get(int field) {
        checkField(field);

        Reader capture = this.capture;

        if (capture != null) {
            return this.getWithCapture(field, capture);
        }

        if (!this.inLayer) {
            return this.reader.read(field);
        }

        int bit = 1 << field;

        if (this.guard.useCached()) {
            if ((this.frameValid & bit) == 0) {
                this.frameValues[field] = this.reader.read(field);
                this.frameValid |= bit;
            }

            return this.frameValues[field];
        }

        if (this.memoize && (this.layerValid & bit) != 0) {
            return this.layerValues[field];
        }

        float value = this.reader.read(field);

        if (this.memoize) {
            this.layerValues[field] = value;
            this.layerValid |= bit;
        }

        if (this.guard.comparing()) {
            if ((this.frameValid & bit) == 0) {
                this.frameValues[field] = value;
                this.frameValid |= bit;
            } else if (GlReadbackGuard.sameExact(this.frameValues[field], value)) {
                this.guard.matched();
            } else {
                this.guard.mismatched(fieldName(field), "the frame's first terrain layer read " + this.frameValues[field]
                        + ", a later layer read " + value);
            }
        }

        return value;
    }

    private float getWithCapture(int field, Reader capture) {
        if (this.guard.useCached()) {
            return capture.read(field);
        }

        int bit = 1 << field;
        float value;

        if (this.inLayer && this.memoize && (this.layerValid & bit) != 0) {
            return this.layerValues[field];
        }

        value = this.reader.read(field);

        if (this.inLayer && this.memoize) {
            this.layerValues[field] = value;
            this.layerValid |= bit;
        }

        if (this.guard.comparing()) {
            float captured = capture.read(field);

            if (GlReadbackGuard.sameExact(captured, value)) {
                this.guard.matched();
            } else {
                this.guard.mismatched(fieldName(field), "GL " + value + ", captured where the game set it " + captured
                        + (this.inLayer ? " (in a terrain layer)" : " (outside terrain layers)"));
            }
        }

        return value;
    }

    static void checkField(int field) {
        if (field < 0 || field >= FIELD_COUNT) {
            throw new IllegalArgumentException("Unknown fog field " + field);
        }
    }

    static String fieldName(int field) {
        switch (field) {
            case ENABLED:
                return "GL_FOG";
            case MODE:
                return "GL_FOG_MODE";
            case START:
                return "GL_FOG_START";
            case END:
                return "GL_FOG_END";
            case DENSITY:
                return "GL_FOG_DENSITY";
            default:
                return "fog field " + field;
        }
    }
}
