package org.taumc.velox.entity;

import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;

/**
 * The decision behind {@code -Dvelox.capeDistance}: whether a player's cape is drawn, from the player's offset to the
 * camera. Capes further than the limit are skipped; at 48 blocks a cape is a few pixels. A limit of 0 or less never
 * skips. Counts are for F3 (render thread only).
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class CapeDistance {
    private final double limitSq;
    private long drawn;
    private long skipped;

    /** The instance for {@code -Dvelox.capeDistance}; created on first use, which also adds its F3 line. */
    public static CapeDistance global() {
        return Global.INSTANCE;
    }

    private static final class Global {
        static final CapeDistance INSTANCE = new CapeDistance(VeloxFrontendTuning.CAPE_DISTANCE);

        static {
            VeloxDebugLines.register(() -> INSTANCE.debugLine(VeloxFrontendTuning.CAPE_DISTANCE));
        }
    }

    public CapeDistance(int blocks) {
        this.limitSq = blocks <= 0 ? Double.POSITIVE_INFINITY : (double) blocks * blocks;
    }

    /** Whether to draw a cape whose wearer is at this offset from the camera. */
    public boolean draw(double dx, double dy, double dz) {
        if (dx * dx + dy * dy + dz * dz > this.limitSq) {
            this.skipped++;
            return false;
        }

        this.drawn++;
        return true;
    }

    public long drawn() {
        return this.drawn;
    }

    public long skipped() {
        return this.skipped;
    }

    public String debugLine(int blocks) {
        return "Velox capeDistance " + blocks + ": " + this.skipped + " capes skipped, " + this.drawn + " drawn";
    }
}
