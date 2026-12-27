package org.taumc.velox.fullscreen;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;

import java.util.List;
import java.util.function.Supplier;

/**
 * State for the vignette ring ({@code -Dvelox.vignetteRing}): the mask of the current vignette texture, rebuilt after a
 * resource reload, and what happened to the last vignette. The front end reads the texture and draws the rectangles.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Render thread only.
 */
public final class VeloxVignette {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** What to do with one vignette draw. */
    public enum Action {
        /** Draw the game's quad as it is. */
        FULL,
        /** Draw nothing: the colour rounds to no change. */
        SKIP,
        /** Draw {@link #rects} instead of the quad. */
        RING
    }

    private static int generation;
    private static int maskGeneration = -1;
    private static @Nullable VignetteMask mask;
    private static boolean failed;
    private static long skipped;
    private static long ring;
    private static long full;
    private static float lastFraction = 1;

    private VeloxVignette() {
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.VIGNETTE_RING;
    }

    /** Resources were reloaded: the vignette texture may have changed. */
    public static void invalidate() {
        generation++;
    }

    /** Changes with every resource reload. */
    public static int generation() {
        return generation;
    }

    /**
     * @param maxColor largest RGB component of the colour the game set for the vignette
     * @param texture  reads the bound vignette texture, only called after a reload (null if it can't be read)
     */
    public static Action decide(float maxColor, Supplier<@Nullable VignetteMask> texture) {
        if (VignetteMask.invisible(maxColor)) {
            skipped++;
            return Action.SKIP;
        }

        if (maskGeneration != generation) {
            maskGeneration = generation;

            try {
                mask = texture.get();
            } catch (RuntimeException e) {
                mask = null;

                if (!failed) {
                    failed = true;
                    LOGGER.warn("Velox: could not read the vignette texture; it is drawn whole", e);
                }
            }
        }

        VignetteMask m = mask;

        if (m == null || m.drawnFraction(maxColor) > 0.97f) {
            full++;
            lastFraction = 1;
            return Action.FULL;
        }

        ring++;
        lastFraction = m.drawnFraction(maxColor);
        return Action.RING;
    }

    /** The rectangles for {@link Action#RING}, as u0, v0, u1, v1 groups in texture space. */
    public static float[] rects(float maxColor) {
        VignetteMask m = mask;
        return m == null ? new float[]{0, 0, 1, 1} : m.rects(maxColor);
    }

    public static void appendDebugLines(List<String> lines) {
        if (!enabled()) {
            return;
        }

        lines.add(String.format("Vignette: %d skipped, %d as ring (last %.0f%% of the screen), %d whole", skipped, ring,
                lastFraction * 100, full));
    }
}
