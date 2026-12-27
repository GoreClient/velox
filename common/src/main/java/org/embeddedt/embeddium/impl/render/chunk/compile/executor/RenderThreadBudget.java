package org.embeddedt.embeddium.impl.render.chunk.compile.executor;

/**
 * How much chunk building the render thread may do in one frame when there are no worker threads (Minecraft 1.7.10
 * and older). Without a limit every queued job ran in the same frame, which made long frames while terrain loads, and
 * the small fixed queue made loading slow at low frame rates. {@code -Dvelox.renderThreadBudget=false} restores that.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24.</p>
 */
final class RenderThreadBudget {
    static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("velox.renderThreadBudget"));

    /** Jobs that may wait. Small, so the queue follows the camera. */
    static final int QUEUE_DEPTH = 8;

    /** Most jobs in the queue once sorts are added. */
    static final int QUEUE_LIMIT = 24;

    private static final double SHARE = 0.2;
    private static final long MIN_NANOS = 500_000L, MAX_NANOS = 4_000_000L;

    private RenderThreadBudget() {
    }

    /** A fifth of the average frame, between 0.5 and 4 ms. */
    static long nanos(double averageFrameNanos) {
        long share = (long) (averageFrameNanos * SHARE);
        return Math.max(MIN_NANOS, Math.min(MAX_NANOS, share));
    }

    static int sorts(long wanted, int minimum, int queued) {
        return (int) Math.max(0, Math.min(Math.max(minimum, wanted), QUEUE_LIMIT - queued));
    }
}
