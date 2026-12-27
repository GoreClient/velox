package org.taumc.velox.timing;

/**
 * Average, maximum and count of one metric over a window; {@link #publish()} closes the window and keeps its values
 * for display while the next one fills. Values are in nanoseconds. Velox, 2026-12-17.
 */
public final class WindowStat {
    private long sum;
    private long max;
    private int count;

    private double lastAvg = Double.NaN;
    private double lastMax = Double.NaN;
    private int lastCount;

    public void add(long nanos) {
        if (nanos < 0) {
            return;
        }

        this.sum += nanos;
        this.count++;

        if (nanos > this.max) {
            this.max = nanos;
        }
    }

    public void publish() {
        if (this.count > 0) {
            this.lastAvg = (double) this.sum / this.count;
            this.lastMax = this.max;
        } else {
            this.lastAvg = Double.NaN;
            this.lastMax = Double.NaN;
        }

        this.lastCount = this.count;
        this.sum = 0;
        this.max = 0;
        this.count = 0;
    }

    /** Average of the last closed window in nanoseconds, NaN if it had no samples. */
    public double avgNanos() {
        return this.lastAvg;
    }

    public double maxNanos() {
        return this.lastMax;
    }

    public int count() {
        return this.lastCount;
    }

    public double avgMillis() {
        return this.lastAvg / 1_000_000.0;
    }

    public double maxMillis() {
        return this.lastMax / 1_000_000.0;
    }
}
