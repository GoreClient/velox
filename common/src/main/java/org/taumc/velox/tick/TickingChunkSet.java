package org.taumc.velox.tick;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.Arrays;
import java.util.Set;

/**
 * Keeps a world's set of ticking chunks ({@code World.tickingChunks}, MCP {@code activeChunkSet}) up to date with the
 * same contents and the same internal order as vanilla's per-tick rebuild, but without rebuilding it when nothing
 * changed. Vanilla (1.8.9, MCP {@code setActivePlayerChunksAndCheckLight}) clears the set every tick and, for each player
 * in list order, adds a new pair for every chunk in the square of radius {@code distance} around the player's chunk:
 * {@code (2r+1)^2} allocations and hash inserts per player per tick (62,500 for 100 players at r = 12).
 *
 * <p>Exactness: when the ordered list of player chunk centres, the distance and the set's size are the same as after
 * the last rebuild, the set is left as it is (vanilla would clear it and insert the same pairs in the same order,
 * producing the same table). Otherwise it is cleared and refilled in vanilla's order, skipping the squares of players
 * whose centre equals an earlier player's: every insert of such a square is a no-op in vanilla, so the resulting table,
 * including its bucket order, is the same.</p>
 *
 * <p>One instance per world; not thread-safe (the integrated server's worlds each have their own).</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.tickFixes}).</p>
 */
public final class TickingChunkSet {
    /** Creates vanilla's chunk-position object (a non-capturing constructor reference, so no allocation per call). */
    public interface ChunkFactory<T> {
        T create(int x, int z);
    }

    // Statistics for F3, across all worlds (approximate if two threads update them; diagnostics only).
    private static long reusedTicks;
    private static long rebuiltTicks;
    private static long squaresSkipped;

    private int[] xs = new int[16];
    private int[] zs = new int[16];
    private int count;
    private int distance;

    private int[] lastXs = new int[16];
    private int[] lastZs = new int[16];
    private int lastCount = -1;
    private int lastDistance;
    private int lastSetSize = -1;

    private final LongOpenHashSet seen = new LongOpenHashSet();

    /** Starts this tick's list of player centres, with vanilla's distance ({@code getChunkViewDistance()}). */
    public void begin(int distance) {
        this.count = 0;
        this.distance = distance;
    }

    /** Adds the next player in list order, by its block position. */
    public void addPlayer(double x, double z) {
        this.addCentre(chunkCoord(x), chunkCoord(z));
    }

    /** Adds the next player's chunk centre. */
    public void addCentre(int chunkX, int chunkZ) {
        if (this.count == this.xs.length) {
            this.xs = Arrays.copyOf(this.xs, this.count * 2);
            this.zs = Arrays.copyOf(this.zs, this.count * 2);
        }

        this.xs[this.count] = chunkX;
        this.zs[this.count] = chunkZ;
        this.count++;
    }

    /**
     * Brings {@code set} up to date for the centres given since {@link #begin}. Returns true when the set was already up
     * to date and was left alone, false when it was rebuilt.
     */
    public <T> boolean apply(Set<T> set, ChunkFactory<T> factory) {
        if (this.unchanged(set.size())) {
            reusedTicks++;
            return true;
        }

        set.clear();
        LongOpenHashSet seen = this.seen;
        seen.clear();
        int r = this.distance;

        for (int i = 0; i < this.count; i++) {
            int cx = this.xs[i];
            int cz = this.zs[i];

            if (!seen.add(pack(cx, cz))) {
                squaresSkipped++;
                continue; // vanilla's inserts for this square would all be no-ops
            }

            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    set.add(factory.create(dx + cx, dz + cz));
                }
            }
        }

        this.commit(set.size());
        rebuiltTicks++;
        return false;
    }

    private boolean unchanged(int setSize) {
        if (this.lastCount != this.count || this.lastDistance != this.distance || this.lastSetSize != setSize) {
            return false;
        }

        for (int i = 0; i < this.count; i++) {
            if (this.xs[i] != this.lastXs[i] || this.zs[i] != this.lastZs[i]) {
                return false;
            }
        }

        return true;
    }

    private void commit(int setSize) {
        if (this.lastXs.length < this.count) {
            this.lastXs = new int[this.xs.length];
            this.lastZs = new int[this.zs.length];
        }

        System.arraycopy(this.xs, 0, this.lastXs, 0, this.count);
        System.arraycopy(this.zs, 0, this.lastZs, 0, this.count);
        this.lastCount = this.count;
        this.lastDistance = this.distance;
        this.lastSetSize = setSize;
    }

    /** Forgets the last rebuild, so the next {@link #apply} rebuilds. */
    public void invalidate() {
        this.lastCount = -1;
    }

    /** {@code MathHelper.floor(pos / 16.0)} as 1.8.9 computes a player's chunk for this set. */
    public static int chunkCoord(double pos) {
        double d = pos / 16.0D;
        int i = (int) d;
        return d < i ? i - 1 : i;
    }

    private static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** One F3 line, or null before any world has ticked. */
    public static String debugLine() {
        long reused = reusedTicks, rebuilt = rebuiltTicks;

        if (reused + rebuilt == 0) {
            return null;
        }

        return "Velox tickFixes: ticking chunks " + reused + " reused, " + rebuilt + " rebuilt, " + squaresSkipped + " duplicate squares skipped";
    }
}
