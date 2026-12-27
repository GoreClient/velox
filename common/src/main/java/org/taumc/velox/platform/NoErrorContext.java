package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.List;

/**
 * The opt-in {@code KHR_no_error} context ({@code -Dvelox.noErrorContext=true}, round 3 item 6). The front end wraps
 * the window's creation: {@link #beforeCreate()} sets GLFW's {@code GLFW_CONTEXT_NO_ERROR} hint, {@link #afterCreate()}
 * clears it again, and if creation fails with the hint (a driver that refuses it together with a debug or robust
 * context) {@link #createFailed} clears it and the front end retries once without. The first frame then reads the
 * context flags to say whether the driver granted it.
 *
 * <p>What it buys: the driver skips its error checks on every GL call, and vanilla's per-frame {@code glGetError}
 * checks become cheap. What it costs: a GL error is undefined behaviour instead of a reported error (a crash or
 * garbage instead of a log line). Never on macOS (Apple's GL has no such context) and never together with
 * {@code -Dceleritas.enableGLDebug=true}, which needs errors reported.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18. Render (main) thread only.</p>
 */
public final class NoErrorContext {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static boolean requested;
    private static boolean retried;
    private static String state;

    private NoErrorContext() {
    }

    /** Whether to ask: the switch is on, not macOS, and GL debug output is off. */
    static boolean shouldRequest(boolean enabled, HostOs os, boolean glDebug) {
        return enabled && os != HostOs.MACOS && !glDebug;
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.NO_ERROR_CONTEXT;
    }

    /** Just before the window is created. @return whether the hint was set (so a failure may be retried without it) */
    public static boolean beforeCreate() {
        if (!VeloxPlatformTuning.NO_ERROR_CONTEXT) {
            return false;
        }

        if (!shouldRequest(true, HostOs.current(), Boolean.getBoolean("celeritas.enableGLDebug"))) {
            state = HostOs.current() == HostOs.MACOS ? "not on macOS" : "off with GL debug";
            LOGGER.info("Velox: no-error context not requested ({})", state);
            return false;
        }

        try {
            if (VeloxNatives.INSTANCE.hintNoErrorContext(true) == 1) {
                requested = true;
                state = "requested";
                LOGGER.info("Velox: requesting a KHR_no_error context (-Dvelox.noErrorContext=true): GL errors become "
                        + "undefined behaviour");
                return true;
            }

            state = "unavailable (no supported SDL or GLFW hint)";
            LOGGER.info("Velox: no-error context {}", state);
        } catch (RuntimeException | LinkageError e) {
            state = "failed to request";
            LOGGER.warn("Velox: couldn't request a no-error context", e);
        }

        return false;
    }

    /** Window creation threw with the hint set: clear it so the retry (and vanilla's own fallback) asks for none. */
    public static void createFailed(Throwable error) {
        retried = true;
        requested = false;
        state = "refused, made a normal context";
        LOGGER.warn("Velox: window creation failed with the no-error hint; retrying without it", error);
        clearHint();
    }

    /** After creation, success or not: the hint must not leak into any later window. */
    public static void afterCreate() {
        if (requested || retried) {
            clearHint();
        }
    }

    private static void clearHint() {
        try {
            VeloxNatives.INSTANCE.hintNoErrorContext(false);
        } catch (RuntimeException | LinkageError e) {
            // The hint only matters for a later window, which 1.8.9 never makes.
        }
    }

    /** First frame: reads whether the driver gave a no-error context. */
    public static void checkGranted() {
        if (!requested) {
            return;
        }

        requested = false;

        try {
            int granted = VeloxNatives.INSTANCE.isNoErrorContext();
            state = granted == 1 ? "on" : granted == 0 ? "not granted by the driver" : "requested (can't tell, GL < 3.0)";
        } catch (RuntimeException | LinkageError e) {
            state = "requested (check failed)";
        }

        LOGGER.info("Velox: no-error context {}", state);
    }

    public static void appendDebugLines(List<String> lines) {
        if (state != null) {
            lines.add("No-error context: " + state);
        }
    }
}
