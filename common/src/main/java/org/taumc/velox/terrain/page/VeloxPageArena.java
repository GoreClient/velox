package org.taumc.velox.terrain.page;

import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Velox (a fork of Celeritas), 2026-12-17: terrain geometry in fixed-size pages ({@code -Dvelox.pageArena}).
 *
 * <p>Upstream gives every render region its own vertex buffer, which it reallocates (and copies) whenever the region
 * outgrows it. Here each region's geometry arena is a <em>span</em> inside a shared page buffer instead: the region
 * keeps upstream's per-section allocator inside its span, and the page's {@link SpanAllocator} hands out spans. A
 * region that outgrows its span first tries to grow in place, else moves (one GPU copy) to a span elsewhere. Pages
 * that fall under 40% use are emptied a few regions per frame ({@link #pickPageToEmpty}) and freed.</p>
 *
 * <p>Because segment offsets are absolute within the page, the draw path is unchanged: a region's vertex array binds
 * the page buffer and its base vertices already point into its span. With {@code -Dvelox.pageMultidraw}, each region
 * also holds a {@linkplain RegionSlotSet slot} in its page, so the renderer can draw a whole page at once.</p>
 *
 * <p>Render thread only. Units are the region arenas' element size (bytes per {@code stride}).</p>
 */
public final class VeloxPageArena {
    public static final class Page {
        private final int id;
        private final GlMutableBuffer buffer;
        private final SpanAllocator allocator;
        private final RegionSlotSet slots;
        private final long bytes;
        private final Map<TerrainRenderPass.TessellationKey, GlTessellation> tessellations = new HashMap<>();
        private boolean deleted;

        private Page(int id, GlMutableBuffer buffer, int units, long bytes, int slotCount) {
            this.id = id;
            this.buffer = buffer;
            this.allocator = new SpanAllocator(units);
            this.slots = new RegionSlotSet(slotCount);
            this.bytes = bytes;
        }

        public int id() {
            return this.id;
        }

        public GlMutableBuffer buffer() {
            return this.buffer;
        }

        public long bytes() {
            return this.bytes;
        }

        /** Whether the page's buffer has been deleted (the page was emptied and freed). */
        public boolean isDeleted() {
            return this.deleted;
        }

        /** The page's own vertex arrays, for drawing every region in it at once; owned by the renderer. */
        public @Nullable GlTessellation getTessellation(TerrainRenderPass.TessellationKey key) {
            return this.tessellations.get(key);
        }

        public void putTessellation(CommandList commandList, TerrainRenderPass.TessellationKey key, GlTessellation tessellation) {
            var previous = this.tessellations.put(key, tessellation);

            if (previous != null) {
                previous.delete(commandList);
            }
        }

        public void deleteTessellations(CommandList commandList) {
            for (var t : this.tessellations.values()) {
                t.delete(commandList);
            }

            this.tessellations.clear();
        }
    }

    /** A region arena's span: {@code length} units from {@code offset} in {@code page}, holding region slot {@code slot}. */
    public static final class Span {
        private final Page page;
        private final int offset;
        private int length;
        private final int slot;

        private Span(Page page, int offset, int length, int slot) {
            this.page = page;
            this.offset = offset;
            this.length = length;
            this.slot = slot;
        }

        public Page page() {
            return this.page;
        }

        public int offset() {
            return this.offset;
        }

        public int length() {
            return this.length;
        }

        /** The region's slot in this page, or -1 when slots are not used. */
        public int slot() {
            return this.slot;
        }
    }

    private final int stride;
    private final int pageUnits;
    private final int slotCount;
    private final boolean useSlots;
    private final List<Page> pages = new ArrayList<>();
    private int nextPageId;
    private long moves, movedBytes;

    /**
     * @param stride    bytes per unit (the region arenas' element size)
     * @param pageBytes the size of an ordinary page; a span bigger than that gets a page of its own
     * @param slotBits  bits of region slot each vertex can carry, or 0 when page multidraw is off
     */
    public VeloxPageArena(int stride, long pageBytes, int slotBits) {
        this.stride = stride;
        this.pageUnits = (int) Math.max(1, Math.min(Integer.MAX_VALUE, pageBytes / stride));
        this.useSlots = slotBits > 0;
        this.slotCount = this.useSlots ? 1 << slotBits : 64;
    }

    public int stride() {
        return this.stride;
    }

    public boolean usesSlots() {
        return this.useSlots;
    }

    public int slotCount() {
        return this.useSlots ? this.slotCount : 0;
    }

    public List<Page> pages() {
        return this.pages;
    }

    /**
     * Allocates a span of {@code units}. With slots, the span must be in a page where {@code requiredSlot} is free (or
     * where {@code ownPage}, the page the caller already holds that slot in, is); {@code requiredSlot = -1} takes any
     * free slot. Prefers {@code ownPage}, then the fullest page that fits, then a new page.
     *
     * @param excludePage a page not to use (the one being emptied), or null
     */
    public Span allocate(CommandList commandList, int units, int requiredSlot, @Nullable Page ownPage, @Nullable Page excludePage) {
        if (ownPage != null && ownPage != excludePage) {
            int offset = ownPage.allocator.allocate(units);

            if (offset >= 0) {
                return new Span(ownPage, offset, units, this.useSlots ? requiredSlot : -1);
            }
        }

        Page best = null;
        long bestUsed = -1;

        for (Page page : this.pages) {
            if (page == ownPage || page == excludePage || page.allocator.largestFree() < units) {
                continue;
            }

            if (this.useSlots && !(requiredSlot < 0 ? page.slots.hasFree() : page.slots.isFree(requiredSlot))) {
                continue;
            }

            if (page.allocator.usedUnits() > bestUsed) {
                best = page;
                bestUsed = page.allocator.usedUnits();
            }
        }

        if (best == null) {
            best = this.createPage(commandList, this.newPageUnits(units));
        }

        int offset = best.allocator.allocate(units);

        if (offset < 0) {
            throw new IllegalStateException("page " + best.id + " should have had room for " + units + " units");
        }

        int slot = -1;

        if (this.useSlots) {
            if (requiredSlot < 0) {
                slot = best.slots.acquireAny();
            } else if (best.slots.acquire(requiredSlot)) {
                slot = requiredSlot;
            }

            if (slot < 0) {
                best.allocator.free(offset);
                throw new IllegalStateException("slot " + requiredSlot + " not free in page " + best.id);
            }
        }

        return new Span(best, offset, units, slot);
    }

    /** Grows {@code span} in place to {@code units} if the page has room right after it. */
    public boolean tryGrow(Span span, int units) {
        if (span.page.allocator.tryGrow(span.offset, units)) {
            span.length = units;
            return true;
        }

        return false;
    }

    /**
     * Frees {@code span}. Its slot is released too unless {@code keepSlot} (the region moved within the same page and
     * still holds it through its new span).
     */
    public void free(Span span, boolean keepSlot) {
        span.page.allocator.free(span.offset);

        if (this.useSlots && span.slot >= 0 && !keepSlot) {
            span.page.slots.release(span.slot);
        }
    }

    /** Records a region move, for the debug line. */
    public void countMove(long bytes) {
        this.moves++;
        this.movedBytes += bytes;
    }

    /**
     * {@return the size of a new page that must fit a span of {@code units}} With slots, a page can hold only
     * {@link #slotCount} regions, so it is sized for that many regions of today's average size (at least 2 MiB each)
     * plus half again, up to the configured page size: with COMPACT's 4 slots a 128 MiB page would be mostly empty.
     */
    int newPageUnits(int units) {
        long size = this.pageUnits;

        if (this.useSlots) {
            long spans = 0, spanUnits = 0;

            for (Page page : this.pages) {
                spans += page.allocator.spanCount();
                spanUnits += page.allocator.usedUnits();
            }

            long minRegion = (2L * 1024 * 1024) / this.stride;
            long perRegion = Math.max(minRegion, spans == 0 ? units : spanUnits / spans);
            size = Math.min(size, this.slotCount * perRegion * 3 / 2);
        }

        return (int) Math.min(Integer.MAX_VALUE, Math.max(size, units));
    }

    private Page createPage(CommandList commandList, int units) {
        long bytes = (long) units * this.stride;
        GlMutableBuffer buffer = commandList.createMutableBuffer();
        commandList.allocateStorage(buffer, bytes, GlBufferUsage.STATIC_DRAW);

        Page page = new Page(this.nextPageId++, buffer, units, bytes, this.slotCount);
        this.pages.add(page);
        return page;
    }

    /** {@return the page to empty now, or null} See {@link PageCompactionPlanner#pickPageToEmpty}. */
    public @Nullable Page pickPageToEmpty() {
        int count = this.pages.size();
        long[] used = new long[count];
        long[] capacity = new long[count];

        for (int i = 0; i < count; i++) {
            used[i] = this.pages.get(i).allocator.usedUnits();
            capacity[i] = this.pages.get(i).allocator.capacity();
        }

        int index = PageCompactionPlanner.pickPageToEmpty(used, capacity, count);
        return index < 0 ? null : this.pages.get(index);
    }

    /** Deletes pages that hold no spans, keeping at least one. */
    public void deleteEmptyPages(CommandList commandList) {
        for (int i = this.pages.size() - 1; i >= 0 && this.pages.size() > 1; i--) {
            Page page = this.pages.get(i);

            if (page.allocator.isEmpty()) {
                page.deleteTessellations(commandList);
                commandList.deleteBuffer(page.buffer);
                page.deleted = true;
                this.pages.remove(i);
            }
        }
    }

    public void delete(CommandList commandList) {
        for (Page page : this.pages) {
            page.deleteTessellations(commandList);
            commandList.deleteBuffer(page.buffer);
            page.deleted = true;
        }

        this.pages.clear();
    }

    /** One line for F3. */
    public String debugString() {
        long used = 0, capacity = 0;
        int spans = 0;

        for (Page page : this.pages) {
            used += page.allocator.usedUnits();
            capacity += page.allocator.capacity();
            spans += page.allocator.spanCount();
        }

        return String.format("Velox pages: %d, %d regions, %.0f/%.0f MiB in spans, %d moves (%.0f MiB)",
                this.pages.size(), spans, used * (double) this.stride / 1048576.0,
                capacity * (double) this.stride / 1048576.0, this.moves, this.movedBytes / 1048576.0);
    }
}
