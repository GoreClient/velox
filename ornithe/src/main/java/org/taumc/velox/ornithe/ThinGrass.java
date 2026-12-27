package org.taumc.velox.ornithe;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-27: leaves out a share of the tall grass and ferns while chunks are built. The client sets it from
// the player's settings; everything is drawn unless he asks for less. Flowers, crops and dead bushes always stay.
public final class ThinGrass {
    private static volatile int keep = 100;

    private ThinGrass() {
    }

    // Per cent that is still drawn. Counts for chunks built after this: the caller has them built again.
    public static void keep(int percent) {
        keep = Math.max(0, Math.min(100, percent));
    }

    public static boolean active() {
        return keep < 100;
    }

    // The same column always decides the same way, so both halves of high grass stay or go together.
    public static boolean leavesOut(int x, int z) {
        int h = x * 0x2F0B4C47 + z * 0x6A09E667;
        h = (h ^ h >>> 15) * 0x85EBCA6B;
        h ^= h >>> 13;
        return (h >>> 1) % 100 >= keep;
    }
}
