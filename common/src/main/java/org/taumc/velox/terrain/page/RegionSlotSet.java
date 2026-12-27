package org.taumc.velox.terrain.page;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the region slots of one terrain page ({@code -Dvelox.pageMultidraw}). Each
 * region whose geometry lives in a page holds one slot there; the slot is written into each of its vertices, and the
 * shader looks the region's camera-relative offset up by it, so one draw can cover every region in the page.
 * A region keeps its slot number for as long as its geometry exists (moving to another page needs that same number
 * free there), because the number is baked into vertices already on the GPU.
 */
public final class RegionSlotSet {
    private final int count;
    private long mask; // bit i set = slot i taken; count <= 64

    public RegionSlotSet(int count) {
        if (count < 1 || count > 64) {
            throw new IllegalArgumentException("slot count must be 1..64");
        }

        this.count = count;
    }

    public int count() {
        return this.count;
    }

    public boolean isFree(int slot) {
        return slot >= 0 && slot < this.count && (this.mask & (1L << slot)) == 0;
    }

    public boolean hasFree() {
        return Long.bitCount(this.mask) < this.count;
    }

    /** {@return the lowest free slot, now taken, or -1 if all are taken} */
    public int acquireAny() {
        for (int slot = 0; slot < this.count; slot++) {
            if ((this.mask & (1L << slot)) == 0) {
                this.mask |= 1L << slot;
                return slot;
            }
        }

        return -1;
    }

    /** Takes {@code slot}; {@return false if it was already taken} */
    public boolean acquire(int slot) {
        if (!this.isFree(slot)) {
            return false;
        }

        this.mask |= 1L << slot;
        return true;
    }

    public void release(int slot) {
        if (slot < 0 || slot >= this.count || (this.mask & (1L << slot)) == 0) {
            throw new IllegalStateException("slot " + slot + " is not taken");
        }

        this.mask &= ~(1L << slot);
    }

    public int taken() {
        return Long.bitCount(this.mask);
    }
}
