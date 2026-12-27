package org.taumc.velox.timing;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Per-frame CPU and GPU timings with a bound classifier (plan B7), behind {@code -Dvelox.timings=true}. When off, every
 * entry point returns at once on a constant, so the JIT removes the calls. Render thread only.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Frame boundaries come from the front end ({@link #beginFrame()}, {@link #beginSwap()}, {@link #endSwap()}). If the
 * front end never calls them, the terrain setup call is used as an approximate boundary instead, so the terrain pass
 * timings still work.</p>
 */
public final class VeloxTimings {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public static final boolean ENABLED = VeloxPlatformTuning.TIMINGS;

    private static final int MAX_LABELS = 32;
    private static final int MAX_OPEN = 16;
    private static final long PUBLISH_INTERVAL_NANOS = 1_000_000_000L;
    /** The plan's ring: frames in flight + 1. */
    private static final int GPU_DEPTH = 5;

    private static final Reference2IntOpenHashMap<Object> LABEL_IDS = new Reference2IntOpenHashMap<>();
    private static final String[] LABEL_NAMES = new String[MAX_LABELS];
    private static int labelCount;

    private static final WindowStat FRAME = new WindowStat();
    private static final WindowStat CPU = new WindowStat();
    private static final WindowStat SWAP = new WindowStat();
    private static final WindowStat WAIT = new WindowStat();
    private static final WindowStat FENCE = new WindowStat();
    private static final WindowStat GPU_FRAME = new WindowStat();
    private static final WindowStat[] GPU_SPAN = new WindowStat[MAX_LABELS];
    private static final WindowStat[] CPU_SPAN = new WindowStat[MAX_LABELS];

    private static final long[] OPEN_START = new long[MAX_OPEN];
    private static final int[] OPEN_LABEL = new int[MAX_OPEN];
    private static final int[] OPEN_GPU = new int[MAX_OPEN];
    private static int openCount;

    private static @Nullable GpuTimeline gpu;
    private static boolean gpuInitTried;
    private static boolean frontEndFrames;
    private static boolean inFrame;
    private static long frameStart;
    private static long swapBegin;
    private static long lastPublish;
    private static volatile @Nullable Snapshot published;

    static {
        LABEL_IDS.defaultReturnValue(-1);

        for (int i = 0; i < MAX_LABELS; i++) {
            GPU_SPAN[i] = new WindowStat();
            CPU_SPAN[i] = new WindowStat();
        }
    }

    /** Terrain setup: graph updates, chunk uploads and the visibility search on the render thread. */
    public static final int TERRAIN_SETUP = label(VeloxTimings.class, "setup");

    private VeloxTimings() {
    }

    /** One second's averages, in milliseconds (NaN when not measured). */
    public record Snapshot(double frameMs, double frameMaxMs, double cpuMs, double swapMs, double waitMs, double fenceMs,
                           double gpuMs, BoundClassifier.Bound bound, List<Span> gpuSpans, List<Span> cpuSpans,
                           boolean frontEndHooked, long gpuDroppedFrames, double gpuOutsideSpansMs) {
        public record Span(String name, double avgMs, double maxMs) {
        }
    }

    // ===================== LABELS =====================

    /** A small id for a span label, keyed by identity (no hashing of strings per frame). -1 once the table is full. */
    public static int label(Object key, String name) {
        int id = LABEL_IDS.getInt(key);

        if (id < 0 && labelCount < MAX_LABELS) {
            id = labelCount++;
            LABEL_NAMES[id] = name;
            LABEL_IDS.put(key, id);
        }

        return id;
    }

    // ===================== FRAME BOUNDARIES (front end) =====================

    /** Start of a game-loop iteration, before any waiting or ticking. */
    public static void beginFrame() {
        if (!ENABLED) {
            return;
        }

        frontEndFrames = true;
        startFrame(System.nanoTime());
    }

    /** Just before the buffer swap: closes the CPU part of the frame and the GPU frame. */
    public static void beginSwap() {
        if (!ENABLED || !inFrame) {
            return;
        }

        swapBegin = System.nanoTime();
        CPU.add(swapBegin - frameStart);

        if (gpu != null) {
            gpu.endFrame();
        }
    }

    public static void endSwap() {
        if (!ENABLED || swapBegin == 0) {
            return;
        }

        SWAP.add(System.nanoTime() - swapBegin);
        swapBegin = 0;
    }

    public static void recordLimiterWait(long nanos) {
        if (ENABLED) {
            WAIT.add(nanos);
        }
    }

    public static void recordFenceWait(long nanos) {
        if (ENABLED) {
            FENCE.add(nanos);
        }
    }

    /** Called by the terrain setup; only acts as a frame boundary when the front end provides none. */
    public static void terrainFrameBoundary() {
        if (!ENABLED || frontEndFrames) {
            return;
        }

        if (inFrame && gpu != null) {
            gpu.endFrame();
        }

        startFrame(System.nanoTime());
    }

    private static void startFrame(long now) {
        if (inFrame) {
            FRAME.add(now - frameStart);
        }

        if (now - lastPublish >= PUBLISH_INTERVAL_NANOS) {
            publish();
            lastPublish = now;
        }

        frameStart = now;
        inFrame = true;
        openCount = 0;
        FramePasses.beginFrame();

        initGpu();

        if (gpu != null) {
            gpu.beginFrame();
        }
    }

    private static void initGpu() {
        if (gpuInitTried) {
            return;
        }

        gpuInitTried = true;

        try {
            if (VeloxNatives.INSTANCE.hasTimestampQueries()) {
                gpu = new GpuTimeline(new GlBackend(), new GpuTimeline.Listener() {
                    @Override
                    public void onGpuFrame(long nanos) {
                        GPU_FRAME.add(nanos);
                    }

                    @Override
                    public void onGpuSpan(int label, long nanos) {
                        GPU_SPAN[label].add(nanos);
                    }
                }, GPU_DEPTH);
            } else {
                LOGGER.info("Velox timings: no GL_TIMESTAMP queries on this context, so only CPU times are shown");
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox timings: GPU timer setup failed; only CPU times are shown", e);
            gpu = null;
        }
    }

    // ===================== SPANS =====================

    /** Starts a CPU (and, where supported, GPU) span. @return a token for {@link #end}, or -1 */
    public static int begin(int label) {
        if (!ENABLED || !inFrame || label < 0 || openCount == MAX_OPEN) {
            return -1;
        }

        int token = openCount++;
        OPEN_LABEL[token] = label;
        OPEN_GPU[token] = gpu != null ? gpu.beginSpan(label) : -1;
        OPEN_START[token] = System.nanoTime();

        return token;
    }

    /** {@link #begin(int)} for a label keyed by an object (such as a terrain render pass); no lookup when off. */
    public static int begin(Object key, String name) {
        if (!ENABLED || !inFrame) {
            return -1;
        }

        return begin(label(key, name));
    }

    public static void end(int token) {
        if (!ENABLED || token < 0 || token >= openCount) {
            return;
        }

        CPU_SPAN[OPEN_LABEL[token]].add(System.nanoTime() - OPEN_START[token]);

        if (gpu != null) {
            gpu.endSpan(OPEN_GPU[token]);
        }

        if (token == openCount - 1) {
            openCount--;
        }
    }

    // ===================== PUBLISHING =====================

    private static void publish() {
        FRAME.publish();
        CPU.publish();
        SWAP.publish();
        WAIT.publish();
        FENCE.publish();
        GPU_FRAME.publish();

        List<Snapshot.Span> gpuSpans = new ArrayList<>();
        List<Snapshot.Span> cpuSpans = new ArrayList<>();
        double gpuInSpans = 0;

        for (int i = 0; i < labelCount; i++) {
            GPU_SPAN[i].publish();
            CPU_SPAN[i].publish();

            if (GPU_SPAN[i].count() > 0) {
                gpuSpans.add(new Snapshot.Span(LABEL_NAMES[i], GPU_SPAN[i].avgMillis(), GPU_SPAN[i].maxMillis()));
                gpuInSpans += perFrame(GPU_SPAN[i], GPU_FRAME);
            }

            if (CPU_SPAN[i].count() > 0) {
                cpuSpans.add(new Snapshot.Span(LABEL_NAMES[i], CPU_SPAN[i].avgMillis(), CPU_SPAN[i].maxMillis()));
            }
        }

        double frameMs = FRAME.avgMillis();
        // Waits that happened on only some frames count as their share of every frame.
        double waitMs = perFrame(WAIT, FRAME);
        double fenceMs = perFrame(FENCE, FRAME);
        double swapMs = SWAP.avgMillis();
        double gpuMs = GPU_FRAME.avgMillis();

        published = new Snapshot(frameMs, FRAME.maxMillis(), CPU.avgMillis(), swapMs, waitMs, fenceMs, gpuMs,
                BoundClassifier.classify(frameMs, waitMs, swapMs, fenceMs, gpuMs), List.copyOf(gpuSpans),
                List.copyOf(cpuSpans), frontEndFrames, gpu != null ? gpu.droppedFrames() : 0,
                outsideSpans(gpuMs, gpuInSpans));
    }

    /**
     * GPU frame time not inside any span: work no hook covers (block outlines, world border, entity outlines...) plus,
     * when the CPU is the limit, the GPU's idle gaps between commands. Spans don't nest across passes, so their
     * per-frame sum doesn't count anything twice. NaN when there is no GPU figure.
     */
    static double outsideSpans(double gpuFrameMs, double inSpansMs) {
        if (Double.isNaN(gpuFrameMs) || Double.isNaN(inSpansMs)) {
            return Double.NaN;
        }

        return Math.max(0, gpuFrameMs - inSpansMs);
    }

    private static double perFrame(WindowStat stat, WindowStat frames) {
        if (stat.count() == 0 || frames.count() == 0) {
            return Double.NaN;
        }

        return stat.avgMillis() * stat.count() / frames.count();
    }

    /** The last second's numbers, or null before the first second has passed (or when timings are off). */
    public static @Nullable Snapshot snapshot() {
        return published;
    }

    public static void appendDebugLines(List<String> lines) {
        Snapshot s = published;

        if (!ENABLED || s == null) {
            return;
        }

        double fps = s.frameMs() > 0 ? 1000.0 / s.frameMs() : 0;
        lines.add(String.format(Locale.ROOT, "Frame %s ms (%.0f FPS, max %s)%s", ms(s.frameMs()), fps, ms(s.frameMaxMs()),
                s.frontEndHooked() ? "" : " [terrain-to-terrain]"));

        if (s.frontEndHooked()) {
            lines.add(String.format(Locale.ROOT, "CPU %s | swap %s | fence %s | cap wait %s ms",
                    ms(s.cpuMs()), ms(s.swapMs()), ms(s.fenceMs()), ms(s.waitMs())));
        }

        lines.add(String.format(Locale.ROOT, "GPU frame %s ms | outside spans %s | bound: %s", ms(s.gpuMs()),
                ms(s.gpuOutsideSpansMs()), s.bound().displayName()));
        addSpans(lines, "GPU", s.gpuSpans());
        addSpans(lines, "CPU", s.cpuSpans());
    }

    private static void addSpans(List<String> lines, String prefix, List<Snapshot.Span> spans) {
        if (spans.isEmpty()) {
            return;
        }

        StringBuilder sb = new StringBuilder(prefix).append(':');

        for (Snapshot.Span span : spans) {
            if (sb.length() > 60) {
                lines.add(sb.toString());
                sb = new StringBuilder(prefix).append(':');
            }

            sb.append(' ').append(span.name()).append(' ').append(ms(span.avgMs()));
        }

        lines.add(sb.append(" ms").toString());
    }

    private static String ms(double v) {
        return Double.isNaN(v) ? "-" : String.format(Locale.ROOT, "%.2f", v);
    }

    private static final class GlBackend implements GpuTimeline.Backend {
        @Override
        public int create() {
            return LWJGL.glGenQueries();
        }

        @Override
        public void delete(int id) {
            LWJGL.glDeleteQueries(id);
        }

        @Override
        public void timestamp(int id) {
            VeloxNatives.INSTANCE.queryTimestamp(id);
        }

        @Override
        public boolean available(int id) {
            return VeloxNatives.INSTANCE.isQueryResultAvailable(id);
        }

        @Override
        public long result(int id) {
            return VeloxNatives.INSTANCE.getQueryResult64(id);
        }
    }
}
