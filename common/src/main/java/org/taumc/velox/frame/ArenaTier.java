package org.taumc.velox.frame;

import java.util.Locale;

/**
 * How the {@link FrameArena}'s buffer reaches the GPU (plan cpu-frame #4). Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-18.
 */
public enum ArenaTier {
    /** T1, GL 4.4 / ARB_buffer_storage: mapped once, persistent and coherent; a fence per segment. */
    PERSISTENT("T1 persistent"),
    /** T2, GL 3.0 map_buffer_range + GL 3.2 sync (macOS): each segment mapped unsynchronised while written. */
    MAP_RANGE("T2 map range"),
    /** T3, GL 2.1: a CPU copy, uploaded by re-specifying (orphaning) the buffer at each commit. */
    ORPHAN("T3 orphan");

    private final String label;

    ArenaTier(String label) {
        this.label = label;
    }

    public String label() {
        return this.label;
    }

    /**
     * The best tier the context supports, or the one {@code forced} names ({@code t1}, {@code t2}, {@code t3}) if the
     * context supports it ({@code auto} or anything else: the best).
     *
     * @param bufferStorage GL 4.4 or ARB_buffer_storage
     * @param mapRange      GL 3.0 or ARB_map_buffer_range
     * @param sync          GL 3.2 or ARB_sync
     * @param copyBuffer    GL 3.1 or ARB_copy_buffer (the arena binds its buffer to GL_COPY_WRITE_BUFFER for T1/T2)
     */
    public static ArenaTier select(boolean bufferStorage, boolean mapRange, boolean sync, boolean copyBuffer,
                                   String forced) {
        boolean t2 = mapRange && sync && copyBuffer;
        boolean t1 = t2 && bufferStorage;
        String f = forced == null ? "auto" : forced.trim().toLowerCase(Locale.ROOT);

        if (f.equals("t3")) {
            return ORPHAN;
        } else if (f.equals("t2") && t2) {
            return MAP_RANGE;
        }

        return t1 ? PERSISTENT : t2 ? MAP_RANGE : ORPHAN;
    }
}
