package org.taumc.velox.frame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interns {@link StateBlock}s to ids that fit a packet key's state field (256). Intern once when a renderer is set up
 * and keep the id; looking one up is a map access. Thread-safe. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class StateBlocks {
    public static final int CAPACITY = 1 << PacketKey.STATE_BITS;

    private final Map<StateBlock, Integer> ids = new HashMap<>();
    private final List<StateBlock> blocks = new ArrayList<>();

    /** @return the block's id, or -1 when all 256 are taken (draw such packets immediately) */
    public synchronized int intern(StateBlock block) {
        Integer id = this.ids.get(block);

        if (id != null) {
            return id;
        }

        if (this.blocks.size() >= CAPACITY) {
            return -1;
        }

        int next = this.blocks.size();
        this.blocks.add(block);
        this.ids.put(block, next);
        return next;
    }

    public synchronized StateBlock get(int id) {
        return this.blocks.get(id);
    }

    public synchronized int size() {
        return this.blocks.size();
    }
}
