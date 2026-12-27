package org.taumc.velox.terrain.meshcache;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ToLongFunction;

/**
 * A least-recently-used map bounded by the total size of its values in bytes. Evicted and replaced values are handed
 * to a release callback (for example to free native memory). All methods are synchronized: chunk build workers use it
 * concurrently.
 *
 * <p>Velox, 2026-12-17.</p>
 */
public final class ByteBudgetLru<K, V> {
    private final LinkedHashMap<K, V> map = new LinkedHashMap<>(256, 0.75f, true);
    private final ToLongFunction<V> sizeOf;
    private final Consumer<V> release;
    private long budgetBytes;
    private long usedBytes;
    private long hits, misses, stores, evictions;

    public ByteBudgetLru(long budgetBytes, ToLongFunction<V> sizeOf, Consumer<V> release) {
        this.budgetBytes = Math.max(0, budgetBytes);
        this.sizeOf = sizeOf;
        this.release = release;
    }

    public synchronized V get(K key) {
        V value = this.map.get(key);

        if (value == null) {
            this.misses++;
        } else {
            this.hits++;
        }

        return value;
    }

    /**
     * Looks a value up and applies {@code reader} to it while holding the lock, so the value can't be evicted (and
     * released) while it is read. Returns {@code null} on a miss.
     */
    public synchronized <R> R getAndRead(K key, java.util.function.Function<V, R> reader) {
        V value = this.get(key);
        return value == null ? null : reader.apply(value);
    }

    /**
     * Stores a value, evicting the least recently used entries until it fits. A value larger than the whole budget is
     * released at once and not stored.
     *
     * @return whether the value was stored
     */
    public synchronized boolean put(K key, V value) {
        long size = this.sizeOf.applyAsLong(value);

        if (size > this.budgetBytes) {
            this.release.accept(value);
            return false;
        }

        V previous = this.map.remove(key);

        if (previous != null) {
            this.usedBytes -= this.sizeOf.applyAsLong(previous);
            this.release.accept(previous);
        }

        Iterator<Map.Entry<K, V>> it = this.map.entrySet().iterator();

        while (this.usedBytes + size > this.budgetBytes && it.hasNext()) {
            V evicted = it.next().getValue();
            it.remove();
            this.usedBytes -= this.sizeOf.applyAsLong(evicted);
            this.release.accept(evicted);
            this.evictions++;
        }

        this.map.put(key, value);
        this.usedBytes += size;
        this.stores++;
        return true;
    }

    public synchronized void clear() {
        for (V value : this.map.values()) {
            this.release.accept(value);
        }

        this.map.clear();
        this.usedBytes = 0;
    }

    public synchronized int size() {
        return this.map.size();
    }

    public synchronized long usedBytes() {
        return this.usedBytes;
    }

    public synchronized String stats() {
        long lookups = this.hits + this.misses;
        return String.format("%d entries, %.1f/%.1f MiB, %d hits / %d lookups (%.0f%%), %d stored, %d evicted",
                this.map.size(), this.usedBytes / 1048576.0, this.budgetBytes / 1048576.0, this.hits, lookups,
                lookups == 0 ? 0.0 : 100.0 * this.hits / lookups, this.stores, this.evictions);
    }
}
