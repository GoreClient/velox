package org.taumc.velox.frame;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.celeritas.lwjgl.GLExtension;
import org.taumc.velox.VeloxPlatformTuning;

import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * The game's one {@link FrameArena} and one {@link StateTracker}, for the renderers outside terrain (particles,
 * entities, HUD; helper F's, later), with {@code -Dvelox.frameArena=true}. Off by default and untested on a GPU. Nothing
 * is allocated until a renderer first asks for the arena; until then the frame hooks do nothing. Render thread only.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class FrameArenas {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final long MAX_SEGMENT_BYTES = 64L << 20;

    private static FrameArena arena;
    private static boolean failed;
    private static final StateTracker TRACKER = new StateTracker();
    private static final StateBlocks STATE_BLOCKS = new StateBlocks();

    private FrameArenas() {
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.FRAME_ARENA;
    }

    /**
     * The arena, made on first use (with the GL context current, outside Celeritas's managed code) and already in a
     * frame. Null when off or when it could not be made: draw the old way.
     *
     * @param framesInFlight the frames-in-flight limit in force (0 when the driver decides), for the segment count
     */
    public static FrameArena get(int framesInFlight) {
        if (arena != null || failed || !enabled()) {
            return arena;
        }

        failed = true; // until it works

        try {
            ArenaTier tier = ArenaTier.select(
                    LWJGL.isOpenGLVersionSupported(4, 4) || LWJGL.isExtensionSupported(GLExtension.ARB_buffer_storage),
                    LWJGL.isOpenGLVersionSupported(3, 0) || LWJGL.isExtensionSupported(GLExtension.ARB_map_buffer_range),
                    LWJGL.isOpenGLVersionSupported(3, 2) || LWJGL.isExtensionSupported(GLExtension.ARB_sync),
                    LWJGL.isOpenGLVersionSupported(3, 1) || LWJGL.isExtensionSupported(GLExtension.ARB_copy_buffer),
                    VeloxPlatformTuning.FRAME_ARENA_TIER);
            int segments = segmentsFor(framesInFlight);
            long segmentBytes = (long) VeloxPlatformTuning.FRAME_ARENA_SEGMENT_MIB << 20;
            FrameArena made = FrameArena.create(new GlArenaGpu(tier), tier, segments, segmentBytes, MAX_SEGMENT_BYTES);

            if (made == null) {
                LOGGER.warn("Velox: -Dvelox.frameArena: could not create the {} buffer; drawing the old way", tier.label());
                return null;
            }

            made.beginFrame();
            arena = made;
            failed = false;
            LOGGER.info("Velox: frame arena on: {}", made.describe());
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox: -Dvelox.frameArena: set-up failed; drawing the old way", e);
        }

        return arena;
    }

    /** Segments per arena: the frames-in-flight limit + 2 (plan), at least 3 + 2 when the driver decides. */
    static int segmentsFor(int framesInFlight) {
        return Math.max(3, framesInFlight) + 2;
    }

    /** The one tracker every flush goes through. */
    public static StateTracker tracker() {
        return TRACKER;
    }

    public static StateBlocks stateBlocks() {
        return STATE_BLOCKS;
    }

    /** Top of the game loop (from the frame scheduler). */
    public static void beginFrame() {
        FrameArena a = arena;

        if (a != null) {
            a.beginFrame();
        }
    }

    /** Before the swap (from the frame scheduler): commit and fence. */
    public static void endFrame() {
        FrameArena a = arena;

        if (a != null) {
            a.endFrame();
            TRACKER.endFrame();
        }
    }

    public static void appendDebugLines(List<String> lines) {
        if (!enabled()) {
            return;
        }

        FrameArena a = arena;

        if (a != null) {
            lines.add("Frame arena: " + a.describe());
            lines.add("Frame packets: " + TRACKER.describe());
        } else {
            lines.add(failed ? "Frame arena: unavailable (see log)" : "Frame arena: on, not used yet");
        }
    }
}
