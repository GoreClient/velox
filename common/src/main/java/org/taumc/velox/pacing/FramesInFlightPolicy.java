package org.taumc.velox.pacing;

import org.taumc.velox.platform.DriverProfile;
import org.taumc.velox.platform.GpuVendor;

import java.util.Locale;

/**
 * How many frames the CPU may run ahead of the GPU (plan B6). Celeritas has a fence-based limiter
 * ({@code RenderAheadManager}) that its Forge 1.12 and modern front ends use; the 1.8.9 front end never did, so the
 * driver decides. Pure. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Auto: 2 on NVIDIA and AMD (1 with vsync, the plan's latency default), 4 on Intel Arc (Intel says fewer hurts Arc),
 * 3 elsewhere (2 with vsync). Needs fences (GL 3.2 or ARB_sync).</p>
 */
public final class FramesInFlightPolicy {
    private FramesInFlightPolicy() {
    }

    public static final int MAX = 4;
    public static final int OFF = 0;
    public static final int AUTO = -1;

    /** Parses the switch: "off" (default), "auto" or a number 1-4. Anything else is off. */
    public static int parse(String value) {
        if (value == null) {
            return OFF;
        }

        String v = value.trim().toLowerCase(Locale.ROOT);

        if (v.equals("auto")) {
            return AUTO;
        }

        try {
            int n = Integer.parseInt(v);
            return n >= 1 ? Math.min(n, MAX) : OFF;
        } catch (NumberFormatException e) {
            return OFF;
        }
    }

    /**
     * @param setting from {@link #parse}
     * @return frames allowed in flight, or {@link #OFF} to leave it to the driver
     */
    public static int choose(int setting, DriverProfile profile, boolean hasSync, boolean vsync) {
        if (setting == OFF || !hasSync) {
            return OFF;
        }

        if (setting > 0) {
            return setting;
        }

        if (profile == null) {
            return OFF;
        }

        if (profile.isIntelArc()) {
            return 4;
        }

        if (!profile.mesa() && (profile.vendor() == GpuVendor.NVIDIA || profile.vendor() == GpuVendor.AMD)) {
            return vsync ? 1 : 2;
        }

        return vsync ? 2 : 3;
    }
}
