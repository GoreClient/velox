package org.taumc.velox.frame;

/**
 * One streaming buffer for everything drawn outside terrain (plan cpu-frame #4), split into one segment per frame in
 * flight plus slack. Each frame bump-allocates from its segment; the GPU reads what was written after {@link #commit()};
 * a fence after the frame guards the segment until it comes round again. Render thread only, and never between
 * Celeritas's {@code RenderDevice.enterManagedCode()} and {@code exitManagedCode()} (the GL backend binds its buffer
 * behind Celeritas's state tracker).
 *
 * <p>Use: {@code long off = arena.alloc(bytes, 4); if (off == NO_SPACE) drawImmediately(); else write with
 * MemoryUtil.memPut*(arena.address(off) + i, ...)}; before drawing from it, {@link #commit()}. The returned offset is a
 * byte offset in {@link #buffer()}, valid until the end of the frame; {@link #address} is valid only until the next
 * commit. Never read through an address: T1/T2 memory is write-combined. Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-18.</p>
 *
 * <ul>
 * <li>T1 ({@link ArenaTier#PERSISTENT}): mapped once; commit does nothing (coherent mapping).</li>
 * <li>T2 ({@link ArenaTier#MAP_RANGE}): the rest of the segment is mapped (unsynchronised: the fence already waited)
 * at the first allocation after a commit; commit flushes what was written and unmaps, so draws may read it.</li>
 * <li>T3 ({@link ArenaTier#ORPHAN}): writes go to a CPU copy; commit re-specifies the buffer with everything written
 * this frame (the driver keeps the old storage for draws already issued). One segment, no fences.</li>
 * </ul>
 */
public final class FrameArena {
    /** {@link #alloc} found no room (or the arena can't be used this frame): draw without it. */
    public static final long NO_SPACE = -1;

    static final long FENCE_TIMEOUT_NANOS = 250_000_000L;
    static final int FENCE_TRIES = 8; // two seconds in all, then the frame goes without the arena
    static final long T3_GRANULE = 64 * 1024;

    private final ArenaGpu gpu;
    private final ArenaTier tier;
    private final int segments;
    private final long maxSegmentSize;
    private final long[] fences;

    private long segmentSize;
    private int buffer;
    private long persistentAddress; // T1
    private long cpuAddress;        // T3

    private int segment = -1;
    private long cursor;            // bytes used in the current segment
    private long committed;         // bytes of the segment the GPU may read
    private long mapStart = -1;     // T2: buffer offset where the current mapping starts, -1 when unmapped
    private long mapAddress;
    private boolean inFrame;
    private boolean usable;
    private long growTo;
    private String disabledReason;

    // statistics
    private long frames;
    private long lastUsed;
    private long peakUsed;
    private long overflows;
    private long timeouts;
    private long lastWaitNanos;
    private long totalWaitNanos;
    private long commits;
    private long grows;

    private FrameArena(ArenaGpu gpu, ArenaTier tier, int segments, long segmentSize, long maxSegmentSize) {
        this.gpu = gpu;
        this.tier = tier;
        this.segments = tier == ArenaTier.ORPHAN ? 1 : segments;
        this.segmentSize = segmentSize;
        this.maxSegmentSize = Math.max(segmentSize, maxSegmentSize);
        this.fences = new long[this.segments];
    }

    /**
     * Creates the buffer (and the T1 mapping or the T3 CPU copy).
     *
     * @param segments    frames in flight + 2 (ignored for T3, which has one)
     * @param segmentSize starting bytes per segment (the plan starts at 4 MiB)
     * @param maxSegmentSize the most a segment may grow to after overflows
     * @return null if the buffer could not be made
     */
    public static FrameArena create(ArenaGpu gpu, ArenaTier tier, int segments, long segmentSize, long maxSegmentSize) {
        if (segments < 1 || segmentSize <= 0) {
            throw new IllegalArgumentException("segments " + segments + ", segment size " + segmentSize);
        }

        FrameArena arena = new FrameArena(gpu, tier, segments, segmentSize, maxSegmentSize);
        return arena.allocate(segmentSize) ? arena : null;
    }

    private boolean allocate(long size) {
        long total = size * this.segments;

        if (total > Integer.MAX_VALUE) {
            return false; // the backends map through ByteBuffers
        }

        this.buffer = this.gpu.createBuffer(total, this.tier);

        if (this.buffer == 0) {
            return false;
        }

        if (this.tier == ArenaTier.PERSISTENT) {
            this.persistentAddress = this.gpu.mapPersistent(this.buffer, total);

            if (this.persistentAddress == 0) {
                this.gpu.deleteBuffer(this.buffer);
                this.buffer = 0;
                return false;
            }
        } else if (this.tier == ArenaTier.ORPHAN) {
            this.cpuAddress = this.gpu.allocateCpu(size);

            if (this.cpuAddress == 0) {
                this.gpu.deleteBuffer(this.buffer);
                this.buffer = 0;
                return false;
            }
        }

        this.segmentSize = size;
        return true;
    }

    /** Moves to the next segment and waits for the GPU to finish with it. Grows the arena first after an overflow. */
    public void beginFrame() {
        if (this.disabledReason != null) {
            return;
        }

        if (this.inFrame) {
            this.endFrame();
        }

        if (this.growTo > this.segmentSize) {
            this.grow(this.growTo);

            if (this.disabledReason != null) {
                return;
            }
        }

        this.segment = (this.segment + 1) % this.segments;
        this.cursor = 0;
        this.committed = 0;
        this.mapStart = -1;
        this.usable = this.waitForSegment(this.segment);
        this.inFrame = true;
    }

    private boolean waitForSegment(int s) {
        long fence = this.fences[s];

        if (fence == 0) {
            this.lastWaitNanos = 0;
            return true;
        }

        long start = System.nanoTime();

        for (int i = 0; i < FENCE_TRIES; i++) {
            int result = this.gpu.waitFence(fence, FENCE_TIMEOUT_NANOS);

            if (result == ArenaGpu.SIGNALED) {
                this.gpu.deleteFence(fence);
                this.fences[s] = 0;
                this.lastWaitNanos = System.nanoTime() - start;
                this.totalWaitNanos += this.lastWaitNanos;
                return true;
            } else if (result == ArenaGpu.FAILED) {
                this.disable("fence wait failed");
                return false;
            }
        }

        // The GPU still reads this segment: this frame goes without the arena; the fence stays for next time round.
        this.timeouts++;
        this.lastWaitNanos = System.nanoTime() - start;
        return false;
    }

    private void grow(long size) {
        this.releaseGpu();

        if (!this.allocate(size)) {
            this.disable("could not grow to " + this.segments + " x " + (size >> 10) + " KiB");
            return;
        }

        this.grows++;
        this.growTo = 0;
        this.segment = -1;
    }

    /**
     * Reserves {@code bytes} at an {@code align}-byte boundary (a power of two) in this frame's segment.
     *
     * @return the byte offset in {@link #buffer()}, or {@link #NO_SPACE} (the arena grows before the next frame)
     */
    public long alloc(long bytes, int align) {
        if (align <= 0 || (align & (align - 1)) != 0) {
            throw new IllegalArgumentException("alignment " + align);
        }

        if (!this.inFrame || !this.usable || this.disabledReason != null || bytes < 0) {
            return NO_SPACE;
        }

        long start = (this.cursor + align - 1) & -(long) align;
        long end = start + bytes;

        if (end > this.segmentSize) {
            this.overflows++;
            long wanted = Math.max(this.segmentSize * 2, Long.highestOneBit(Math.max(1, end - 1)) << 1);
            this.growTo = Math.max(this.growTo, Math.min(this.maxSegmentSize, wanted));
            return NO_SPACE;
        }

        long segmentBase = this.segmentBase();

        if (this.tier == ArenaTier.MAP_RANGE && this.mapStart < 0) {
            long address = this.gpu.mapRange(this.buffer, segmentBase + start, this.segmentSize - start);

            if (address == 0) {
                this.disable("glMapBufferRange failed");
                return NO_SPACE;
            }

            this.mapStart = segmentBase + start;
            this.mapAddress = address;
        }

        this.cursor = end;
        this.peakUsed = Math.max(this.peakUsed, end);
        return segmentBase + start;
    }

    /** Where to write the bytes of an allocation made since the last {@link #commit()}. Write only, never read. */
    public long address(long offset) {
        long segmentBase = this.segmentBase();

        if (!this.inFrame || offset < segmentBase + this.committed || offset >= segmentBase + this.segmentSize) {
            throw new IllegalStateException("offset " + offset + " is not writable now (committed or another frame's)");
        }

        switch (this.tier) {
            case PERSISTENT:
                return this.persistentAddress + offset;
            case MAP_RANGE:
                if (this.mapStart < 0 || offset < this.mapStart) {
                    throw new IllegalStateException("offset " + offset + " is not mapped");
                }

                return this.mapAddress + (offset - this.mapStart);
            default:
                return this.cpuAddress + (offset - segmentBase);
        }
    }

    /** Makes everything written so far this frame readable by the GPU. Call before drawing from the arena. */
    public void commit() {
        if (!this.inFrame || !this.usable || this.disabledReason != null) {
            return;
        }

        if (this.tier == ArenaTier.MAP_RANGE) {
            if (this.mapStart >= 0) {
                this.gpu.flushAndUnmap(this.buffer, this.segmentBase() + this.cursor - this.mapStart);
                this.mapStart = -1;
                this.commits++;
            }
        } else if (this.tier == ArenaTier.ORPHAN) {
            if (this.cursor > this.committed) {
                long size = Math.min(this.segmentSize, (this.cursor + T3_GRANULE - 1) / T3_GRANULE * T3_GRANULE);
                this.gpu.respecify(this.buffer, size, this.cpuAddress);
                this.commits++;
            }
        }

        this.committed = this.cursor;
    }

    /** Commits, and fences the segment (T1/T2) if anything was written to it. */
    public void endFrame() {
        if (!this.inFrame) {
            return;
        }

        if (this.usable && this.disabledReason == null) {
            this.commit();

            if (this.tier != ArenaTier.ORPHAN && this.cursor > 0) {
                this.fences[this.segment] = this.gpu.fence();
            }
        }

        this.inFrame = false;
        this.lastUsed = this.cursor;
        this.frames++;
    }

    private long segmentBase() {
        return this.tier == ArenaTier.ORPHAN ? 0 : (long) Math.max(0, this.segment) * this.segmentSize;
    }

    private void disable(String reason) {
        this.disabledReason = reason;
        this.usable = false;
        this.releaseGpu();
    }

    private void releaseGpu() {
        if (this.mapStart >= 0) {
            this.gpu.flushAndUnmap(this.buffer, 0);
            this.mapStart = -1;
        }

        for (int i = 0; i < this.fences.length; i++) {
            if (this.fences[i] != 0) {
                this.gpu.deleteFence(this.fences[i]); // GL keeps the buffer's storage until pending draws finish
                this.fences[i] = 0;
            }
        }

        if (this.buffer != 0) {
            this.gpu.deleteBuffer(this.buffer);
            this.buffer = 0;
        }

        if (this.cpuAddress != 0) {
            this.gpu.freeCpu(this.cpuAddress);
            this.cpuAddress = 0;
        }

        this.persistentAddress = 0;
    }

    /** Releases everything; the arena is unusable afterwards. */
    public void close() {
        if (this.disabledReason == null) {
            this.disable("closed");
        }
    }

    // ===================== state for callers, F3 and tests =====================

    /** The GL buffer name to bind for draws (it changes when the arena grows, between frames). */
    public int buffer() {
        return this.buffer;
    }

    public ArenaTier tier() {
        return this.tier;
    }

    public int segments() {
        return this.segments;
    }

    public long segmentSize() {
        return this.segmentSize;
    }

    /** Whether {@link #alloc} can succeed this frame. */
    public boolean usable() {
        return this.inFrame && this.usable && this.disabledReason == null;
    }

    public String disabledReason() {
        return this.disabledReason;
    }

    int currentSegment() {
        return this.segment;
    }

    long fenceOf(int s) {
        return this.fences[s];
    }

    public String describe() {
        if (this.disabledReason != null) {
            return "off (" + this.disabledReason + ")";
        }

        return this.tier.label() + ", " + this.segments + " x " + (this.segmentSize >> 10) + " KiB, used "
                + (this.lastUsed >> 10) + " KiB (peak " + (this.peakUsed >> 10) + "), fence wait "
                + String.format(java.util.Locale.ROOT, "%.2f", this.lastWaitNanos / 1e6) + " ms"
                + (this.overflows > 0 ? ", overflows " + this.overflows + " (grew " + this.grows + "x)" : "")
                + (this.timeouts > 0 ? ", timeouts " + this.timeouts : "");
    }

    long frames() {
        return this.frames;
    }

    long overflows() {
        return this.overflows;
    }

    long timeouts() {
        return this.timeouts;
    }

    long commits() {
        return this.commits;
    }

    long totalWaitNanos() {
        return this.totalWaitNanos;
    }
}
