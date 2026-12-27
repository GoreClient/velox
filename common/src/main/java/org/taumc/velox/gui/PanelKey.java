package org.taumc.velox.gui;

import java.util.Arrays;

/**
 * The inputs of a retained HUD panel, gathered each frame as a short list of ints (floats by their bits) and object
 * references, and compared with the previous frame's. {@link #end()} returns a generation number that changes exactly
 * when the inputs changed, so it can be used as a {@link RecordedPanel} stamp. Allocation-free once the arrays are big
 * enough.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.retainedHud}).</p>
 */
public final class PanelKey {
    private int[] values = new int[16];
    private int[] lastValues = new int[16];
    private Object[] refs = new Object[4];
    private Object[] lastRefs = new Object[4];
    private int valueCount;
    private int refCount;
    private int lastValueCount = -1;
    private int lastRefCount = -1;
    private int generation;

    public PanelKey begin() {
        this.valueCount = 0;
        this.refCount = 0;
        return this;
    }

    public PanelKey put(int value) {
        if (this.valueCount == this.values.length) {
            this.values = Arrays.copyOf(this.values, this.valueCount * 2);
        }

        this.values[this.valueCount++] = value;
        return this;
    }

    public PanelKey put(float value) {
        return this.put(Float.floatToIntBits(value));
    }

    public PanelKey put(boolean value) {
        return this.put(value ? 1 : 0);
    }

    /** An input compared by reference (an entity, a world). */
    public PanelKey ref(Object value) {
        if (this.refCount == this.refs.length) {
            this.refs = Arrays.copyOf(this.refs, this.refCount * 2);
        }

        this.refs[this.refCount++] = value;
        return this;
    }

    /** Ends this frame's inputs; the generation moves when they differ from the previous frame's. */
    public int end() {
        if (!this.same()) {
            if (this.lastValues.length < this.valueCount) {
                this.lastValues = new int[this.values.length];
            }

            if (this.lastRefs.length < this.refCount) {
                this.lastRefs = new Object[this.refs.length];
            }

            System.arraycopy(this.values, 0, this.lastValues, 0, this.valueCount);
            Arrays.fill(this.lastRefs, null);
            System.arraycopy(this.refs, 0, this.lastRefs, 0, this.refCount);
            this.lastValueCount = this.valueCount;
            this.lastRefCount = this.refCount;
            this.generation++;
        }

        Arrays.fill(this.refs, 0, this.refCount, null); // don't keep this frame's objects alive twice
        return this.generation;
    }

    private boolean same() {
        if (this.valueCount != this.lastValueCount || this.refCount != this.lastRefCount) {
            return false;
        }

        for (int i = 0; i < this.valueCount; i++) {
            if (this.values[i] != this.lastValues[i]) {
                return false;
            }
        }

        for (int i = 0; i < this.refCount; i++) {
            if (this.refs[i] != this.lastRefs[i]) {
                return false;
            }
        }

        return true;
    }
}
