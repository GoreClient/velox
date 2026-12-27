// Modified by Velox (a fork of Celeritas), 2026-12-17: optional paged mode (-Dvelox.pageArena): the arena is a span of a shared page buffer.
// Modified by Velox (a fork of Celeritas), 2026-12-24: base class for arenas without a buffer of their own (-Dgore.vulkan=true).
package org.embeddedt.embeddium.impl.gl.arena;

import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.terrain.page.PageCompactionPlanner;
import org.taumc.velox.terrain.page.VeloxPageArena;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class GlBufferArena {
    static final boolean CHECK_ASSERTIONS = false;

    private static final GlBufferUsage BUFFER_USAGE = GlBufferUsage.STATIC_DRAW;

    private static final int LARGE_ARENA_THRESHOLD_BYTES = 4 * 1024 * 1024;

    private static final int LARGE_GROWTH_FACTOR = 2;

    private final StagingBuffer stagingBuffer;
    private GlMutableBuffer arenaBuffer;

    private GlBufferSegment head;

    private int capacity;
    private int used;

    private final int stride;
    private final int minimumCapacity;

    // Velox: paged mode. Segment offsets are absolute within the page buffer, so base vertices need no adjustment.
    @Nullable
    private final VeloxPageArena pages;
    @Nullable
    private VeloxPageArena.Span span;
    private int pageSlot = -1;
    // Bumped whenever segments move without the buffer object changing (a move within the same page)
    private int layoutGeneration;

    public GlBufferArena(CommandList commands, int stride, int minimumCapacityBytes, StagingBuffer stagingBuffer) {
        if (stride <= 0) {
            throw new IllegalArgumentException("Stride must be positive");
        }

        this.stride = stride;
        this.minimumCapacity = this.elementsFor(minimumCapacityBytes);

        this.capacity = 0;
        this.head = null;

        this.arenaBuffer = commands.createMutableBuffer();
        commands.allocateStorage(this.arenaBuffer, 0L, BUFFER_USAGE);

        this.stagingBuffer = stagingBuffer;
        this.pages = null;
    }

    /** Velox: for {@link VkBufferArena}, which overrides everything that touches the buffer. */
    protected GlBufferArena(int stride) {
        this.stride = stride;
        this.minimumCapacity = 0;
        this.stagingBuffer = null;
        this.pages = null;
    }

    /**
     * Velox: an arena that lives in a span of {@code pages} (see {@link VeloxPageArena}). Starts with a span of the
     * minimum capacity, so it has a buffer and (with page multidraw) a region slot from the start.
     */
    public GlBufferArena(CommandList commands, int stride, int minimumCapacityBytes, StagingBuffer stagingBuffer,
                         VeloxPageArena pages) {
        if (stride <= 0 || stride != pages.stride()) {
            throw new IllegalArgumentException("Stride must be positive and match the page arena's");
        }

        this.stride = stride;
        this.minimumCapacity = Math.max(1, this.elementsFor(minimumCapacityBytes));
        this.stagingBuffer = stagingBuffer;
        this.pages = pages;

        this.span = pages.allocate(commands, this.minimumCapacity, -1, null, null);
        this.pageSlot = this.span.slot();
        this.arenaBuffer = this.span.page().buffer();
        this.capacity = this.minimumCapacity;

        this.head = new GlBufferSegment(this, this.span.offset(), this.capacity);
        this.head.setFree(true);
    }

    /** Velox: whether this arena lives in a page. */
    public boolean isPaged() {
        return this.pages != null;
    }

    /** Velox: the page this arena's span is in, or null when not paged. */
    public @Nullable VeloxPageArena.Page getPage() {
        return this.span == null ? null : this.span.page();
    }

    /** Velox: the region slot this arena holds in its page, or -1. */
    public int getPageSlot() {
        return this.pageSlot;
    }

    /** Velox: the size of the buffer object this arena's segments live in, in bytes. */
    public long getBufferObjectBytes() {
        return this.span != null ? this.span.page().bytes() : this.getDeviceAllocatedMemoryL();
    }

    /**
     * Velox: moves this arena's span out of {@code page} (compacting it, and giving back slack), for emptying that
     * page. {@return the bytes copied, or -1 if the arena isn't in that page}
     */
    public long relocateOutOf(CommandList commandList, VeloxPageArena.Page page) {
        if (this.span == null || this.span.page() != page) {
            return -1;
        }

        int target = PageCompactionPlanner.relocatedLength(this.used, this.capacity, this.minimumCapacity);
        this.resizePaged(commandList, target, page, false);
        this.stagingBuffer.flush(commandList);

        return (long) this.used * this.stride;
    }

    private void resizePaged(CommandList commandList, int newCapacity, @Nullable VeloxPageArena.Page excludePage,
                             boolean allowInPlace) {
        var pages = this.pages;
        var oldSpan = this.span;

        if (newCapacity < this.used) {
            throw new UnsupportedOperationException("New capacity must be larger than used size");
        }

        GlBufferSegment last = this.head;

        while (last != null && last.getNext() != null) {
            last = last.getNext();
        }

        // Grow in place when the page has room right after the span: nothing moves. The new room is at the end, so
        // free space may stay split; upload() falls back to a compacting move if what it needs still doesn't fit.
        if (allowInPlace && excludePage == null && newCapacity > this.capacity && pages.tryGrow(oldSpan, newCapacity)) {
            int extra = newCapacity - this.capacity;

            if (last != null && last.isFree()) {
                last.setLength(last.getLength() + extra);
            } else {
                GlBufferSegment tailSegment = new GlBufferSegment(this, oldSpan.offset() + this.capacity, extra);
                tailSegment.setFree(true);
                tailSegment.setPrev(last);

                if (last != null) {
                    last.setNext(tailSegment);
                } else {
                    this.head = tailSegment;
                }
            }

            this.capacity = newCapacity;
            this.checkAssertions();
            return;
        }

        var next = pages.allocate(commandList, newCapacity, this.pageSlot, oldSpan.page(), excludePage);

        int tail = newCapacity - this.used;
        List<GlBufferSegment> usedSegments = this.getUsedSegments();
        List<PendingBufferCopyCommand> pendingCopies = this.buildTransferList(usedSegments, next.offset() + tail);

        // Old and new spans never overlap (the old one is still allocated), so copies within one page are allowed
        for (PendingBufferCopyCommand cmd : pendingCopies) {
            commandList.copyBufferSubData(oldSpan.page().buffer(), next.page().buffer(),
                    (long) cmd.readOffset * this.stride,
                    (long) cmd.writeOffset * this.stride,
                    (long) cmd.length * this.stride);
        }

        pages.free(oldSpan, next.page() == oldSpan.page());
        pages.countMove((long) this.used * this.stride);

        this.span = next;
        this.pageSlot = next.slot();
        this.arenaBuffer = next.page().buffer();
        this.capacity = newCapacity;
        this.layoutGeneration++;

        if (tail == 0) {
            this.head = usedSegments.isEmpty() ? null : usedSegments.get(0);

            if (this.head != null) {
                this.head.setPrev(null);
            }
        } else {
            this.head = new GlBufferSegment(this, next.offset(), tail);
            this.head.setFree(true);

            if (usedSegments.isEmpty()) {
                this.head.setNext(null);
            } else {
                this.head.setNext(usedSegments.get(0));
                this.head.getNext().setPrev(this.head);
            }
        }

        this.checkAssertions();
    }

    private void resize(CommandList commandList, int newCapacity) {
        if (this.pages != null) {
            this.resizePaged(commandList, newCapacity, null, true);
            return;
        }

        if (this.used > newCapacity) {
            throw new UnsupportedOperationException("New capacity must be larger than used size");
        }

        this.checkAssertions();

        int tail = newCapacity - this.used;

        List<GlBufferSegment> usedSegments = this.getUsedSegments();
        List<PendingBufferCopyCommand> pendingCopies = this.buildTransferList(usedSegments, tail);

        this.transferSegments(commandList, pendingCopies, newCapacity);

        if (tail == 0) {
            this.head = usedSegments.isEmpty() ? null : usedSegments.get(0);

            if (this.head != null) {
                this.head.setPrev(null);
            }
        } else {
            this.head = new GlBufferSegment(this, 0, tail);
            this.head.setFree(true);

            if (usedSegments.isEmpty()) {
                this.head.setNext(null);
            } else {
                this.head.setNext(usedSegments.get(0));
                this.head.getNext()
                        .setPrev(this.head);
            }
        }

        this.checkAssertions();
    }

    private List<PendingBufferCopyCommand> buildTransferList(List<GlBufferSegment> usedSegments, int base) {
        List<PendingBufferCopyCommand> pendingCopies = new ArrayList<>();
        PendingBufferCopyCommand currentCopyCommand = null;

        int writeOffset = base;

        for (int i = 0; i < usedSegments.size(); i++) {
            GlBufferSegment s = usedSegments.get(i);

            if (currentCopyCommand == null || currentCopyCommand.readOffset + currentCopyCommand.length != s.getOffset()) {
                if (currentCopyCommand != null) {
                    pendingCopies.add(currentCopyCommand);
                }

                currentCopyCommand = new PendingBufferCopyCommand(s.getOffset(), writeOffset, s.getLength());
            } else {
                currentCopyCommand.length += s.getLength();
            }

            s.setOffset(writeOffset);

            if (i + 1 < usedSegments.size()) {
                s.setNext(usedSegments.get(i + 1));
            } else {
                s.setNext(null);
            }

            if (i - 1 < 0) {
                s.setPrev(null);
            } else {
                s.setPrev(usedSegments.get(i - 1));
            }

            writeOffset += s.getLength();
        }

        if (currentCopyCommand != null) {
            pendingCopies.add(currentCopyCommand);
        }

        return pendingCopies;
    }

    private void transferSegments(CommandList commandList, Collection<PendingBufferCopyCommand> list, int capacity) {
        GlMutableBuffer srcBufferObj = this.arenaBuffer;
        GlMutableBuffer dstBufferObj = commandList.createMutableBuffer();

        commandList.allocateStorage(dstBufferObj, (long)capacity * this.stride, BUFFER_USAGE);

        for (PendingBufferCopyCommand cmd : list) {
            commandList.copyBufferSubData(srcBufferObj, dstBufferObj,
                    (long)cmd.readOffset * this.stride,
                    (long)cmd.writeOffset * this.stride,
                    (long)cmd.length * this.stride);
        }

        commandList.deleteBuffer(srcBufferObj);

        this.arenaBuffer = dstBufferObj;
        this.capacity = capacity;
    }

    private ArrayList<GlBufferSegment> getUsedSegments() {
        ArrayList<GlBufferSegment> used = new ArrayList<>();
        GlBufferSegment seg = this.head;

        while (seg != null) {
            GlBufferSegment next = seg.getNext();

            if (!seg.isFree()) {
                used.add(seg);
            }

            seg = next;
        }

        return used;
    }

    @Deprecated
    public int getDeviceUsedMemory() {
        return this.used * this.stride;
    }

    @Deprecated
    public int getDeviceAllocatedMemory() {
        return this.capacity * this.stride;
    }

    public long getDeviceUsedMemoryL() {
        return (long)this.used * this.stride;
    }

    public long getDeviceAllocatedMemoryL() {
        return (long)this.capacity * this.stride;
    }

    private GlBufferSegment alloc(int size) {
        GlBufferSegment a = this.findFree(size);

        if (a == null) {
            return null;
        }

        GlBufferSegment result;

        if (a.getLength() == size) {
            a.setFree(false);

            result = a;
        } else {
            GlBufferSegment b = new GlBufferSegment(this, a.getEnd() - size, size);
            b.setNext(a.getNext());
            b.setPrev(a);

            if (b.getNext() != null) {
                b.getNext()
                        .setPrev(b);
            }

            a.setLength(a.getLength() - size);
            a.setNext(b);

            result = b;
        }

        this.used += result.getLength();
        this.checkAssertions();

        return result;
    }

    private GlBufferSegment findFree(int size) {
        GlBufferSegment entry = this.head;
        GlBufferSegment best = null;

        while (entry != null) {
            if (entry.isFree()) {
                if (entry.getLength() == size) {
                    return entry;
                } else if (entry.getLength() >= size) {
                    if (best == null || best.getLength() > entry.getLength()) {
                        best = entry;
                    }
                }
            }

            entry = entry.getNext();
        }

        return best;
    }

    public void free(GlBufferSegment entry) {
        if (entry.isFree()) {
            throw new IllegalStateException("Already freed");
        }

        entry.setFree(true);

        this.used -= entry.getLength();

        GlBufferSegment next = entry.getNext();

        if (next != null && next.isFree()) {
            entry.mergeInto(next);
        }

        GlBufferSegment prev = entry.getPrev();

        if (prev != null && prev.isFree()) {
            prev.mergeInto(entry);
        }

        this.checkAssertions();
    }

    public void delete(CommandList commands) {
        if (this.pages != null) {
            // Velox: the buffer is the page's; give the span (and slot) back
            if (this.span != null) {
                this.pages.free(this.span, false);
                this.span = null;
            }

            this.capacity = -1;
            return;
        }

        commands.deleteBuffer(this.arenaBuffer);
        this.capacity = -1;
    }

    public boolean isDeleted() {
        return this.capacity < 0;
    }

    public boolean isEmpty() {
        return this.used <= 0;
    }

    public GlBuffer getBufferObject() {
        return this.arenaBuffer;
    }

    public boolean upload(CommandList commandList, Stream<PendingUpload> stream) {
        // Record the buffer object before we start any work
        // If the arena needs to re-allocate a buffer, this will allow us to check and return an appropriate flag
        GlBuffer buffer = this.arenaBuffer;
        int generation = this.layoutGeneration;

        // A linked list is used as we'll be randomly removing elements and want O(1) performance
        List<PendingUpload> queue = stream.collect(Collectors.toCollection(LinkedList::new));

        // Try to upload all of the data into free segments first
        this.tryUploads(commandList, queue);

        // If we weren't able to upload some buffers, they will have been left behind in the queue
        if (!queue.isEmpty()) {
            // Calculate the amount of memory needed for the remaining uploads
            int remainingElements = (int)queue.stream()
                    .mapToLong(upload -> this.elementsFor(upload.getDataBuffer().getLength()))
                    .sum();

            // Ask the arena to grow to accommodate the remaining uploads
            // This will force a re-allocation and compaction, which will leave us a continuous free segment
            // for the remaining uploads
            this.ensureCapacity(commandList, remainingElements);

            // Try again to upload any buffers that failed last time
            this.tryUploads(commandList, queue);

            // Velox: a paged arena may have grown in place, leaving its free space in two blocks; compact by moving
            if (!queue.isEmpty() && this.pages != null) {
                int stillNeeded = (int)queue.stream()
                        .mapToLong(upload -> this.elementsFor(upload.getDataBuffer().getLength()))
                        .sum();

                this.resizePaged(commandList, this.growthTargetFor((long)this.used + stillNeeded), null, false);
                this.tryUploads(commandList, queue);
            }

            // If we still had failures, something has gone wrong
            if (!queue.isEmpty()) {
                throw new RuntimeException("Failed to upload all buffers");
            }
        }

        // Velox: in paged mode segments can also move within the same buffer object
        return this.arenaBuffer != buffer || this.layoutGeneration != generation;
    }

    private void tryUploads(CommandList commandList, List<PendingUpload> queue) {
        queue.removeIf(upload -> this.tryUpload(commandList, upload));
        this.stagingBuffer.flush(commandList);
    }

    private boolean tryUpload(CommandList commandList, PendingUpload upload) {
        ByteBuffer data = upload.getDataBuffer()
                .getDirectBuffer();

        int elementCount = this.elementsFor(data.remaining());

        GlBufferSegment dst = this.alloc(elementCount);

        if (dst == null) {
            return false;
        }

        // Copy the data into our staging buffer, then copy it into the arena's buffer
        this.stagingBuffer.enqueueCopy(commandList, data, this.arenaBuffer, (long)dst.getOffset() * this.stride);

        upload.setResult(dst);

        return true;
    }

    private int elementsFor(int byteLength) {
        return (int)(((long)byteLength + this.stride - 1) / this.stride);
    }

    public void ensureCapacity(CommandList commandList, int elementCount) {
        long required = (long)this.used + elementCount;

        if (required * 2 <= this.capacity) {
            this.resize(commandList, this.capacity);
            return;
        }

        this.resize(commandList, this.growthTargetFor(required));
    }

    private int growthTargetFor(long required) {
        long base = Math.max(required, this.capacity);
        long baseBytes = base * this.stride;

        long increment = baseBytes < LARGE_ARENA_THRESHOLD_BYTES ? base : base / LARGE_GROWTH_FACTOR;

        long target = Math.max(base + increment, this.minimumCapacity);

        if (required > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Arena cannot grow beyond " + Integer.MAX_VALUE + " elements");
        }

        return (int)Math.min(target, Integer.MAX_VALUE);
    }

    private void checkAssertions() {
        if (CHECK_ASSERTIONS) {
            this.checkAssertions0();
        }
    }

    private void checkAssertions0() {
        GlBufferSegment seg = this.head;
        int used = 0;
        int base = this.span != null ? this.span.offset() : 0;

        while (seg != null) {
            if (seg.getOffset() < base) {
                throw new IllegalStateException("segment.start < 0: out of bounds");
            } else if (seg.getEnd() > base + this.capacity) {
                throw new IllegalStateException("segment.end > arena.capacity: out of bounds");
            }

            if (!seg.isFree()) {
                used += seg.getLength();
            }

            GlBufferSegment next = seg.getNext();

            if (next != null) {
                if (next.getOffset() < seg.getEnd()) {
                    throw new IllegalStateException("segment.next.start < segment.end: overlapping segments (corrupted)");
                } else if (next.getOffset() > seg.getEnd()) {
                    throw new IllegalStateException("segment.next.start > segment.end: not truly connected (sparsity error)");
                }

                if (next.isFree() && next.getNext() != null) {
                    if (next.getNext().isFree()) {
                        throw new IllegalStateException("segment.free && segment.next.free: not merged consecutive segments");
                    }
                }
            }

            GlBufferSegment prev = seg.getPrev();

            if (prev != null) {
                if (prev.getEnd() > seg.getOffset()) {
                    throw new IllegalStateException("segment.prev.end > segment.start: overlapping segments (corrupted)");
                } else if (prev.getEnd() < seg.getOffset()) {
                    throw new IllegalStateException("segment.prev.end < segment.start: not truly connected (sparsity error)");
                }

                if (prev.isFree() && prev.getPrev() != null) {
                    if (prev.getPrev().isFree()) {
                        throw new IllegalStateException("segment.free && segment.prev.free: not merged consecutive segments");
                    }
                }
            }

            seg = next;
        }

        if (this.used < 0) {
            throw new IllegalStateException("arena.used < 0: failure to track");
        } else if (this.used > this.capacity) {
            throw new IllegalStateException("arena.used > arena.capacity: failure to track");
        }

        if (this.used != used) {
            throw new IllegalStateException("arena.used is invalid");
        }
    }

}
