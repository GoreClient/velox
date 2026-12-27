package org.taumc.velox.gui;

/**
 * A 2D panel drawn from a {@link DrawRecording}: vanilla draws it once while its calls are recorded, and later frames
 * replay the recording as long as the panel's keys are unchanged and the recording is younger than a maximum age.
 *
 * <p>Keys: one object compared by reference (e.g. the scoreboard objective), two ints (e.g. the scaled screen size),
 * and a change stamp. Two recordings are kept: the one being replayed, and a scratch one being recorded, swapped when
 * a recording finishes, so neither allocation nor copying happens per frame. In verify mode the caller records every
 * frame and {@link #finishCheck} compares the fresh recording with the cached one.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class RecordedPanel {
    private DrawRecording cached = new DrawRecording();
    private DrawRecording scratch = new DrawRecording();
    private boolean valid;
    private boolean recording;
    private Object keyObject;
    private int keyA;
    private int keyB;
    private int keyStamp;
    private long recordedAt;

    /** Whether the cached recording is valid for these keys and younger than {@code maxAgeNanos}. */
    public boolean canReplay(Object keyObject, int keyA, int keyB, int stamp, long nowNanos, long maxAgeNanos) {
        return this.valid && this.keyObject == keyObject && this.keyA == keyA && this.keyB == keyB && this.keyStamp == stamp
                && nowNanos - this.recordedAt < maxAgeNanos;
    }

    public DrawRecording cached() {
        return this.cached;
    }

    /** Starts recording into the scratch recording (cleared). */
    public DrawRecording beginRecording() {
        this.scratch.clear();
        this.recording = true;
        return this.scratch;
    }

    /** The recording in progress, or null when none is. */
    public DrawRecording recording() {
        return this.recording ? this.scratch : null;
    }

    /** Ends a recording that completed normally and makes it the cached one for these keys. */
    public void finishRecording(Object keyObject, int keyA, int keyB, int stamp, long nowNanos) {
        if (!this.recording) {
            return;
        }

        DrawRecording done = this.scratch;
        this.scratch = this.cached;
        this.cached = done;
        this.recording = false;
        this.valid = true;
        this.keyObject = keyObject;
        this.keyA = keyA;
        this.keyB = keyB;
        this.keyStamp = stamp;
        this.recordedAt = nowNanos;
    }

    /**
     * Verify mode: ends a recording made while the cache claimed to be valid, compares it with the cached one, and keeps
     * the cache as it was. Returns null when they match, else a description of the first difference (the cache is then
     * dropped, so the next frame records afresh).
     */
    public String finishCheck() {
        if (!this.recording) {
            return null;
        }

        this.recording = false;

        if (this.scratch.sameAs(this.cached)) {
            return null;
        }

        String difference = this.cached.describeDifference(this.scratch);
        this.valid = false;
        return difference;
    }

    /** Drops a recording that didn't complete (the panel threw, or wasn't drawn). */
    public void abortRecording() {
        this.recording = false;
    }

    /** Forgets the cached recording. */
    public void invalidate() {
        this.valid = false;
        this.keyObject = null;
    }
}
