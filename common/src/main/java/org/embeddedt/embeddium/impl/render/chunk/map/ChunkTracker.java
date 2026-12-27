// Modified by Velox (a fork of Celeritas), 2026-12-26: a loaded chunk is drawn even if its neighbours never come.
package org.embeddedt.embeddium.impl.render.chunk.map;

import it.unimi.dsi.fastutil.longs.*;
import org.embeddedt.embeddium.impl.util.PositionUtil;

public class ChunkTracker implements ClientChunkEventListener {
    private final Long2IntOpenHashMap chunkStatus = new Long2IntOpenHashMap();
    private final LongOpenHashSet chunkReady = new LongOpenHashSet();

    private final LongSet unloadQueue = new LongOpenHashSet();
    private final LongSet loadQueue = new LongOpenHashSet();

    /**
     * Velox: loaded chunks that are drawn although a chunk next to them is missing. Vanilla draws every chunk at once.
     * Here one waits for its neighbours, and on a small map with nothing around it they never come: its border, or
     * all of it, stayed invisible. So the wait ends, see {@link #stopWaiting}.
     */
    private final LongOpenHashSet waived = new LongOpenHashSet();
    /** Loaded chunks that still wait, with the time they started. */
    private final Long2LongOpenHashMap waiting = new Long2LongOpenHashMap();
    private long now, lastChange, lastLook;
    private int cameraX, cameraZ;

    /** Velox: how long a chunk close to the player waits, and how long everything else does once all is quiet. */
    static final long NEAR_NANOS = 500_000_000L, QUIET_NANOS = 2_000_000_000L, LOOK_NANOS = 100_000_000L;
    static final int NEAR_CHUNKS = 2;
    private static final boolean WAIVE = !"false".equalsIgnoreCase(System.getProperty("velox.drawLoneChunks"));

    private int requiredNeighborRadius;

    public ChunkTracker() {
        this(1);
    }

    /**
     * Constructs a new chunk tracker.
     * @param requiredNeighborRadius the radius of chunks around a given chunk that must be available before the chunk
     *                               itself is considered loaded (0 requires no chunks to be loaded, 1 requires
     *                               all adjacent chunks). Note that a radius of 0 is guaranteed to produce incorrect
     *                               rendering of the edge chunks for blocks that rely on data from the adjacent chunk
     *                               (e.g. fences, fluids). Vanilla handles this by updating the chunks again as
     *                               neighbors load, but this wastes CPU time and looks bad
     */
    public ChunkTracker(int requiredNeighborRadius) {
        if (requiredNeighborRadius < 0) {
            throw new IllegalArgumentException("requiredNeighborRadius must be nonnegative");
        }
        this.requiredNeighborRadius = requiredNeighborRadius;
    }

    public void setRequiredNeighborRadius(int radius) {
        if (radius < 0) {
            throw new IllegalArgumentException("radius must be nonnegative");
        }
        if (this.requiredNeighborRadius == radius) {
            return;
        }
        boolean fullUpdate = radius > this.requiredNeighborRadius;
        if (fullUpdate) {
            // The requirement is now stricter; so we must clear chunkReady
            var readyIterator = this.chunkReady.iterator();
            while (readyIterator.hasNext()) {
                long key = readyIterator.nextLong();
                if (!this.loadQueue.remove(key)) {
                    this.unloadQueue.add(key);
                }
            }
            this.chunkReady.clear();
        }
        this.requiredNeighborRadius = radius;
        this.waived.clear();
        this.waiting.clear();
        // Recompute status of each chunk; this will repopulate chunkReady
        var trackedChunksIterator = this.chunkStatus.keySet().iterator();
        while (trackedChunksIterator.hasNext()) {
            long pos = trackedChunksIterator.nextLong();
            if (!fullUpdate && this.chunkReady.contains(pos)) {
                continue;
            }
            var x = PositionUtil.unpackChunkX(pos);
            var z = PositionUtil.unpackChunkZ(pos);
            this.updateMerged(x, z);
        }
    }

    @Override
    public void updateMapCenter(int chunkX, int chunkZ) {

    }

    @Override
    public void updateLoadDistance(int loadDistance) {

    }

    @Override
    public void onChunkStatusAdded(int x, int z, int flags) {
        var key = PositionUtil.packChunk(x, z);

        var prev = this.chunkStatus.get(key);
        var cur = prev | flags;

        if (prev == cur) {
            return;
        }

        this.chunkStatus.put(key, cur);
        this.lastChange = this.now;

        if (WAIVE && this.unloadQueue.contains(key)) {
            // Sent again within one frame: it is on the screen, and stays there.
            this.waived.add(key);
        }

        this.updateNeighbors(x, z);
    }

    @Override
    public void onChunkStatusRemoved(int x, int z, int flags) {
        var key = PositionUtil.packChunk(x, z);

        var prev = this.chunkStatus.get(key);
        int cur = prev & ~flags;

        if (prev == cur) {
            return;
        }

        this.lastChange = this.now;

        if (cur == this.chunkStatus.defaultReturnValue()) {
            this.chunkStatus.remove(key);
        } else {
            this.chunkStatus.put(key, cur);
        }

        this.updateNeighbors(x, z);
    }

    private void updateNeighbors(int x, int z) {
        int r = this.requiredNeighborRadius;
        for (int ox = -r; ox <= r; ox++) {
            for (int oz = -r; oz <= r; oz++) {
                this.updateMerged(ox + x, oz + z);
            }
        }
    }

    private void updateMerged(int x, int z) {
        long key = PositionUtil.packChunk(x, z);

        int r = this.requiredNeighborRadius;
        int flags = this.chunkStatus.get(key);
        boolean loaded = flags == ChunkStatus.FLAG_ALL;

        for (int ox = -r; ox <= r; ox++) {
            for (int oz = -r; oz <= r; oz++) {
                flags &= this.chunkStatus.get(PositionUtil.packChunk(ox + x, oz + z));
            }
        }

        boolean complete = flags == ChunkStatus.FLAG_ALL;

        if (complete || !loaded) {
            this.waiting.remove(key);
            this.waived.remove(key);
        } else if (!this.waived.contains(key)) {
            if (WAIVE && this.chunkReady.contains(key) && this.isNear(x, z)) {
                // A neighbour left. What the player stands on does not disappear for that.
                this.waived.add(key);
            } else {
                this.waiting.putIfAbsent(key, this.now);
            }
        }

        if (complete || this.waived.contains(key)) {
            if (this.chunkReady.add(key) && !this.unloadQueue.remove(key)) {
                this.loadQueue.add(key);
            }
        } else {
            if (this.chunkReady.remove(key) && !this.loadQueue.remove(key)) {
                this.unloadQueue.add(key);
            }
        }
    }

    private boolean isNear(int x, int z) {
        return Math.abs(x - this.cameraX) <= NEAR_CHUNKS && Math.abs(z - this.cameraZ) <= NEAR_CHUNKS;
    }

    /**
     * Velox: ends the wait for neighbours that do not come. Call once a frame, before {@link #forEachEvent}.
     *
     * <p>Chunks around the player are drawn after half a second. The rest is the rim of the loaded land, and mostly the
     * edge of the view: there the neighbours come as soon as the player walks on, and an early build would be thrown
     * away. It is drawn when no chunk came or went, and the player stayed in the same chunk, for two seconds.</p>
     *
     * <p>When a neighbour does come later, the game marks the blocks on both sides of the border as changed, as it
     * always does for a new chunk, which builds this chunk's border again.</p>
     */
    public void stopWaiting(int cameraX, int cameraZ, long now) {
        if (cameraX != this.cameraX || cameraZ != this.cameraZ) {
            this.cameraX = cameraX;
            this.cameraZ = cameraZ;
            this.lastChange = now;
        }

        if (this.now == 0) {
            // Chunks may have come before the first frame.
            this.lastChange = now;
            this.waiting.replaceAll((key, since) -> now);
        }

        this.now = now;

        if (!WAIVE || this.waiting.isEmpty() || now - this.lastLook < LOOK_NANOS) {
            return;
        }

        this.lastLook = now;
        boolean quiet = now - this.lastChange >= QUIET_NANOS;
        var iterator = this.waiting.long2LongEntrySet().fastIterator();

        while (iterator.hasNext()) {
            var entry = iterator.next();
            long key = entry.getLongKey();

            if (quiet || now - entry.getLongValue() >= NEAR_NANOS && this.isNear(PositionUtil.unpackChunkX(key), PositionUtil.unpackChunkZ(key))) {
                iterator.remove();
                this.waived.add(key);

                if (this.chunkReady.add(key) && !this.unloadQueue.remove(key)) {
                    this.loadQueue.add(key);
                }
            }
        }
    }

    public LongCollection getReadyChunks() {
        return LongSets.unmodifiable(this.chunkReady);
    }

    public void forEachEvent(ChunkEventHandler loadEventHandler, ChunkEventHandler unloadEventHandler) {
        forEachChunk(this.unloadQueue, unloadEventHandler);
        this.unloadQueue.clear();

        forEachChunk(this.loadQueue, loadEventHandler);
        this.loadQueue.clear();
    }

    public static void forEachChunk(LongCollection queue, ChunkEventHandler handler) {
        var iterator = queue.iterator();

        while (iterator.hasNext()) {
            var pos = iterator.nextLong();

            var x = PositionUtil.unpackChunkX(pos);
            var z = PositionUtil.unpackChunkZ(pos);

            handler.apply(x, z);
        }
    }

    public interface ChunkEventHandler {
        void apply(int x, int z);
    }
}