package org.taumc.velox.entity;

/**
 * The pose slots of one entity, one per (model, part visibility, inputs) seen recently: a player typically uses the main
 * model once and the armor models up to four times per frame with different visible parts. At most {@link #MAX} slots;
 * beyond that the least recently used is reassigned.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.poseLod}).</p>
 */
public final class PoseSlots {
    public static final int MAX = 8;

    private PoseSlot[] slots = new PoseSlot[2];
    private int count;

    /** The slot for these inputs: an existing one if they match, else a new or reassigned (invalid) one. */
    public PoseSlot claim(Object model, long visibleMask, int key, int scaleBits) {
        PoseSlot oldest = null;

        for (int i = 0; i < this.count; i++) {
            PoseSlot slot = this.slots[i];

            if (slot.sameInputs(model, visibleMask, key, scaleBits)) {
                return slot;
            }

            if (oldest == null || slot.lastUsedNanos < oldest.lastUsedNanos) {
                oldest = slot;
            }
        }

        PoseSlot slot;

        if (this.count < MAX) {
            if (this.count == this.slots.length) {
                this.slots = java.util.Arrays.copyOf(this.slots, this.count * 2);
            }

            slot = this.slots[this.count++] = new PoseSlot();
        } else {
            slot = oldest;
        }

        slot.assign(model, visibleMask, key, scaleBits);
        return slot;
    }

    public int size() {
        return this.count;
    }
}
