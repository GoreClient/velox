package org.embeddedt.embeddium.impl.render.chunk.lists;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.util.iterator.ReversibleObjectArrayIterator;

import java.util.Set;

public class SortedRenderLists implements ChunkRenderListIterable {
    private static final SortedRenderLists EMPTY = new SortedRenderLists(new ObjectArrayList<>());

    private final ObjectArrayList<ChunkRenderList> lists;
    private final ReferenceOpenHashSet<TerrainRenderPass> passes;
    private final boolean sorted;

    SortedRenderLists(ObjectArrayList<ChunkRenderList> lists) {
        this.lists = lists;
        this.passes = getAllPassesInLists(lists);
        boolean sorted = false;

        for (var pass : this.passes) {
            sorted |= pass.isSorted();
        }

        this.sorted = sorted;
    }

    /** Velox: whether any region holds a pass that is drawn back to front. */
    public boolean hasSortedPass() {
        return this.sorted;
    }

    private static ReferenceOpenHashSet<TerrainRenderPass> getAllPassesInLists(ObjectArrayList<ChunkRenderList> lists) {
        ReferenceOpenHashSet<TerrainRenderPass> usedPasses = new ReferenceOpenHashSet<>();
        Object last = null;

        // Velox: neighbouring regions nearly always hold the same passes, and share one array when they do
        for (int i = 0, n = lists.size(); i < n; i++) {
            TerrainRenderPass[] passes = lists.get(i).getRegion().veloxPasses();

            if (passes != last) {
                last = passes;

                for (TerrainRenderPass pass : passes) {
                    usedPasses.add(pass);
                }
            }
        }

        return usedPasses;
    }

    @Override
    public int getNumRegions() {
        return this.lists.size();
    }

    @Override
    public ReversibleObjectArrayIterator<ChunkRenderList> iterator(boolean reverse) {
        return new ReversibleObjectArrayIterator<>(this.lists, reverse);
    }

    @Override
    public boolean hasPass(TerrainRenderPass pass) {
        return this.passes.contains(pass);
    }

    public Set<TerrainRenderPass> getPasses() {
        return this.passes;
    }

    public static SortedRenderLists empty() {
        return EMPTY;
    }
}
