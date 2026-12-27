package org.taumc.velox.vulkan;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongRBTreeSet;

/**
 * Who owns which part of one large buffer. Best fit, neighbours are joined again. A freed range is only handed out
 * again once the engine builds a later frame, because uploads of a frame run before all of its draws.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkHeap {
    /** What the heap needs from the engine. */
    public interface Backing {
        /** The number of the frame being built. */
        long frame();

        /** Makes the buffer this many units long and keeps its content. */
        void grow(int units);
    }

    private final Backing backing;
    private final int first, limit;
    private int capacity;
    private int used;

    // start << 32 | length, and length << 32 | start
    private final LongRBTreeSet byStart = new LongRBTreeSet(), byLength = new LongRBTreeSet();

    private final LongArrayList resting = new LongArrayList();
    private long restingSince;

    /**
     * @param first    units at the start that are never handed out
     * @param capacity units the buffer has now
     * @param limit    units it may ever have
     */
    public VkHeap(Backing backing, int first, int capacity, int limit) {
        if (first < 0 || capacity <= first || limit < capacity) {
            throw new IllegalArgumentException(first + ", " + capacity + ", " + limit);
        }

        this.backing = backing;
        this.first = first;
        this.capacity = capacity;
        this.limit = limit;
        this.addFree(first, capacity - first);
    }

    /** {@return the first unit of a range of this length; the buffer grows if there is none} */
    public int allocate(int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("length " + length);
        }

        this.wake();

        var fits = this.byLength.tailSet((long) length << 32);

        if (fits.isEmpty()) {
            this.grow(length);
            fits = this.byLength.tailSet((long) length << 32);
        }

        long entry = fits.firstLong();
        int start = (int) entry, room = (int) (entry >>> 32);
        this.removeFree(start, room);

        if (room > length) {
            this.addFree(start + length, room - length);
        }

        this.used += length;
        return start;
    }

    public void free(int start, int length) {
        if (start < this.first || length <= 0 || start + length > this.capacity) {
            throw new IllegalArgumentException("not a range of this heap: " + start + ", " + length);
        }

        this.wake();
        this.restingSince = this.backing.frame();
        this.resting.add((long) start << 32 | length);
        this.used -= length;
    }

    /** Takes back what was freed while an earlier frame was built. */
    private void wake() {
        if (this.resting.isEmpty() || this.restingSince == this.backing.frame()) {
            return;
        }

        for (int i = 0; i < this.resting.size(); i++) {
            long range = this.resting.getLong(i);
            this.join((int) (range >>> 32), (int) range);
        }

        this.resting.clear();
    }

    private void join(int start, int length) {
        long at = (long) start << 32;
        var before = this.byStart.headSet(at);

        if (!before.isEmpty()) {
            long entry = before.lastLong();
            int s = (int) (entry >>> 32), n = (int) entry;

            if (s + n > start) {
                throw new IllegalStateException("freed twice: " + start + ", " + length);
            }

            if (s + n == start) {
                this.removeFree(s, n);
                start = s;
                length += n;
            }
        }

        var after = this.byStart.tailSet(at);

        if (!after.isEmpty()) {
            long entry = after.firstLong();
            int s = (int) (entry >>> 32), n = (int) entry;

            if (s < start + length) {
                throw new IllegalStateException("freed twice: " + start + ", " + length);
            }

            if (s == start + length) {
                this.removeFree(s, n);
                length += n;
            }
        }

        this.addFree(start, length);
    }

    private void grow(int needed) {
        int missing = needed - this.freeAtTheEnd();
        long wanted = Math.min(this.limit, Math.max(this.capacity * 2L, (long) this.capacity + missing));

        if (wanted - this.capacity < missing) {
            throw new OutOfMemoryError("Terrain does not fit: " + this.used + " of at most " + this.limit + " units in use, " + needed + " more needed");
        }

        int old = this.capacity;
        this.backing.grow((int) wanted);
        this.capacity = (int) wanted;
        this.join(old, this.capacity - old);
    }

    private int freeAtTheEnd() {
        if (this.byStart.isEmpty()) {
            return 0;
        }

        long entry = this.byStart.lastLong();
        return (int) (entry >>> 32) + (int) entry == this.capacity ? (int) entry : 0;
    }

    private void addFree(int start, int length) {
        this.byStart.add((long) start << 32 | length);
        this.byLength.add((long) length << 32 | start);
    }

    private void removeFree(int start, int length) {
        this.byStart.remove((long) start << 32 | length);
        this.byLength.remove((long) length << 32 | start);
    }

    public int used() {
        return this.used;
    }

    public int capacity() {
        return this.capacity;
    }

    /** {@return the longest range that can be handed out now without growing} */
    public int longestFree() {
        this.wake();
        return this.byLength.isEmpty() ? 0 : (int) (this.byLength.lastLong() >>> 32);
    }

    /** {@return the number of separate free ranges} */
    public int holes() {
        this.wake();
        return this.byStart.size();
    }
}
