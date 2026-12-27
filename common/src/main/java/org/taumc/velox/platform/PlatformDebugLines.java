package org.taumc.velox.platform;

import org.taumc.velox.diag.GcTelemetry;
import org.taumc.velox.pacing.VeloxFrameScheduler;
import org.taumc.velox.timing.VeloxTimings;

import java.util.ArrayList;
import java.util.List;

/**
 * Every F3 line from Velox's platform code (driver, timings, frame pacing, GC), gathered in one place so the upstream
 * debug-string code needs a single hook. Velox, 2026-12-17.
 */
public final class PlatformDebugLines {
    private PlatformDebugLines() {
    }

    public static List<String> lines() {
        List<String> lines = new ArrayList<>();

        try {
            VeloxPlatform.appendDebugLines(lines);
            VeloxTimings.appendDebugLines(lines);
            VeloxFrameScheduler.appendDebugLines(lines);
            WindowsTuning.appendDebugLines(lines);
            WindowTuning.appendDebugLines(lines);
            NoErrorContext.appendDebugLines(lines);
            GpuPreference.appendDebugLines(lines);
            NvidiaProfile.appendDebugLines(lines);
            DxgiPresent.appendDebugLines(lines);
            org.taumc.velox.frame.FrameArenas.appendDebugLines(lines);
            GcTelemetry.appendDebugLines(lines);
            org.taumc.velox.startup.VeloxShaderStartup.appendDebugLines(lines);
            org.taumc.velox.startup.VeloxAtlasCache.appendDebugLines(lines);
            org.taumc.velox.fullscreen.DirectRendering.appendDebugLines(lines);
            org.taumc.velox.fullscreen.VeloxVignette.appendDebugLines(lines);
            org.taumc.velox.fullscreen.SkyLast.appendDebugLines(lines);
            org.taumc.velox.render.RenderScale.appendDebugLines(lines);
        } catch (RuntimeException e) {
            // F3 must never break the frame.
            lines.add("Velox: debug info failed (" + e.getClass().getSimpleName() + ")");
        }

        return lines;
    }
}
