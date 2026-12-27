package org.taumc.velox.terrain;

/** Client world-local mirror of loaded chunks. Reads from other threads always fall through.
 * Populated only on load, never on cache miss, so unload callbacks cannot repopulate it. */
public final class LoadedChunkWindow<T> {
    private final Thread owner = Thread.currentThread();
    private final Object[] values = new Object[1024];
    private final long[] keys = new long[1024];
    private volatile boolean valid = true;

    private static int index(long key) {
        return ((int) key & 31) | (((int)(key >>> 32) & 31) << 5);
    }

    public static long key(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    public void record(int x, int z, T chunk) {
        if (Thread.currentThread() != owner) {
            valid = false;
            return;
        }
        long key = key(x, z);
        int i = index(key);
        if (chunk != null || keys[i] == key) {
            keys[i] = key;
            values[i] = chunk;
        }
    }

    @SuppressWarnings("unchecked")
    public T get(long key) {
        if (Thread.currentThread() != owner || !valid) return null;
        int i = index(key);
        return keys[i] == key ? (T)values[i] : null;
    }
}
