// Modified by Velox (a fork of Celeritas), 2026-12-17: optional two-rate visibility for the terrain pass (velox.twoRateVisibility).
package org.embeddedt.embeddium.impl.render.chunk.lists;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import lombok.Getter;
import lombok.Setter;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionLattice;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.sorting.SortState;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;
import org.taumc.velox.terrain.TwoRateVisibleSet;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Owns the render lists of one pass (terrain, or the shadow pass) and the search that produces them. The lattice
 * and search thread are shared between passes through {@link SectionGraph}.
 */
public class RenderListManager {
    @Getter
    @NotNull
    private SortedRenderLists renderLists;
    @Getter
    @NotNull
    private ChunkRebuildLists rebuildLists;

    private final SectionGraph graph;
    private final SectionLattice lattice;
    // Whether this manager produces the shadow pass's lists. The shadow search is orthographic and receiver-driven;
    // the terrain search is the camera-rooted one with the angular frustum clamp.
    private final boolean shadow;
    // Whether this pass's searches run on the shared search thread rather than inline.
    private final boolean async;

    // Non-null for the duration of an in-progress graph search (already completed when the search ran inline).
    private CompletableFuture<?> currentOcclusionFuture;

    @Getter
    @Setter
    private boolean needsUpdate = true;

    private int lastUpdatedFrame;

    private int pendingLastUpdatedFrame;

    @NotNull
    private SectionLattice.VisibilitySnapshot visibilitySnapshot = SectionLattice.VisibilitySnapshot.EMPTY;

    // Snapshot produced by the in-progress search. Written on the async thread; read on the render thread
    // in finishPreviousGraphUpdate() after join() establishes happens-before, then published to visibilitySnapshot.
    @Nullable
    private SectionLattice.VisibilitySnapshot pendingVisibilitySnapshot;

    @Nullable
    private final SectionTicker sectionTicker;

    public record RenderListDebugStatistics(Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts, int[] sortingSectionCounts) {
        public String getSortingString() {
            StringBuilder sb = new StringBuilder();

            sb.append("Sorting: ");
            String[] names = SortState.DEBUG_NAMES;
            for (int i = 0; i < names.length; i++) {
                sb.append(names[i]);
                sb.append('=');
                sb.append(sortingSectionCounts[i]);
                if((i + 1) < names.length) {
                    sb.append(", ");
                }
            }

            return sb.toString();
        }
    }

    private RenderListDebugStatistics debugStatistics;

    // Velox two-rate visibility (terrain pass only, off by default): the cached frustum-free set, the version of the
    // graph inputs it was built against, and whether the in-flight search is a refresh of that set.
    private boolean twoRate;
    private long twoRateGraphVersion;
    @Nullable
    private TwoRateVisibleSet twoRateSet;
    @Nullable
    private TwoRateVisibleSet pendingTwoRateSet;
    private boolean twoRateSearchInFlight;
    private int twoRateLastFiltered;

    /**
     * @param graph  the lattice and search thread shared with the other pass's manager
     * @param shadow whether this manager serves the shadow pass
     * @param mode   which passes search asynchronously: {@code EVERYTHING} for both, {@code ONLY_SHADOW} for the
     *               shadow pass alone, {@code NONE} for neither
     */
    public RenderListManager(SectionGraph graph, boolean shadow, AsyncOcclusionMode mode, @Nullable SectionTicker sectionTicker) {
        this.graph = graph;
        this.lattice = graph.getLattice();
        this.shadow = shadow;
        this.async = mode == AsyncOcclusionMode.EVERYTHING || (shadow && mode == AsyncOcclusionMode.ONLY_SHADOW);
        this.sectionTicker = sectionTicker;
        this.renderLists = SortedRenderLists.empty();
        this.rebuildLists = ChunkRebuildLists.empty();
    }

    /**
     * Start the terrain search from the camera section. Only valid on the terrain manager.
     */
    public void startGraphUpdate(Viewport viewport, int frame, int regionIdsLength, float searchDistance, boolean useOcclusionCulling, int targetQueueSize) {
        if (this.shadow) {
            throw new IllegalStateException("startGraphUpdate is for the terrain pass; use startShadowGraphUpdate");
        }

        this.lattice.ensureWindowCovers(viewport.getChunkCoord(), searchDistance);

        if (this.twoRate) {
            this.updateTwoRate(viewport, frame, regionIdsLength, searchDistance, useOcclusionCulling, targetQueueSize);
            return;
        }

        this.submitSearch(frame, regionIdsLength, targetQueueSize, viewport, visitor ->
                this.lattice.findVisible(visitor, viewport, searchDistance, regionIdsLength, useOcclusionCulling, true, frame));
    }

    /**
     * Velox: turn on two-rate visibility for this (terrain) manager. The graph search then runs without the frustum,
     * only when the camera changes section or the graph changes, and every frame the cached set is filtered against
     * that frame's frustum on the render thread. Not for the shadow pass, whose search consumes the terrain search's
     * root set.
     */
    public void enableTwoRateVisibility() {
        if (this.shadow) {
            throw new IllegalStateException("Two-rate visibility is for the terrain pass only");
        }
        this.twoRate = true;
    }

    public boolean isTwoRateVisibility() {
        return this.twoRate;
    }

    /**
     * Velox: something the graph search reads changed (a section loaded, unloaded or rebuilt), as opposed to only the
     * camera moving. Two-rate visibility rebuilds its cached set when this advances.
     */
    public void onGraphInputChanged() {
        this.twoRateGraphVersion++;
    }

    private void updateTwoRate(Viewport viewport, int frame, int regionIdsLength, float searchDistance,
                               boolean useOcclusionCulling, int targetQueueSize) {
        if (this.currentOcclusionFuture != null) {
            throw new IllegalStateException("Occlusion work in progress while trying to submit next task");
        }

        var chunk = viewport.getChunkCoord();
        var key = new TwoRateVisibleSet.Key(chunk.x(), chunk.y(), chunk.z(), this.twoRateGraphVersion, searchDistance,
                useOcclusionCulling);
        var cached = this.twoRateSet;

        if (cached == null || cached.key().sectionDistance(key) > 1
                || cached.key().searchDistance() != searchDistance
                || cached.key().useOcclusionCulling() != useOcclusionCulling) {
            // No usable set (first frame, teleport, render or fog distance change, spectator entering a block):
            // search now, on this thread, so this frame is complete.
            var snapshot = new SectionLattice.VisibilitySnapshot[1];
            var future = this.graph.submit(() -> TwoRateVisibleSet.search(this.lattice, key, viewport,
                    regionIdsLength, frame, snapshot), false);
            cached = this.twoRateSet = future.join();
            this.graph.onSearchJoined();
            this.visibilitySnapshot = snapshot[0];
            this.lastUpdatedFrame = frame;
        } else if (!cached.key().equals(key)) {
            // The camera moved to a neighbouring section, or the graph changed: refresh the set in the background
            // and keep filtering the current one meanwhile (at most one frame behind, as upstream's lists are).
            var snapshot = new SectionLattice.VisibilitySnapshot[1];
            this.twoRateSearchInFlight = true;
            this.pendingLastUpdatedFrame = frame;
            this.currentOcclusionFuture = this.graph.submit(() -> {
                this.pendingTwoRateSet = TwoRateVisibleSet.search(this.lattice, key, viewport, regionIdsLength, frame,
                        snapshot);
                this.pendingVisibilitySnapshot = snapshot[0];
                return null;
            }, this.async);

            if (!this.async) {
                this.finishPreviousGraphUpdate();
                cached = this.twoRateSet;
            }
        }

        // This frame's lists: the cached set through this frame's frustum, on the render thread. The collector reads
        // only lattice arrays that a running search doesn't write (sections, regions, metadata).
        var collector = new VisibleChunkCollector(this.lattice, frame, regionIdsLength, targetQueueSize,
                viewport.getBlockCoord());
        this.twoRateLastFiltered = cached.filter(this.lattice, viewport, regionIdsLength, collector);
        collector.finishRebuildLists();

        if (this.sectionTicker != null) {
            this.sectionTicker.onRenderListUpdated(collector.getSortedRenderLists());
        }

        this.renderLists = collector.createRenderLists();
        this.rebuildLists = collector.getRebuildLists();
        this.debugStatistics = null;
        this.needsUpdate = false;
    }

    /**
     * Velox: a debug line for two-rate visibility, or {@code null} when it is off.
     */
    public @Nullable String getTwoRateDebugString() {
        if (!this.twoRate) {
            return null;
        }

        var set = this.twoRateSet;
        return String.format("Velox two-rate: cached %d, drawn %d%s", set == null ? 0 : set.size(),
                this.twoRateLastFiltered, this.twoRateSearchInFlight ? ", refreshing" : "");
    }

    /**
     * Start the shadow search. Only valid on the shadow manager, and only after the terrain manager has submitted
     * its search for this frame.
     *
     * @param lightVector unit vector toward the shadow light, or {@code null} to run the frustum-only scan instead
     */
    public void startShadowGraphUpdate(Viewport shadowViewport, int frame, int regionIdsLength, float searchDistance, @Nullable Vector3fc lightVector, int targetQueueSize) {
        if (!this.shadow) {
            throw new IllegalStateException("startShadowGraphUpdate is for the shadow pass; use startGraphUpdate");
        }

        this.submitSearch(frame, regionIdsLength, targetQueueSize, shadowViewport, visitor -> {
            this.lattice.ensureWindowCovers(shadowViewport.getChunkCoord(), searchDistance);
            return this.lattice.findShadowVisible(visitor, shadowViewport, searchDistance, regionIdsLength, lightVector, frame);
        });
    }

    private void submitSearch(int frame, int regionIdsLength, int targetQueueSize, Viewport viewport,
                              Function<VisibleChunkCollector, SectionLattice.VisibilitySnapshot> search) {
        if (this.currentOcclusionFuture != null) {
            throw new IllegalStateException("Occlusion work in progress while trying to submit next task");
        }

        var visitor = new VisibleChunkCollector(this.lattice, frame, regionIdsLength, targetQueueSize, viewport.getBlockCoord());

        Supplier<VisibleChunkCollector> occlusionTask = () -> {
            this.pendingVisibilitySnapshot = search.apply(visitor);

            // Sort the rebuild lists here rather than on the render thread when the result is joined
            visitor.finishRebuildLists();

            // WARNING: when async, this runs on the search thread.
            // SectionTicker.onRenderListUpdated() must be safe to call off the render thread.
            if (this.sectionTicker != null) {
                this.sectionTicker.onRenderListUpdated(visitor.getSortedRenderLists());
            }

            return visitor;
        };

        this.pendingLastUpdatedFrame = frame;
        this.currentOcclusionFuture = this.graph.submit(occlusionTask, this.async);

        if (!this.async) {
            this.finishPreviousGraphUpdate();
        }

        this.needsUpdate = false;
    }

    public void finishPreviousGraphUpdate() {
        if (currentOcclusionFuture != null && this.twoRateSearchInFlight) {
            // Velox two-rate visibility: a refreshed frustum-free set, not render lists. The lists are made from it
            // by the next filter, so ask for one even if nothing else changes.
            currentOcclusionFuture.join();
            this.twoRateSearchInFlight = false;
            this.twoRateSet = this.pendingTwoRateSet;
            this.pendingTwoRateSet = null;
            this.visibilitySnapshot = this.pendingVisibilitySnapshot;
            this.pendingVisibilitySnapshot = null;
            this.currentOcclusionFuture = null;
            this.lastUpdatedFrame = this.pendingLastUpdatedFrame;
            this.needsUpdate = true;
            this.graph.onSearchJoined();
        } else if (currentOcclusionFuture != null) {
            VisibleChunkCollector visitor = (VisibleChunkCollector) currentOcclusionFuture.join();

            this.renderLists = visitor.createRenderLists();
            this.rebuildLists = visitor.getRebuildLists();

            // Publish the finished search's snapshot before advancing lastUpdatedFrame, so any concurrent
            // reader that observes the new frame also observes the snapshot produced for it.
            this.visibilitySnapshot = this.pendingVisibilitySnapshot;
            this.pendingVisibilitySnapshot = null;

            this.currentOcclusionFuture = null;
            this.lastUpdatedFrame = this.pendingLastUpdatedFrame;

            this.debugStatistics = null;

            this.graph.onSearchJoined();
        }

        // Run tasks deferred while searches were in flight. The join() above establishes happens-before,
        // so the search thread's writes to the lattice arrays are visible here. A no-op while the other
        // pass's search is still running.
        this.graph.runDeferredTasks();
    }

    public void destroy() {
        if (currentOcclusionFuture != null) {
            currentOcclusionFuture.join();
            currentOcclusionFuture = null;
            this.twoRateSearchInFlight = false;
            this.graph.onSearchJoined();
        }
        this.twoRateSet = null;
        this.pendingTwoRateSet = null;
    }

    public boolean velox$searched() {
        return this.visibilitySnapshot != SectionLattice.VisibilitySnapshot.EMPTY;
    }

    public boolean isSectionVisible(int x, int y, int z) {
        return this.visibilitySnapshot.isSectionVisible(x, y, z, this.lastUpdatedFrame);
    }

    public void tickVisibleRenders() {
        if (this.sectionTicker != null) {
            this.sectionTicker.tickVisibleRenders();
        }
    }


    public RenderListDebugStatistics getDebugStatistics() {
        if (this.debugStatistics == null) {
            this.debugStatistics = computeDebugStatistics();
        }
        return this.debugStatistics;
    }

    public String getTickerDebugString() {
        if (this.sectionTicker == null) {
            return "";
        }
        return this.sectionTicker.getDebugString();
    }

    private RenderListDebugStatistics computeDebugStatistics() {
        Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts = new Object2IntOpenHashMap<>();

        var iterator = renderLists.iterator();

        int[] sectionCounts = new int[SortState.DEBUG_NAMES.length];

        boolean isSorting = renderLists.getPasses().stream().anyMatch(TerrainRenderPass::isSorted);

        while (iterator.hasNext()) {
            var renderList = iterator.next();

            if (renderList.getSectionsWithGeometryCount() == 0) {
                continue;
            }

            var region = renderList.getRegion();

            for (TerrainRenderPass pass : region.getPasses()) {
                int numToAdd = 0;
                var storage = region.getStorage(pass);
                var iter = Objects.requireNonNull(renderList.sectionsWithGeometryIterator());

                while (iter.hasNext()) {
                    int sectionIndex = iter.nextByteAsInt();

                    if (storage.getSliceMask(sectionIndex) != 0) {
                        numToAdd++;
                    }
                }

                if (numToAdd > 0) {
                    renderPassCounts.addTo(pass, numToAdd);
                }
            }

            if (isSorting) {
                var iter = Objects.requireNonNull(renderList.sectionsWithGeometryIterator());

                while (iter.hasNext()) {
                    int sectionIndex = iter.nextByteAsInt();
                    var section = region.getSection(sectionIndex);

                    // Do not count sections without translucent data
                    if(section == null || section.getHighestSortingIndex() == RenderSection.NO_TRANSLUCENT_GEOMETRY) {
                        continue;
                    }

                    sectionCounts[section.getHighestSortingIndex()]++;
                }
            }
        }

        return new RenderListDebugStatistics(renderPassCounts, sectionCounts);
    }
}
