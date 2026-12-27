package org.taumc.velox.timing;

/**
 * GPU frame and span times from {@code GL_TIMESTAMP} query pairs, kept in a ring of frames so results are read a few
 * frames later and only once the driver says they are available. It never waits on the GPU: when the oldest frame in
 * the ring still has no results, the new frame simply isn't measured (counted in {@link #droppedFrames()}).
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Timestamp deltas measure when the GPU reached two points, so they include any time the GPU sat idle waiting for
 * commands. In a CPU-bound frame the span is therefore closer to the CPU's submission time than to GPU busy time; the
 * bound classifier doesn't rely on it alone. Allocation-free after warm-up; render thread only.</p>
 */
public final class GpuTimeline {
    /** The GL side, swappable for tests. */
    public interface Backend {
        int create();

        void delete(int id);

        void timestamp(int id);

        boolean available(int id);

        long result(int id);
    }

    public interface Listener {
        void onGpuFrame(long nanos);

        void onGpuSpan(int label, long nanos);
    }

    public static final int MAX_SPANS = 32;
    private static final int MAX_QUERIES = 2 + 2 * MAX_SPANS;

    private final Backend backend;
    private final Listener listener;
    private final Slot[] slots;

    private int next;
    private Slot current;
    private int serial;
    private long droppedFrames;
    private long measuredFrames;

    private static final class Slot {
        final int[] ids = new int[MAX_QUERIES];
        int allocated;
        int used;

        final int[] spanLabel = new int[MAX_SPANS];
        final int[] spanBegin = new int[MAX_SPANS];
        final int[] spanEnd = new int[MAX_SPANS];
        int spans;

        int endIndex;
        int serial;
        boolean pending;

        /** Index into {@link #ids} of a query for this frame, or -1 when the frame is out of queries. */
        int take(Backend backend) {
            if (this.used == MAX_QUERIES) {
                return -1;
            }

            if (this.used == this.allocated) {
                this.ids[this.allocated++] = backend.create();
            }

            return this.used++;
        }
    }

    /**
     * @param depth frames kept in flight; the plan's choice is frames-in-flight + 1 (5)
     */
    public GpuTimeline(Backend backend, Listener listener, int depth) {
        this.backend = backend;
        this.listener = listener;
        this.slots = new Slot[Math.max(2, depth)];

        for (int i = 0; i < this.slots.length; i++) {
            this.slots[i] = new Slot();
        }
    }

    public void beginFrame() {
        if (this.current != null) {
            this.endFrame();
        }

        this.harvest();

        Slot slot = this.slots[this.next];

        if (slot.pending) {
            // The GPU is more than `depth` frames behind, or results are slow: skip rather than stall.
            this.droppedFrames++;
            return;
        }

        slot.used = 0;
        slot.spans = 0;
        slot.serial = ++this.serial;

        int start = slot.take(this.backend);
        this.backend.timestamp(slot.ids[start]);
        this.current = slot;
    }

    /** @return a token for {@link #endSpan}, or -1 when this frame isn't measured */
    public int beginSpan(int label) {
        Slot slot = this.current;

        if (slot == null || slot.spans == MAX_SPANS || label < 0) {
            return -1;
        }

        int q = slot.take(this.backend);

        if (q < 0) {
            return -1;
        }

        int span = slot.spans++;
        slot.spanLabel[span] = label;
        slot.spanBegin[span] = q;
        slot.spanEnd[span] = -1;
        this.backend.timestamp(slot.ids[q]);

        return (slot.serial & 0x7FFFFF) << 8 | span;
    }

    public void endSpan(int token) {
        Slot slot = this.current;

        if (token < 0 || slot == null || (token >>> 8) != (slot.serial & 0x7FFFFF)) {
            return;
        }

        int span = token & 0xFF;

        if (span >= slot.spans || slot.spanEnd[span] >= 0) {
            return;
        }

        int q = slot.take(this.backend);

        if (q >= 0) {
            slot.spanEnd[span] = q;
            this.backend.timestamp(slot.ids[q]);
        }
    }

    public void endFrame() {
        Slot slot = this.current;

        if (slot == null) {
            return;
        }

        this.current = null;

        int end = slot.take(this.backend);

        if (end < 0) {
            return;
        }

        this.backend.timestamp(slot.ids[end]);
        slot.endIndex = end;
        slot.pending = true;
        this.next = (this.next + 1) % this.slots.length;
    }

    /** Reads every finished frame, oldest first, stopping at the first one whose results aren't all available yet. */
    public void harvest() {
        for (int i = 0; i < this.slots.length; i++) {
            Slot slot = this.slots[(this.next + i) % this.slots.length];

            if (!slot.pending || slot == this.current) {
                continue;
            }

            if (!this.allAvailable(slot)) {
                break;
            }

            long frameStart = this.backend.result(slot.ids[0]);
            long frameEnd = this.backend.result(slot.ids[slot.endIndex]);
            this.listener.onGpuFrame(frameEnd - frameStart);

            for (int s = 0; s < slot.spans; s++) {
                if (slot.spanEnd[s] >= 0) {
                    long begin = this.backend.result(slot.ids[slot.spanBegin[s]]);
                    long end = this.backend.result(slot.ids[slot.spanEnd[s]]);
                    this.listener.onGpuSpan(slot.spanLabel[s], end - begin);
                }
            }

            slot.pending = false;
            this.measuredFrames++;
        }
    }

    private boolean allAvailable(Slot slot) {
        // The end timestamp is checked first: when it isn't ready, nothing else in the frame needs asking.
        if (!this.backend.available(slot.ids[slot.endIndex])) {
            return false;
        }

        for (int q = 0; q < slot.used; q++) {
            if (q != slot.endIndex && !this.backend.available(slot.ids[q])) {
                return false;
            }
        }

        return true;
    }

    public long droppedFrames() {
        return this.droppedFrames;
    }

    public long measuredFrames() {
        return this.measuredFrames;
    }

    public void delete() {
        for (Slot slot : this.slots) {
            for (int i = 0; i < slot.allocated; i++) {
                this.backend.delete(slot.ids[i]);
            }

            slot.allocated = 0;
            slot.used = 0;
            slot.pending = false;
        }

        this.current = null;
    }
}
