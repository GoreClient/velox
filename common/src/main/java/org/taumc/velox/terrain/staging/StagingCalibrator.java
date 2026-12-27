package org.taumc.velox.terrain.staging;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.arena.staging.FallbackStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.GlDriverInfo;
import org.taumc.celeritas.lwjgl.GL32;
import org.taumc.celeritas.lwjgl.GL33;
import org.taumc.celeritas.lwjgl.GLExtension;
import org.taumc.velox.VeloxTerrainTuning;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the staging self-calibration ({@code -Dvelox.calibrateStaging}, off by
 * default). Once per driver (vendor, renderer and version strings), when the first world loads and the mapped ring
 * would be used, both upload paths stage the same synthetic load (16 uploads of 256 KB into a scratch arena, flushed
 * as one frame's uploads are) four times each, alternating. Each round's CPU time, GPU time ({@code GL_TIME_ELAPSED},
 * where timer queries exist), slowest call and GL errors are scored by {@link StagingCalibration}; the fallback is
 * chosen only if it wins by 10%. The answer is stored in {@code config/velox-staging-calibration.properties}, so a
 * driver update measures again; {@code -Dvelox.recalibrate=true} forces a new run, and setting
 * {@code -Dvelox.stagingPath} turns calibration off (the manual override wins). Any error, a run over 2 s or an
 * exception keeps upstream's choice, and that is stored too. Render thread only. Untested on a GPU.
 */
public final class StagingCalibrator {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    static final Path STORE = Paths.get("config", "velox-staging-calibration.properties");

    private static final int UPLOADS_PER_ROUND = 16;
    private static final int UPLOAD_BYTES = 256 * 1024;
    private static final int ROUNDS = 4;
    private static final long BUDGET_NANOS = 2_000_000_000L;

    // Decided once per session; later renderers (world reloads) reuse it
    private static StagingCalibration.Choice sessionChoice;

    private StagingCalibrator() {
    }

    /**
     * {@return whether the fallback should be used where the mapped ring would be} Runs or reads the calibration the
     * first time it is asked in a session, when {@code -Dvelox.calibrateStaging=true} and no manual staging path is set.
     */
    public static synchronized boolean prefersFallback(CommandList commandList) {
        if (!VeloxTerrainTuning.CALIBRATE_STAGING || System.getProperty("velox.stagingPath") != null) {
            return false;
        }

        if (sessionChoice == null) {
            sessionChoice = resolve(commandList);
        }

        return sessionChoice == StagingCalibration.Choice.FALLBACK;
    }

    private static StagingCalibration.Choice resolve(CommandList commandList) {
        GlDriverInfo info = GlDriverInfo.query();
        String key = StagingCalibration.key(info.getVendor(), info.getRenderer(), info.getVersion());

        if (!VeloxTerrainTuning.RECALIBRATE) {
            StagingCalibration.Choice stored = StagingCalibration.load(STORE, key);

            if (stored != null) {
                LOGGER.info("Velox: staging path from the stored calibration for this driver: {}", stored.name().toLowerCase());
                return stored;
            }
        }

        StagingCalibration.Choice choice;
        String note;

        try {
            Result result = measure(commandList);
            choice = result.choice;
            note = result.note;
        } catch (RuntimeException e) {
            LOGGER.warn("Velox: staging calibration failed; keeping upstream's staging path", e);
            choice = StagingCalibration.Choice.UPSTREAM;
            note = "exception " + e.getClass().getSimpleName();
        }

        LOGGER.info("Velox: staging calibration chose {} ({})", choice.name().toLowerCase(), note);

        try {
            StagingCalibration.save(STORE, key, choice, note);
        } catch (Exception e) {
            LOGGER.warn("Velox: could not store the staging calibration in {}", STORE, e);
        }

        return choice;
    }

    private record Result(StagingCalibration.Choice choice, String note) {
    }

    private static Result measure(CommandList commandList) {
        boolean gpuTimers = LWJGL.isOpenGLVersionSupported(3, 3) || LWJGL.isExtensionSupported(GLExtension.ARB_timer_query);

        while (LWJGL.glGetError() != 0) {
            // Clear errors left by others
        }

        ByteBuffer payload = LWJGL.memAlloc(UPLOAD_BYTES);
        GlMutableBuffer arena = commandList.createMutableBuffer();
        StagingBuffer[] candidates = new StagingBuffer[2];
        List<StagingCalibration.Sample> mapped = new ArrayList<>(), fallback = new ArrayList<>();
        long start = System.nanoTime();

        try {
            for (int i = 0; i < UPLOAD_BYTES; i++) {
                payload.put(i, (byte) (i * 31 + 7));
            }

            commandList.allocateStorage(arena, (long) UPLOADS_PER_ROUND * UPLOAD_BYTES, GlBufferUsage.STATIC_DRAW);
            candidates[0] = new MappedStagingBuffer(commandList);
            candidates[1] = new FallbackStagingBuffer(commandList);

            // One untimed round each: first-use costs (allocation, driver shader for copies) aren't what's compared
            for (StagingBuffer candidate : candidates) {
                round(commandList, candidate, payload, arena, false);
            }

            for (int r = 0; r < ROUNDS; r++) {
                // ABBA order, so neither candidate always runs right after the other
                boolean mappedFirst = (r & 1) == 0;

                for (int k = 0; k < 2; k++) {
                    int index = (k == 0) == mappedFirst ? 0 : 1;
                    StagingCalibration.Sample sample = round(commandList, candidates[index], payload, arena, gpuTimers);
                    (index == 0 ? mapped : fallback).add(sample);
                }

                if (System.nanoTime() - start > BUDGET_NANOS) {
                    return new Result(StagingCalibration.Choice.UPSTREAM, "timeout after " + (r + 1) + " rounds");
                }
            }
        } finally {
            for (StagingBuffer candidate : candidates) {
                if (candidate != null) {
                    candidate.delete(commandList);
                }
            }

            commandList.deleteBuffer(arena);
            LWJGL.memFree(payload);
        }

        double mappedScore = StagingCalibration.score(mapped);
        double fallbackScore = StagingCalibration.score(fallback);
        StagingCalibration.Choice choice = StagingCalibration.decide(mappedScore, fallbackScore);
        String note = String.format("mapped %.2f ms, fallback %.2f ms per 4 MB round%s, %d ms in all",
                mappedScore / 1e6, fallbackScore / 1e6, gpuTimers ? "" : " (CPU time only)", (System.nanoTime() - start) / 1_000_000);
        return new Result(choice, note);
    }

    private static StagingCalibration.Sample round(CommandList commandList, StagingBuffer candidate, ByteBuffer payload,
                                                   GlMutableBuffer arena, boolean gpuTimer) {
        int query = 0;

        if (gpuTimer) {
            query = LWJGL.glGenQueries();
            LWJGL.glBeginQuery(GL33.GL_TIME_ELAPSED, query);
        }

        long cpu = 0, worst = 0;

        for (int i = 0; i < UPLOADS_PER_ROUND; i++) {
            long t0 = System.nanoTime();
            candidate.enqueueCopy(commandList, payload.duplicate(), arena, (long) i * UPLOAD_BYTES);
            long dt = System.nanoTime() - t0;
            cpu += dt;
            worst = Math.max(worst, dt);
        }

        long t0 = System.nanoTime();
        candidate.flush(commandList);
        long dt = System.nanoTime() - t0;
        cpu += dt;
        worst = Math.max(worst, dt);

        long gpu = 0;

        if (gpuTimer) {
            LWJGL.glEndQuery(GL33.GL_TIME_ELAPSED);
            // Waits for the copies; acceptable while the world loads, and it keeps rounds from overlapping
            gpu = LWJGL.glGetQueryObjectui64(query, GL32.GL_QUERY_RESULT);
            LWJGL.glDeleteQueries(query);
        }

        t0 = System.nanoTime();
        candidate.flip();
        dt = System.nanoTime() - t0;
        cpu += dt;
        worst = Math.max(worst, dt);

        boolean error = LWJGL.glGetError() != 0;
        return new StagingCalibration.Sample(cpu, gpu, worst, error);
    }
}
