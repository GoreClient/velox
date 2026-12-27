package org.taumc.velox.frame;

/**
 * One list of recorded draw packets, struct-of-arrays: a {@link PacketKey} per packet and a fixed run of ints (mode,
 * first, count, arena offset, instance count, uniform offset). Recording touches no GL, so any thread can record into
 * its own list; {@link #addAll} merges lists before a flush, and {@link StateTracker#flush} sorts, draws and clears.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class DrawPackets {
    static final int MODE = 0;
    static final int FIRST = 1;
    static final int COUNT = 2;
    static final int ARENA_OFFSET = 3;
    static final int INSTANCES = 4;
    static final int UNIFORM_OFFSET = 5;
    static final int STRIDE = 6;

    long[] keys;
    int[] data;
    int size;
    private int sequence;

    public DrawPackets() {
        this(64);
    }

    public DrawPackets(int capacity) {
        this.keys = new long[Math.max(1, capacity)];
        this.data = new int[Math.max(1, capacity) * STRIDE];
    }

    /**
     * Records one draw.
     *
     * @param mode          GL primitive mode
     * @param first         first vertex (or index) of the draw
     * @param count         vertex (or index) count
     * @param arenaOffset   byte offset of its vertex data in the frame arena, or -1 for geometry kept elsewhere
     * @param instances     instance count (1 for a plain draw)
     * @param uniformOffset byte offset of its per-draw data (a 4x3 model-view, colour, ...) in the arena, or -1
     * @return the packet's index in this list
     */
    public int record(long key, int mode, int first, int count, int arenaOffset, int instances, int uniformOffset) {
        if (this.size == this.keys.length) {
            this.grow(this.size * 2);
        }

        int i = this.size++;
        this.keys[i] = key;
        int o = i * STRIDE;
        this.data[o + MODE] = mode;
        this.data[o + FIRST] = first;
        this.data[o + COUNT] = count;
        this.data[o + ARENA_OFFSET] = arenaOffset;
        this.data[o + INSTANCES] = instances;
        this.data[o + UNIFORM_OFFSET] = uniformOffset;
        return i;
    }

    /** The next submission number for an ordered phase's order field (saturates at the field's maximum). */
    public int nextSequence() {
        int max = (1 << PacketKey.ORDER_BITS) - 1;
        return this.sequence < max ? this.sequence++ : max;
    }

    /** Appends {@code other}'s packets (e.g. another thread's list) and clears it. */
    public void addAll(DrawPackets other) {
        if (other.size == 0) {
            return;
        }

        if (this.size + other.size > this.keys.length) {
            this.grow(Math.max(this.keys.length * 2, this.size + other.size));
        }

        System.arraycopy(other.keys, 0, this.keys, this.size, other.size);
        System.arraycopy(other.data, 0, this.data, this.size * STRIDE, other.size * STRIDE);
        this.size += other.size;
        other.clear();
    }

    public int size() {
        return this.size;
    }

    public long key(int i) {
        return this.keys[i];
    }

    public int field(int i, int field) {
        return this.data[i * STRIDE + field];
    }

    public void clear() {
        this.size = 0;
        this.sequence = 0;
    }

    private void grow(int capacity) {
        long[] k = new long[capacity];
        int[] d = new int[capacity * STRIDE];
        System.arraycopy(this.keys, 0, k, 0, this.size);
        System.arraycopy(this.data, 0, d, 0, this.size * STRIDE);
        this.keys = k;
        this.data = d;
    }
}
