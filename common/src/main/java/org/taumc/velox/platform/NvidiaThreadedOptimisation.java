package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.celeritas.lwjgl.GL43;
import org.taumc.celeritas.lwjgl.GLExtension;
import org.taumc.velox.VeloxPlatformTuning;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * NVIDIA's driver profile forces "threaded optimisation" on for Minecraft, which causes stutter and crashes with
 * Sodium-lineage renderers (persistent mapping and fences become cross-thread syncs). Enabling
 * {@code GL_DEBUG_OUTPUT_SYNCHRONOUS} makes the driver drop its submission thread. Celeritas does this in its modern
 * front ends ({@code LateDriverScanner}); the 1.8.9 front end never did, so Velox does it from {@code :common} when
 * the render device is created. Velox, 2026-12-17.
 *
 * <p>The environment variable route ({@code __GL_THREADED_OPTIMIZATIONS=0} on Linux) has to be set by the launcher
 * before the game starts.</p>
 */
public final class NvidiaThreadedOptimisation {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public enum State {
        /** Not an NVIDIA proprietary driver. */
        NOT_APPLICABLE,
        /** Turned off with {@code -Dvelox.nvidiaThreadedOptWorkaround=false}. */
        DISABLED,
        /** The context has neither KHR_debug nor ARB_debug_output, so the switch doesn't exist. */
        UNSUPPORTED,
        APPLIED
    }

    private static State state = State.NOT_APPLICABLE;

    private NvidiaThreadedOptimisation() {
    }

    /** Pure decision, for tests. */
    static State decide(DriverProfile profile, boolean enabled, boolean hasDebugOutput) {
        if (profile.vendor() != GpuVendor.NVIDIA || profile.mesa()) {
            return State.NOT_APPLICABLE;
        }

        if (!enabled) {
            return State.DISABLED;
        }

        return hasDebugOutput ? State.APPLIED : State.UNSUPPORTED;
    }

    static void apply(DriverProfile profile, GlFeatures features) {
        boolean hasDebugOutput = features.atLeast(4, 3) || LWJGL.isExtensionSupported(GLExtension.KHR_debug)
                || LWJGL.isExtensionSupported(GLExtension.ARB_debug_output);

        state = decide(profile, VeloxPlatformTuning.NVIDIA_THREADED_OPT_WORKAROUND, hasDebugOutput);

        if (state == State.APPLIED) {
            LWJGL.glEnable(GL43.GL_DEBUG_OUTPUT_SYNCHRONOUS);
            LOGGER.info("Velox: enabled GL_DEBUG_OUTPUT_SYNCHRONOUS to turn off NVIDIA threaded optimisation "
                    + "(-Dvelox.nvidiaThreadedOptWorkaround=false to skip)");
        } else if (state == State.UNSUPPORTED) {
            LOGGER.warn("Velox: NVIDIA driver without KHR_debug/ARB_debug_output; can't turn off threaded optimisation "
                    + "from the game. Turn it off in the NVIDIA control panel if you see stutter.");
        }
    }

    public static State state() {
        return state;
    }
}
