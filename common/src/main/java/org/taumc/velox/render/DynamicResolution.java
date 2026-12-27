package org.taumc.velox.render;

import org.taumc.velox.timing.BoundClassifier;

/**
 * Steps the world's render scale from the timings' one-second verdict (plan B10 with B7's classifier). A GPU-bound
 * second lowers the scale one step at once; it goes back up one step only after a run of seconds that aren't GPU-bound.
 * If a raise is followed by a GPU-bound second within a few seconds (the scale was too high after all), the run needed
 * for the next raise doubles, up to {@link #MAX_RAISE_AFTER} seconds; a minute without a GPU-bound second resets it.
 * Unknown seconds (timings warming up, a menu) change nothing. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class DynamicResolution {
    static final int BASE_RAISE_AFTER = 3;
    static final int MAX_RAISE_AFTER = 48;
    /** A GPU-bound second this soon after a raise counts as an oscillation. */
    static final int OSCILLATION_SECONDS = 5;
    /** Seconds without a GPU-bound one after which the raise run goes back to {@link #BASE_RAISE_AFTER}. */
    static final int CALM_RESET_SECONDS = 60;

    private final double min;
    private final double max;
    private final double step;

    private double scale;
    private int quietSeconds;
    private int secondsSinceRaise = Integer.MAX_VALUE;
    private int secondsSinceGpuBound;
    private int raiseAfter = BASE_RAISE_AFTER;
    private long lowered;
    private long raised;

    public DynamicResolution(double min, double max, double step) {
        this.max = clamp(max, 0.1, 1.0);
        this.min = clamp(Math.min(min, this.max), 0.1, this.max);
        this.step = Math.max(0.01, step);
        this.scale = this.max;
    }

    /** One call per new one-second verdict. @return the scale to use from now on */
    public double update(BoundClassifier.Bound bound) {
        if (secondsSinceRaise != Integer.MAX_VALUE) {
            secondsSinceRaise++;
        }

        switch (bound) {
            case GPU:
                quietSeconds = 0;
                secondsSinceGpuBound = 0;

                if (secondsSinceRaise <= OSCILLATION_SECONDS) {
                    raiseAfter = Math.min(MAX_RAISE_AFTER, raiseAfter * 2);
                }

                secondsSinceRaise = Integer.MAX_VALUE;

                if (scale > min) {
                    scale = snap(Math.max(min, scale - step));
                    lowered++;
                }
                break;
            case CPU:
            case CAPPED:
                quietSeconds++;
                secondsSinceGpuBound++;

                if (secondsSinceGpuBound >= CALM_RESET_SECONDS) {
                    raiseAfter = BASE_RAISE_AFTER;
                }

                if (quietSeconds >= raiseAfter && scale < max) {
                    scale = snap(Math.min(max, scale + step));
                    quietSeconds = 0;
                    secondsSinceRaise = 0;
                    raised++;
                }
                break;
            default:
                break;
        }

        return scale;
    }

    // Keeps the scale on the min + k * step grid (and exactly at max), so it can't drift with float error.
    private double snap(double value) {
        if (value >= max - 1e-9) {
            return max;
        }

        double k = Math.round((value - min) / step);
        return clamp(min + k * step, min, max);
    }

    public double scale() {
        return scale;
    }

    public int raiseAfterSeconds() {
        return raiseAfter;
    }

    public long timesLowered() {
        return lowered;
    }

    public long timesRaised() {
        return raised;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
