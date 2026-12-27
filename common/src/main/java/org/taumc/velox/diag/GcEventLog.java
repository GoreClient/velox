package org.taumc.velox.diag;

import java.util.Locale;

/**
 * The last few garbage collections, summarised over a recent window for the F3 screen. Thread-safe: GC notifications
 * arrive on a JVM service thread while F3 reads on the render thread. Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-17.
 */
public final class GcEventLog {
    /** One collection; {@code concurrent} ones (ZGC/Shenandoah cycles, G1's concurrent phase) don't stop the game. */
    public record Event(long atNanos, String collector, boolean concurrent, long durationMillis) {
    }

    public record Summary(int pauses, long pauseTotalMillis, long pauseMaxMillis, int concurrentCycles) {
        public String describe(long windowSeconds) {
            return String.format(Locale.ROOT, "GC (last %ds): %d pauses, max %d ms, total %d ms; %d concurrent cycles",
                    windowSeconds, this.pauses, this.pauseMaxMillis, this.pauseTotalMillis, this.concurrentCycles);
        }
    }

    private final Event[] ring;
    private int next;
    private int size;

    public GcEventLog(int capacity) {
        this.ring = new Event[Math.max(1, capacity)];
    }

    public synchronized void add(Event event) {
        this.ring[this.next] = event;
        this.next = (this.next + 1) % this.ring.length;
        this.size = Math.min(this.size + 1, this.ring.length);
    }

    /** Collections that ended within {@code windowNanos} before {@code now}. */
    public synchronized Summary summarise(long now, long windowNanos) {
        int pauses = 0, concurrent = 0;
        long total = 0, max = 0;

        for (int i = 0; i < this.size; i++) {
            Event e = this.ring[i];

            if (now - e.atNanos() > windowNanos) {
                continue;
            }

            if (e.concurrent()) {
                concurrent++;
            } else {
                pauses++;
                total += e.durationMillis();
                max = Math.max(max, e.durationMillis());
            }
        }

        return new Summary(pauses, total, max, concurrent);
    }

    /**
     * Whether a collector's notifications describe concurrent work rather than a stop-the-world pause. ZGC and
     * Shenandoah report "... Cycles" beans next to "... Pauses" beans; G1 has "G1 Concurrent GC" (JDK 20+).
     */
    public static boolean isConcurrent(String collectorName) {
        return collectorName.contains("Cycles") || collectorName.contains("Concurrent");
    }
}
