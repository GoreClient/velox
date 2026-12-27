package org.taumc.velox.ornithe;

import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.diag.AllocationMeter;

/**
 * Per-frame diagnostics for the front end: {@code -Dvelox.allocMeter} (bytes the render thread allocates per frame).
 * Uses no Minecraft or GL names, so it is the same for every Stonecutter version.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17. Render thread only.</p>
 */
public final class VeloxFrameStats {
    private VeloxFrameStats() {
    }

    /** The render thread's allocation meter, or {@code null} when the switch is off or the JVM can't measure. */
    private static final AllocationMeter ALLOCATIONS = VeloxFrontendTuning.ALLOC_METER
            ? AllocationMeter.createForCallingThread(VeloxFrontendTuning.ALLOC_METER_SECONDS)
            : null;

    /** Call once per frame on the render thread (from {@code CeleritasWorldRenderer.setupTerrain}). */
    public static void beginFrame() {
        if (ALLOCATIONS != null) {
            ALLOCATIONS.beginFrame();
        }
    }

    /** The F3 line, or {@code null} when the meter is off. */
    public static String debugLine() {
        return ALLOCATIONS == null ? null : ALLOCATIONS.debugLine();
    }
}
