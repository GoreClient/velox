package org.taumc.velox.light;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import java.util.function.LongConsumer;

/**
 * Client light checks for {@code -Dvelox.coalescedLight}: block changes enqueue their position (packed as a long)
 * instead of re-lighting at once; repeats of a position merge; {@link #drain} runs each position's check once, in the
 * order each was first queued. The queue belongs to one world: positions queued for another world are dropped.
 * Render thread only.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class LightQueue {
    private final LongLinkedOpenHashSet positions = new LongLinkedOpenHashSet();
    private Object world;
    private long queued;
    private long merged;
    private long drained;
    private int largestDrain;

    /** Queues a check of {@code pos} in {@code world}. */
    public void add(Object world, long pos) {
        if (world != this.world) {
            this.positions.clear();
            this.world = world;
        }

        if (this.positions.add(pos)) {
            this.queued++;
        } else {
            this.merged++;
        }
    }

    /** Runs the queued checks, if they belong to {@code currentWorld}; drops them otherwise. */
    public void drain(Object currentWorld, LongConsumer check) {
        if (currentWorld != this.world) {
            this.positions.clear();
            this.world = currentWorld;
            return;
        }

        int n = 0;

        while (!this.positions.isEmpty()) {
            check.accept(this.positions.removeFirstLong());
            n++;
        }

        this.drained += n;
        this.largestDrain = Math.max(this.largestDrain, n);
    }

    public int size() {
        return this.positions.size();
    }

    public long queued() {
        return this.queued;
    }

    /** Checks saved: positions queued again before they were drained. */
    public long merged() {
        return this.merged;
    }

    public long drained() {
        return this.drained;
    }

    public int largestDrain() {
        return this.largestDrain;
    }
}
