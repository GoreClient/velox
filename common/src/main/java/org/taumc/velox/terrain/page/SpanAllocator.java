package org.taumc.velox.terrain.page;

import java.util.Map;
import java.util.TreeMap;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the sub-allocator of one terrain page ({@code -Dvelox.pageArena}). Hands
 * out spans of a fixed-size range in whole units (the region geometry arena's element size). Best fit over the free
 * blocks; freeing coalesces with both neighbours, so the free list never holds two adjacent blocks. A page holds a
 * few dozen region spans at most, so plain tree maps are fast enough and keep the logic obvious.
 *
 * <p>Not thread-safe (render thread only).</p>
 */
public final class SpanAllocator {
    private final int capacity;

    /** offset -> length of every free block */
    private final TreeMap<Integer, Integer> free = new TreeMap<>();

    /** offset -> length of every allocated span */
    private final TreeMap<Integer, Integer> used = new TreeMap<>();

    private long usedUnits;

    public SpanAllocator(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }

        this.capacity = capacity;
        this.free.put(0, capacity);
    }

    public int capacity() {
        return this.capacity;
    }

    public long usedUnits() {
        return this.usedUnits;
    }

    public int spanCount() {
        return this.used.size();
    }

    public boolean isEmpty() {
        return this.used.isEmpty();
    }

    /** {@return the size of the largest free block} */
    public int largestFree() {
        int largest = 0;

        for (int length : this.free.values()) {
            largest = Math.max(largest, length);
        }

        return largest;
    }

    /** {@return the number of free blocks (1 when empty, more when fragmented)} */
    public int freeBlockCount() {
        return this.free.size();
    }

    /** {@return the offset of a new span of {@code length} units, best fit, or -1 if no free block is big enough} */
    public int allocate(int length) {
        if (length <= 0) {
            throw new IllegalArgumentException("length must be positive");
        }

        int bestOffset = -1;
        int bestLength = Integer.MAX_VALUE;

        for (Map.Entry<Integer, Integer> e : this.free.entrySet()) {
            int blockLength = e.getValue();

            if (blockLength >= length && blockLength < bestLength) {
                bestOffset = e.getKey();
                bestLength = blockLength;

                if (blockLength == length) {
                    break;
                }
            }
        }

        if (bestOffset < 0) {
            return -1;
        }

        this.free.remove(bestOffset);

        if (bestLength > length) {
            this.free.put(bestOffset + length, bestLength - length);
        }

        this.used.put(bestOffset, length);
        this.usedUnits += length;

        return bestOffset;
    }

    /**
     * Grows the span at {@code offset} to {@code newLength} in place, if the block right after it is free and big
     * enough. {@return whether it grew}
     */
    public boolean tryGrow(int offset, int newLength) {
        Integer length = this.used.get(offset);

        if (length == null) {
            throw new IllegalArgumentException("No span at " + offset);
        }

        if (newLength <= length) {
            return newLength == length;
        }

        int end = offset + length;
        Integer next = this.free.get(end);
        int extra = newLength - length;

        if (next == null || next < extra) {
            return false;
        }

        this.free.remove(end);

        if (next > extra) {
            this.free.put(end + extra, next - extra);
        }

        this.used.put(offset, newLength);
        this.usedUnits += extra;

        return true;
    }

    /** Frees the span at {@code offset}, merging it with free neighbours. */
    public void free(int offset) {
        Integer length = this.used.remove(offset);

        if (length == null) {
            throw new IllegalStateException("No span at " + offset + " (double free?)");
        }

        this.usedUnits -= length;

        int start = offset;
        int end = offset + length;

        Map.Entry<Integer, Integer> before = this.free.floorEntry(start);

        if (before != null && before.getKey() + before.getValue() == start) {
            start = before.getKey();
            this.free.remove(start);
        }

        Integer after = this.free.remove(end);

        if (after != null) {
            end += after;
        }

        this.free.put(start, end - start);
    }

    /** {@return the length of the span at {@code offset}, or -1 if there is none} */
    public int lengthOf(int offset) {
        Integer length = this.used.get(offset);
        return length == null ? -1 : length;
    }

    /** Checks the internal invariants; for tests. */
    void verify() {
        long total = 0;
        int cursor = 0;
        TreeMap<Integer, int[]> all = new TreeMap<>();

        for (var e : this.free.entrySet()) {
            all.put(e.getKey(), new int[] { e.getValue(), 1 });
        }

        for (var e : this.used.entrySet()) {
            if (all.put(e.getKey(), new int[] { e.getValue(), 0 }) != null) {
                throw new IllegalStateException("free and used block share offset " + e.getKey());
            }
            total += e.getValue();
        }

        boolean previousFree = false;

        for (var e : all.entrySet()) {
            if (e.getKey() != cursor) {
                throw new IllegalStateException("gap or overlap at " + cursor);
            }

            boolean isFree = e.getValue()[1] == 1;

            if (isFree && previousFree) {
                throw new IllegalStateException("adjacent free blocks at " + cursor);
            }

            previousFree = isFree;
            cursor += e.getValue()[0];
        }

        if (cursor != this.capacity) {
            throw new IllegalStateException("blocks cover " + cursor + " of " + this.capacity);
        }

        if (total != this.usedUnits) {
            throw new IllegalStateException("usedUnits " + this.usedUnits + " != " + total);
        }
    }
}
