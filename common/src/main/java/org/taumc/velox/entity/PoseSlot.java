package org.taumc.velox.entity;

/**
 * One cached pose of one entity in one model: the model's part angles and pivots after vanilla posed it (so layers that
 * read the shared model's parts, like held items and armor, see this entity's pose), and a display list holding the
 * model's part walk for that pose. Valid while the model, the parts' visibility, the discrete inputs (sneaking, baby,
 * riding, held items, bow aim) and the scale are the same, and until the tier's interval has passed.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.poseLod}).</p>
 */
public final class PoseSlot {
    /** Floats stored per part: rotation x, y, z, then pivot x, y, z. */
    public static final int FLOATS_PER_PART = 6;

    Object model;
    long visibleMask;
    int key;
    int scaleBits;

    int listId;
    boolean valid;
    int evalTick;
    long lastUsedNanos;
    boolean registered;

    /** Angles and pivots, {@link #FLOATS_PER_PART} per part; the caller fills and reads it. */
    public float[] parts = new float[0];

    boolean sameInputs(Object model, long visibleMask, int key, int scaleBits) {
        return this.model == model && this.visibleMask == visibleMask && this.key == key && this.scaleBits == scaleBits;
    }

    void assign(Object model, long visibleMask, int key, int scaleBits) {
        this.model = model;
        this.visibleMask = visibleMask;
        this.key = key;
        this.scaleBits = scaleBits;
        this.valid = false;
    }

    /** Whether vanilla must pose (and this slot capture) again: never captured, or {@code interval} ticks have passed. */
    public boolean due(int tick, int interval) {
        return !this.valid || this.listId == 0 || tick - this.evalTick >= interval || tick < this.evalTick;
    }

    /** Makes room for {@code count} parts. */
    public float[] partsFor(int count) {
        int n = count * FLOATS_PER_PART;

        if (this.parts.length < n) {
            this.parts = new float[n];
        }

        return this.parts;
    }

    /** Marks a finished capture at {@code tick}. */
    public void captured(int tick, long nowNanos) {
        this.valid = true;
        this.evalTick = tick;
        this.lastUsedNanos = nowNanos;
    }

    public void used(long nowNanos) {
        this.lastUsedNanos = nowNanos;
    }

    public void invalidate() {
        this.valid = false;
    }

    public int listId() {
        return this.listId;
    }
}
