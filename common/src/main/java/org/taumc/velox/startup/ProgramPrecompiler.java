package org.taumc.velox.startup;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Spreads the compiling of program variants over frames (plan B9, {@code velox.precompileShaders}). Keys are queued
 * once; each {@link #tick} starts a few compiles and finishes the ones the driver reports done, so no single frame
 * waits for a whole batch.
 *
 * <ul>
 *     <li>With parallel shader compile (the driver can say when a program is done), every queued compile starts at once
 *     and each is finished as soon as the driver reports it complete.</li>
 *     <li>Without it, one compile starts per tick and is finished {@code minTicksBeforeFinish} ticks later, giving a
 *     driver that compiles in the background time to do so before the (possibly blocking) status check.</li>
 * </ul>
 *
 * <p>When the renderer needs a variant before it is done, {@link #take} hands over the started compile so it is
 * finished once instead of compiled twice. Pure logic: the compile itself is behind {@link Starter} and
 * {@link Pending}. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.</p>
 */
public final class ProgramPrecompiler<K, P> {
    /** Starts compiling one variant. May throw; the key is then dropped. */
    public interface Starter<K, P> {
        Pending<P> start(K key);
    }

    /** A started compile. */
    public interface Pending<P> {
        boolean isComplete();

        P finish();

        void delete();
    }

    /** Receives finished programs, and keys that failed. */
    public interface Sink<K, P> {
        void finished(K key, P program);

        void failed(K key, RuntimeException error);
    }

    private final Starter<K, P> starter;
    private final int startsPerTick;
    private final int minTicksBeforeFinish;
    private final ArrayDeque<K> queue = new ArrayDeque<>();
    private final Map<K, Started<P>> started = new LinkedHashMap<>();
    private long tick;
    private int finishedCount;
    private int failedCount;

    private record Started<P>(Pending<P> pending, long tick) {
    }

    /**
     * @param startsPerTick        most compiles started per tick (at least 1)
     * @param minTicksBeforeFinish ticks between starting a compile and finishing it (0 finishes in the same tick when
     *                             the driver says it is complete)
     */
    public ProgramPrecompiler(Starter<K, P> starter, int startsPerTick, int minTicksBeforeFinish) {
        this.starter = starter;
        this.startsPerTick = Math.max(1, startsPerTick);
        this.minTicksBeforeFinish = Math.max(0, minTicksBeforeFinish);
    }

    /** Queues keys that aren't queued or started yet. */
    public void enqueue(Collection<K> keys) {
        for (K key : keys) {
            if (!this.started.containsKey(key) && !this.queue.contains(key)) {
                this.queue.add(key);
            }
        }
    }

    /**
     * Removes a key the renderer needs now. @return its started compile (to finish now), or null when it hadn't
     * started (the caller compiles it as usual; it is no longer queued)
     */
    public @Nullable Pending<P> take(K key) {
        Started<P> s = this.started.remove(key);

        if (s != null) {
            return s.pending;
        }

        this.queue.remove(key);
        return null;
    }

    /** Finishes compiles that are done, then starts more. */
    public void tick(Sink<K, P> sink) {
        this.tick++;

        Iterator<Map.Entry<K, Started<P>>> it = this.started.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<K, Started<P>> entry = it.next();
            Started<P> s = entry.getValue();

            if (this.tick - s.tick < this.minTicksBeforeFinish || !s.pending.isComplete()) {
                continue;
            }

            it.remove();

            try {
                P program = s.pending.finish();
                this.finishedCount++;
                sink.finished(entry.getKey(), program);
            } catch (RuntimeException e) {
                this.failedCount++;
                sink.failed(entry.getKey(), e);
            }
        }

        for (int i = 0; i < this.startsPerTick && !this.queue.isEmpty(); i++) {
            K key = this.queue.poll();

            try {
                this.started.put(key, new Started<>(this.starter.start(key), this.tick));
            } catch (RuntimeException e) {
                this.failedCount++;
                sink.failed(key, e);
            }
        }
    }

    /** True when nothing is queued or in progress. */
    public boolean isIdle() {
        return this.queue.isEmpty() && this.started.isEmpty();
    }

    /** Deletes everything in progress and forgets the queue (renderer teardown). */
    public void clear() {
        for (Started<P> s : this.started.values()) {
            try {
                s.pending.delete();
            } catch (RuntimeException ignored) {
            }
        }

        this.started.clear();
        this.queue.clear();
    }

    public int queued() {
        return this.queue.size();
    }

    public int inProgress() {
        return this.started.size();
    }

    public int finishedCount() {
        return this.finishedCount;
    }

    public int failedCount() {
        return this.failedCount;
    }
}
