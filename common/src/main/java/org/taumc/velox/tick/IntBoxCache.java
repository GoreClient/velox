package org.taumc.velox.tick;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.util.ConcurrentModificationException;
import java.util.Map;

/**
 * Hands out the {@code Integer} key objects a {@code Map<Integer, ?>} already holds, so a lookup that vanilla boxes
 * ({@code map.get(Integer.valueOf(index))}) allocates nothing. Used for 1.8.9's item model cache
 * ({@code ItemModelShaper.getModel(Item, int)}, MCP {@code ItemModelMesher.getItemModel}), which boxes
 * {@code id << 16 | meta} (usually above the JDK's small-integer cache) for every item drawn.
 *
 * <p>Exact by construction: the returned object always equals {@code Integer.valueOf(value)}, so the map finds the
 * same entry; a stale or missing box only means a fresh one is allocated, as vanilla does. The boxes are refreshed when
 * the map's size changes.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.tickFixes}).</p>
 */
public final class IntBoxCache {
    private final Int2ObjectOpenHashMap<Integer> boxes = new Int2ObjectOpenHashMap<>();
    private int sourceSize = -1;
    private long reused;
    private long allocated;

    /** The key object {@code source} holds for {@code value}, or a new box when it holds none. */
    public Integer box(Map<Integer, ?> source, int value) {
        if (source.size() != this.sourceSize) {
            this.refresh(source);
        }

        Integer box = this.boxes.get(value);

        // Another thread may be refreshing: only a box that really is the asked number counts.
        if (box != null && box == value) {
            this.reused++;
            return box;
        }

        this.allocated++;
        return Integer.valueOf(value);
    }

    private synchronized void refresh(Map<Integer, ?> source) {
        try {
            this.boxes.clear();

            for (Integer key : source.keySet()) {
                if (key != null) {
                    this.boxes.put(key.intValue(), key);
                }
            }

            this.sourceSize = source.size();
        } catch (ConcurrentModificationException changing) {
            // Another thread is filling the game's map right now. Vanilla only reads it here and does not mind; the
            // next lookup tries again and until then lookups allocate their box as vanilla does.
            this.sourceSize = -1;
        }
    }

    public long reused() {
        return this.reused;
    }

    public long allocated() {
        return this.allocated;
    }
}
