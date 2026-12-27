package org.taumc.velox.diag;

import org.apache.logging.log4j.LogManager;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Measures how many bytes one thread allocates per frame, for {@code -Dvelox.allocMeter}. Call {@link #beginFrame()}
 * once per frame, always from the same thread; the bytes allocated between two calls are one frame's sample. Every
 * report interval a summary (mean, median, 99th percentile and largest frame) is logged and kept for F3.
 *
 * <p>Recording a frame allocates nothing; only the summary, once per interval, builds a string.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17.</p>
 */
public final class AllocationMeter {
    /** Percentiles are taken over at most this many of the window's most recent frames. */
    static final int MAX_SAMPLES = 8192;

    private final LongSupplier allocatedBytes;
    private final LongSupplier nanoTime;
    private final long reportIntervalNanos;
    private final Consumer<String> log;

    private final long[] samples = new long[MAX_SAMPLES];
    private final long[] sorted = new long[MAX_SAMPLES];

    private boolean started;
    private long lastBytes;
    private long windowStartNanos;
    private int samplePos;
    private long windowFrames;
    private long windowBytes;
    private long windowMax;

    private String summary;
    private String debugLine = "Velox alloc/frame: measuring...";
    private long reports;

    /**
     * @param allocatedBytes the measured thread's total allocated bytes so far, or a negative value if unknown
     * @param nanoTime a monotonic clock in nanoseconds
     * @param reportIntervalSeconds how often a summary is made and logged (at least 1)
     * @param log where the summaries go
     */
    public AllocationMeter(LongSupplier allocatedBytes, LongSupplier nanoTime, int reportIntervalSeconds, Consumer<String> log) {
        this.allocatedBytes = allocatedBytes;
        this.nanoTime = nanoTime;
        this.reportIntervalNanos = Math.max(1, reportIntervalSeconds) * 1_000_000_000L;
        this.log = log;
    }

    /**
     * A meter for the thread that calls {@link #beginFrame()}, read through HotSpot's per-thread allocation counter, or
     * {@code null} (after logging why) when this JVM can't count allocations per thread.
     */
    public static AllocationMeter createForCallingThread(int reportIntervalSeconds) {
        Consumer<String> log = LogManager.getLogger("Velox")::info;
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();

        if (!(threads instanceof com.sun.management.ThreadMXBean bean) || !bean.isThreadAllocatedMemorySupported()) {
            log.accept("Velox allocMeter: this JVM can't count allocations per thread; the meter is off");
            return null;
        }

        try {
            if (!bean.isThreadAllocatedMemoryEnabled()) {
                bean.setThreadAllocatedMemoryEnabled(true);
            }
        } catch (RuntimeException e) {
            log.accept("Velox allocMeter: couldn't turn on per-thread allocation counting (" + e + "); the meter is off");
            return null;
        }

        // getThreadAllocatedBytes(long) rather than getCurrentThreadAllocatedBytes(), which needs Java 14
        @SuppressWarnings("deprecation")
        LongSupplier counter = () -> bean.getThreadAllocatedBytes(Thread.currentThread().getId());

        log.accept("Velox allocMeter: on; logging bytes allocated per frame on the render thread every "
                + Math.max(1, reportIntervalSeconds) + " s");
        return new AllocationMeter(counter, System::nanoTime, reportIntervalSeconds, log);
    }

    /** Ends the previous frame's sample and starts the next. */
    public void beginFrame() {
        long bytes = this.allocatedBytes.getAsLong();

        if (bytes < 0) {
            return;
        }

        long now = this.nanoTime.getAsLong();

        if (!this.started) {
            this.started = true;
            this.lastBytes = bytes;
            this.windowStartNanos = now;
            return;
        }

        long delta = Math.max(0, bytes - this.lastBytes);
        this.lastBytes = bytes;

        this.samples[this.samplePos] = delta;
        this.samplePos = (this.samplePos + 1) % MAX_SAMPLES;
        this.windowFrames++;
        this.windowBytes += delta;
        this.windowMax = Math.max(this.windowMax, delta);

        if (now - this.windowStartNanos >= this.reportIntervalNanos) {
            this.report(now);
        }
    }

    private void report(long now) {
        int count = (int) Math.min(this.windowFrames, MAX_SAMPLES);
        // The window's most recent frames are the `count` entries before samplePos (the ring may have wrapped)
        for (int i = 0; i < count; i++) {
            this.sorted[i] = this.samples[Math.floorMod(this.samplePos - 1 - i, MAX_SAMPLES)];
        }
        Arrays.sort(this.sorted, 0, count);

        long median = this.sorted[(count - 1) / 2];
        long p99 = this.sorted[percentileIndex(count, 0.99)];
        double seconds = (now - this.windowStartNanos) / 1e9;
        double mean = (double) this.windowBytes / this.windowFrames;

        this.summary = String.format(Locale.ROOT, "mean %s, median %s, p99 %s, max %s per frame (%d frames, %.1f s)",
                formatBytes(mean), formatBytes(median), formatBytes(p99), formatBytes(this.windowMax), this.windowFrames, seconds);
        this.debugLine = "Velox alloc/frame: " + formatBytes(mean) + " avg, " + formatBytes(p99) + " p99";
        this.reports++;
        this.log.accept("Velox allocMeter: render thread, " + this.summary);

        this.windowStartNanos = now;
        this.windowFrames = 0;
        this.windowBytes = 0;
        this.windowMax = 0;
    }

    static int percentileIndex(int count, double fraction) {
        int index = (int) Math.ceil(fraction * count) - 1;
        return Math.max(0, Math.min(count - 1, index));
    }

    static String formatBytes(double bytes) {
        if (bytes < 1024) {
            return String.format(Locale.ROOT, "%.0f B", bytes);
        } else if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024);
        } else {
            return String.format(Locale.ROOT, "%.2f MB", bytes / (1024 * 1024));
        }
    }

    /** The last summary, or {@code null} before the first report interval has passed. */
    public String getSummary() {
        return this.summary;
    }

    /** How many summaries were made so far. */
    public long getReportCount() {
        return this.reports;
    }

    /** A short line for F3, from the last summary (built once per report, not per call). */
    public String debugLine() {
        return this.debugLine;
    }
}
