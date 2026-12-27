package org.taumc.velox.gl;

import org.apache.logging.log4j.LogManager;
import org.taumc.velox.VeloxFrontendTuning.NoGlGetMode;

import java.util.function.Consumer;

/**
 * Decides, frame by frame, whether terrain uses Velox's cached GL state or reads it back from GL, and keeps the score
 * when the two are compared ({@code -Dvelox.noGlGet}).
 *
 * <ul>
 *     <li>{@code OFF}: always read from GL.</li>
 *     <li>{@code VERIFY}: always read from GL, and compare with the cached values every frame.</li>
 *     <li>{@code ON}: use the cached values, except on check frames (the first, then every {@code checkInterval}),
 *     which read from GL and compare. The first difference turns the caches off for the rest of the session.</li>
 * </ul>
 *
 * <p>Render thread only. Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17.</p>
 */
public final class GlReadbackGuard {
    /** Most mismatches logged in full in verify mode. The F3 line keeps counting after that. */
    static final int MAX_LOGGED_MISMATCHES = 8;

    private final NoGlGetMode mode;
    private final int checkInterval;
    private final Consumer<String> log;

    private long frames;
    private boolean checkThisFrame;
    private boolean fellBack;
    private long comparisons;
    private long mismatches;
    private String fallbackReason;

    public GlReadbackGuard(NoGlGetMode mode, int checkInterval, Consumer<String> log) {
        this.mode = mode;
        this.checkInterval = checkInterval;
        this.log = log;

        if (mode == NoGlGetMode.ON) {
            log.accept("Velox: -Dvelox.noGlGet=on: terrain uses the matrices vanilla read for its frustum and fog read once"
                    + " per frame" + (checkInterval > 0 ? ", checked against GL every " + checkInterval + " frames" : ", never checked"));
        } else if (mode == NoGlGetMode.VERIFY) {
            log.accept("Velox: -Dvelox.noGlGet=verify: terrain reads from GL as usual and compares with what noGlGet=on would use");
        }
    }

    /** A guard that logs to the "Velox" logger. */
    public static GlReadbackGuard create(NoGlGetMode mode, int checkInterval) {
        var logger = LogManager.getLogger("Velox");
        return new GlReadbackGuard(mode, checkInterval, message -> logger.warn(message));
    }

    public NoGlGetMode mode() {
        return this.mode;
    }

    /** {@code false} in {@code OFF} mode, where no cached value is ever needed, so nothing needs capturing. */
    public boolean isEnabled() {
        return this.mode != NoGlGetMode.OFF;
    }

    /** Starts a frame (one terrain setup followed by its layers). */
    public void beginFrame() {
        this.frames++;

        switch (this.mode) {
            case VERIFY:
                this.checkThisFrame = true;
                break;
            case ON:
                this.checkThisFrame = !this.fellBack && this.checkInterval > 0 && (this.frames - 1) % this.checkInterval == 0;
                break;
            default:
                this.checkThisFrame = false;
                break;
        }
    }

    /** {@return true if cached values replace GL reads in this frame} */
    public boolean useCached() {
        return this.mode == NoGlGetMode.ON && !this.fellBack && !this.checkThisFrame;
    }

    /** {@return true if GL reads in this frame are compared with the cached values} */
    public boolean comparing() {
        return this.checkThisFrame && !this.fellBack;
    }

    public boolean hasFallenBack() {
        return this.fellBack;
    }

    public long comparisons() {
        return this.comparisons;
    }

    public long mismatches() {
        return this.mismatches;
    }

    /** Records a comparison where GL and the cache agreed. */
    public void matched() {
        this.comparisons++;
    }

    /**
     * Records a comparison where GL and the cache disagreed. In {@code ON} mode this turns the caches off for the rest
     * of the session.
     *
     * @param what   which value differed
     * @param detail how it differed
     */
    public void mismatched(String what, String detail) {
        this.comparisons++;
        this.mismatches++;

        if (this.mode == NoGlGetMode.ON) {
            if (!this.fellBack) {
                this.fellBack = true;
                this.checkThisFrame = false;
                this.fallbackReason = what;
                this.log.accept("Velox: -Dvelox.noGlGet=on: " + what + " differed from GL in frame " + this.frames + " ("
                        + detail + "); reading from GL for the rest of the session");
            }
        } else if (this.mismatches <= MAX_LOGGED_MISMATCHES) {
            this.log.accept("Velox: -Dvelox.noGlGet=verify: " + what + " differs from GL in frame " + this.frames + " ("
                    + detail + ")" + (this.mismatches == MAX_LOGGED_MISMATCHES ? "; further mismatches are only counted (F3)" : ""));
        }
    }

    /** {@return the F3 line, or null in OFF mode} */
    public String debugLine() {
        switch (this.mode) {
            case VERIFY:
                return "Velox noGlGet: verify, " + this.comparisons + " checks, " + this.mismatches + " mismatches";
            case ON:
                if (this.fellBack) {
                    return "Velox noGlGet: on, fell back to glGet (" + this.fallbackReason + ")";
                }
                return "Velox noGlGet: on, " + this.comparisons + " checks, 0 mismatches";
            default:
                return null;
        }
    }

    /** Exact comparison for values read from GL twice (fog). {@code -0 == 0}; NaN equals NaN. */
    static boolean sameExact(float a, float b) {
        return a == b || (Float.isNaN(a) && Float.isNaN(b));
    }

    /** Comparison for matrices, which may be recomputed by the game with the same inputs: relative tolerance 1e-5. */
    static boolean sameMatrixElement(float a, float b) {
        if (sameExact(a, b)) {
            return true;
        }

        float scale = Math.max(1.0F, Math.max(Math.abs(a), Math.abs(b)));
        return Math.abs(a - b) <= 1.0E-5F * scale;
    }
}
