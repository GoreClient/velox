package org.taumc.velox.text;

/**
 * One cached piece of text (a nametag, a chat line, a tab-list name), valid while up to four key objects are the same
 * instances as when it was stored and it is younger than a maximum age. Keys are compared by reference: every key Velox
 * uses is an immutable value (a {@code String}, a text component that vanilla never changes after building it) or an
 * object whose identity changes when its content does (a team), so a reference compare is exact and costs nothing.
 *
 * <p>{@link #payload} holds whatever the caller needs to hand back to vanilla on a hit (for nametags, vanilla's own
 * text component from the last miss); {@link #text} holds the cached string. Neither is touched by this class except
 * to clear them when the entry is reset.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.textCache}).</p>
 */
public final class TextCacheEntry {
    private static final Object UNSET = new Object();

    private Object key0 = UNSET, key1 = UNSET, key2 = UNSET, key3 = UNSET;
    private long storedAt;

    /** Caller data returned on a hit, e.g. vanilla's text component; cleared by {@link #reset}. */
    public Object payload;
    /** The cached string; null until the caller fills it after a reset. */
    public String text;

    /** Whether the entry holds a value for exactly these keys (by reference) and is younger than {@code maxAgeNanos}. */
    public boolean matches(Object k0, Object k1, Object k2, Object k3, long nowNanos, long maxAgeNanos) {
        return this.key0 == k0 && this.key1 == k1 && this.key2 == k2 && this.key3 == k3
                && nowNanos - this.storedAt < maxAgeNanos;
    }

    /** Starts a new value for these keys: clears {@link #payload} and {@link #text}, which the caller then fills. */
    public void reset(Object k0, Object k1, Object k2, Object k3, long nowNanos) {
        this.key0 = k0;
        this.key1 = k1;
        this.key2 = k2;
        this.key3 = k3;
        this.storedAt = nowNanos;
        this.payload = null;
        this.text = null;
    }

    /** Forgets the value; the next {@link #matches} answers false. */
    public void invalidate() {
        this.key0 = this.key1 = this.key2 = this.key3 = UNSET;
        this.payload = null;
        this.text = null;
    }
}
