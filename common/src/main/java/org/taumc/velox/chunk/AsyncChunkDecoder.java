package org.taumc.velox.chunk;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Off-thread decoding of chunk packets for {@code -Dvelox.asyncChunkDecode}. The network thread, as a packet arrives,
 * takes a detached scratch object (a chunk built on the main thread) from a pool and submits a job that runs the game's
 * own decode into it on a worker. The main thread, when it handles the same packet in packet order, takes the packet's
 * jobs, waits for each (usually already done) and moves the decoded data into the real chunk; a missing or failed job
 * means the game decodes on the main thread as before.
 *
 * <p>Scratch objects are created only on the main thread ({@link #topUp}) because building one can touch the game's
 * shared state; the worker only fills them. Jobs are keyed by packet identity; at most {@code maxOutstanding} jobs are in
 * flight, beyond that packets are left to the main thread.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class AsyncChunkDecoder<S> {
    /** Decodes one chunk's data into a scratch object (the game's own decode). */
    public interface Decode<S> {
        void decode(S scratch, byte[] data, int mask) throws Exception;
    }

    /** One chunk's decode. */
    public static final class Job<S> {
        public final byte[] data;
        public final int mask;
        public final S scratch;
        private final FutureTask<Boolean> task;

        Job(byte[] data, int mask, S scratch, FutureTask<Boolean> task) {
            this.data = data;
            this.mask = mask;
            this.scratch = scratch;
            this.task = task;
        }

        public boolean isDone() {
            return this.task.isDone();
        }

        /** Waits for the decode; true when it completed without an exception. */
        public boolean await() {
            try {
                return this.task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (ExecutionException e) {
                return false;
            }
        }
    }

    private final Decode<S> decode;
    private final Executor executor;
    private final int maxOutstanding;
    private final ConcurrentLinkedQueue<S> pool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger poolSize = new AtomicInteger();
    private final Map<Object, Job<S>[]> jobs = new ConcurrentHashMap<>();
    private final AtomicInteger outstanding = new AtomicInteger();

    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong poolEmpty = new AtomicLong();

    public AsyncChunkDecoder(Decode<S> decode, Executor executor, int maxOutstanding) {
        this.decode = decode;
        this.executor = executor;
        this.maxOutstanding = maxOutstanding;
    }

    /** Main thread: adds scratch objects until the pool holds {@code target}. */
    public void topUp(int target, Supplier<S> factory) {
        while (this.poolSize.get() < target) {
            this.pool.add(factory.get());
            this.poolSize.incrementAndGet();
        }
    }

    /** Drops pooled scratch objects (e.g. built for a world that is gone) and forgets jobs not yet taken. */
    public void reset() {
        while (this.pool.poll() != null) {
            this.poolSize.decrementAndGet();
        }

        this.jobs.clear();
    }

    public int pooled() {
        return this.poolSize.get();
    }

    /** Peeks at one pooled scratch object (to check which world it was built for), or null. */
    public S peekPooled() {
        return this.pool.peek();
    }

    /** Network thread: starts decoding one chunk, or returns null when no scratch is free or too many are in flight. */
    public Job<S> submit(byte[] data, int mask) {
        if (this.outstanding.get() >= this.maxOutstanding) {
            return null;
        }

        S scratch = this.pool.poll();

        if (scratch == null) {
            this.poolEmpty.incrementAndGet();
            return null;
        }

        this.poolSize.decrementAndGet();
        this.outstanding.incrementAndGet();
        FutureTask<Boolean> task = new FutureTask<>(() -> {
            try {
                this.decode.decode(scratch, data, mask);
                return Boolean.TRUE;
            } catch (Exception | Error e) {
                this.failed.incrementAndGet();
                throw e;
            } finally {
                this.outstanding.decrementAndGet();
            }
        });
        Job<S> job = new Job<>(data, mask, scratch, task);
        this.submitted.incrementAndGet();
        this.executor.execute(task);
        return job;
    }

    /** Network thread: registers a packet's jobs (an entry may be null). */
    public void register(Object packet, Job<S>[] packetJobs) {
        this.jobs.put(packet, packetJobs);
    }

    /** Main thread: takes a packet's jobs, or null. */
    public Job<S>[] take(Object packet) {
        return this.jobs.remove(packet);
    }

    public int pendingPackets() {
        return this.jobs.size();
    }

    public long submitted() {
        return this.submitted.get();
    }

    public long failed() {
        return this.failed.get();
    }

    public long poolEmpty() {
        return this.poolEmpty.get();
    }
}
