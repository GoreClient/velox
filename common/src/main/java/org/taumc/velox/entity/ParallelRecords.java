package org.taumc.velox.entity;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/**
 * A small pool of worker threads that compute per-item records for one frame ({@code -Dvelox.parallelEntities}). The
 * render thread publishes the frame's items with {@link #begin} and goes on with its own work; workers claim items from
 * a shared cursor. The render thread never waits for a record: one that isn't ready yet is computed by the caller
 * itself. {@link #end} stops the frame and returns once no worker is inside {@code compute}, so after it no worker
 * touches anything the items refer to until the next {@code begin}.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class ParallelRecords<T> {
    /** Computes one item's record for a frame; runs on a worker thread. */
    public interface Compute<T> {
        void compute(T item, int frame);
    }

    private final Compute<T> compute;
    private final Thread[] threads;
    private final AtomicInteger cursor = new AtomicInteger();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicLong computed = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();

    // Written by begin() before the volatile generation write, read by workers after reading it.
    private Object[] items = new Object[0];
    private int count;
    private int frame;
    private volatile int generation;
    // The generation whose items may be claimed, or 0 between end() and the next begin(). Claims check it after
    // registering in inFlight, so a worker that still holds an old generation can never claim an index of a new frame.
    private volatile int live;
    private volatile boolean shutdown;

    public ParallelRecords(int threadCount, String name, Compute<T> compute) {
        this.compute = compute;
        this.threads = new Thread[threadCount];

        for (int i = 0; i < threadCount; i++) {
            Thread thread = new Thread(this::run, name + " " + (i + 1));
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            this.threads[i] = thread;
            thread.start();
        }
    }

    /** Render thread: publishes this frame's items (the array is read until {@link #end}). */
    public void begin(T[] items, int count, int frame) {
        this.items = items;
        this.count = count;
        this.frame = frame;
        this.cursor.set(0);
        int g = this.generation + 1;

        if (g == 0) {
            g = 1;
        }

        this.live = g;
        this.generation = g;

        for (Thread thread : this.threads) {
            LockSupport.unpark(thread);
        }
    }

    /** Render thread: stops the frame; returns once no worker is computing a record. */
    public void end() {
        this.live = 0;

        while (this.inFlight.get() != 0) {
            Thread.yield(); // at most one record per worker to finish (a few microseconds)
        }
    }

    /** Stops the workers for good. */
    public void shutdown() {
        this.shutdown = true;
        this.end();

        for (Thread thread : this.threads) {
            LockSupport.unpark(thread);
        }
    }

    public long computed() {
        return this.computed.get();
    }

    public long failures() {
        return this.failures.get();
    }

    @SuppressWarnings("unchecked")
    private void run() {
        int seen = 0; // generation starts at 0; reading the field here could skip a begin() made before this thread ran

        while (!this.shutdown) {
            int g = this.generation;

            if (g == seen) {
                LockSupport.park(this);
                continue;
            }

            seen = g;
            Object[] frameItems = this.items;
            int frameCount = this.count;
            int frameId = this.frame;

            while (true) {
                // Dekker-style hand-shake with end(): either end() sees this worker in flight and waits, or this worker
                // sees the stop and leaves without touching an item.
                this.inFlight.incrementAndGet();

                try {
                    if (this.live != g) {
                        break;
                    }

                    int i = this.cursor.getAndIncrement();

                    if (i >= frameCount) {
                        break;
                    }

                    try {
                        this.compute.compute((T) frameItems[i], frameId);
                        this.computed.incrementAndGet();
                    } catch (RuntimeException | Error e) {
                        this.failures.incrementAndGet(); // the caller computes it itself
                    }
                } finally {
                    this.inFlight.decrementAndGet();
                }
            }
        }
    }
}
