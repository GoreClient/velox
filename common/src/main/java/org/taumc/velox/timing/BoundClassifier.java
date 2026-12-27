package org.taumc.velox.timing;

/**
 * Says what limits the frame rate, from per-frame averages (plan B7). Velox, 2026-12-17.
 *
 * <p>GL can't report GPU busy time: timestamp deltas include GPU idle gaps, and GPUs downclock under light load. So the
 * main evidence is where the CPU <em>waited</em>: in the frame limiter (capped), or in the swap and the frames-in-flight
 * fence (GPU-bound, or vsync if it is on). GPU time is only used when neither wait was measured.</p>
 */
public final class BoundClassifier {
    private BoundClassifier() {
    }

    public enum Bound {
        UNKNOWN("unknown"),
        CPU("CPU"),
        GPU("GPU (or vsync)"),
        CAPPED("FPS cap");

        private final String displayName;

        Bound(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return this.displayName;
        }
    }

    /** Share of the frame spent in the limiter above which the frame rate is set by the cap. */
    static final double CAPPED_SHARE = 0.10;
    /** Share of the frame spent blocked in swap or fence waits above which the GPU (or vsync) sets the pace. */
    static final double BLOCKED_SHARE = 0.20;
    /** Without wait measurements: GPU frame time at or above this share of the interval means GPU-bound (plan B7). */
    static final double GPU_SHARE = 0.90;

    /**
     * All arguments are averages in milliseconds; NaN means "not measured".
     *
     * @param intervalMs  time between frame starts
     * @param waitMs      time in the frame limiter
     * @param swapMs      time in the buffer swap
     * @param fenceMs     time waiting on the frames-in-flight fence
     * @param gpuMs       GPU frame time from timestamps
     */
    public static Bound classify(double intervalMs, double waitMs, double swapMs, double fenceMs, double gpuMs) {
        if (!(intervalMs > 0)) {
            return Bound.UNKNOWN;
        }

        if (waitMs >= CAPPED_SHARE * intervalMs) {
            return Bound.CAPPED;
        }

        boolean waitsMeasured = !Double.isNaN(swapMs) || !Double.isNaN(fenceMs);

        if (waitsMeasured) {
            double blocked = zeroIfNaN(swapMs) + zeroIfNaN(fenceMs);
            return blocked >= BLOCKED_SHARE * intervalMs ? Bound.GPU : Bound.CPU;
        }

        if (!Double.isNaN(gpuMs)) {
            return gpuMs >= GPU_SHARE * intervalMs ? Bound.GPU : Bound.CPU;
        }

        return Bound.UNKNOWN;
    }

    private static double zeroIfNaN(double v) {
        return Double.isNaN(v) ? 0.0 : v;
    }
}
