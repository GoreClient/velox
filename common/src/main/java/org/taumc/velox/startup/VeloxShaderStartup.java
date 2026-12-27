package org.taumc.velox.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkFogMode;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.ArrayList;
import java.util.List;

/**
 * Glue for the terrain renderer's startup work (plan B9): which of precompiling, warm-up draws and the program binary
 * cache are on, the fog variants to precompile, and an F3 line. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class VeloxShaderStartup {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** Programs go through {@link PendingProgram} (deferred compile, optional binary cache) instead of upstream's path. */
    public static final boolean USES_PENDING_PROGRAMS = VeloxPlatformTuning.PRECOMPILE_SHADERS || VeloxPlatformTuning.PROGRAM_CACHE;

    public static final boolean PRECOMPILE = VeloxPlatformTuning.PRECOMPILE_SHADERS;

    public static final boolean WARMUP = VeloxPlatformTuning.PRECOMPILE_SHADERS && VeloxPlatformTuning.SHADER_WARMUP;

    /** Ticks are at most this often (a renderer calls once per pass; this keeps it to about once per frame). */
    public static final long TICK_INTERVAL_NANOS = 4_000_000L;

    private static boolean parallelTried;
    private static boolean parallel;
    private static int warmups;
    private static int warmupSkipped;
    private static ProgramPrecompiler<?, ?> lastPrecompiler;

    private VeloxShaderStartup() {
    }

    /** Turns on driver-side parallel compiling once (when precompiling and the switch allow). @return whether it is on */
    public static boolean parallelCompile() {
        if (!parallelTried) {
            parallelTried = true;

            if (PRECOMPILE && VeloxPlatformTuning.PARALLEL_SHADER_COMPILE) {
                try {
                    parallel = VeloxNatives.INSTANCE.enableParallelShaderCompile();
                } catch (RuntimeException | LinkageError e) {
                    LOGGER.warn("Velox: parallel shader compile setup failed", e);
                    parallel = false;
                }
            }

            LOGGER.info("Velox: precompiling terrain programs, {}", parallel
                    ? "driver compiles in parallel (KHR/ARB_parallel_shader_compile)"
                    : "one per frame (no parallel shader compile)");
        }

        return parallel;
    }

    /** A precompiler set up for this driver: all at once with parallel compile, else one per tick, finished 2 ticks on. */
    public static <K, P> ProgramPrecompiler<K, P> newPrecompiler(ProgramPrecompiler.Starter<K, P> starter) {
        boolean parallel = parallelCompile();
        ProgramPrecompiler<K, P> precompiler = new ProgramPrecompiler<>(starter, parallel ? Integer.MAX_VALUE : 1, parallel ? 0 : 2);
        lastPrecompiler = precompiler;
        return precompiler;
    }

    /**
     * The shader component lists to precompile: {@code current} with its fog mode replaced by each {@link ChunkFogMode}
     * (the current one first). Lists without a fog mode give only themselves.
     */
    public static List<List<ChunkShaderComponent.Factory<?>>> fogVariants(List<ChunkShaderComponent.Factory<?>> current) {
        List<List<ChunkShaderComponent.Factory<?>>> variants = new ArrayList<>();
        variants.add(current);

        int fogIndex = -1;

        for (int i = 0; i < current.size(); i++) {
            if (current.get(i) instanceof ChunkFogMode) {
                fogIndex = i;
                break;
            }
        }

        if (fogIndex < 0) {
            return variants;
        }

        for (ChunkFogMode mode : ChunkFogMode.values()) {
            if (mode == current.get(fogIndex)) {
                continue;
            }

            List<ChunkShaderComponent.Factory<?>> copy = new ArrayList<>(current);
            copy.set(fogIndex, mode);
            variants.add(copy);
        }

        return variants;
    }

    public static void countWarmup(boolean drawn) {
        if (drawn) {
            warmups++;
        } else {
            warmupSkipped++;
        }
    }

    public static void appendDebugLines(List<String> lines) {
        ProgramPrecompiler<?, ?> p = lastPrecompiler;
        ProgramBinaryCache cache = VeloxPlatformTuning.PROGRAM_CACHE ? ProgramBinaryCache.get() : null;

        if (p == null && cache == null) {
            return;
        }

        StringBuilder sb = new StringBuilder("Shaders: ");

        if (p != null) {
            sb.append(p.finishedCount()).append(" precompiled");

            if (p.queued() + p.inProgress() > 0) {
                sb.append(", ").append(p.queued() + p.inProgress()).append(" to go");
            }

            if (p.failedCount() > 0) {
                sb.append(", ").append(p.failedCount()).append(" failed");
            }

            if (WARMUP) {
                sb.append(", ").append(warmups).append(" warmed up");

                if (warmupSkipped > 0) {
                    sb.append(" (").append(warmupSkipped).append(" skipped)");
                }
            }

            if (cache != null) {
                sb.append("; ");
            }
        }

        if (cache != null) {
            sb.append(cache.describe());
        }

        lines.add(sb.toString());
    }
}
