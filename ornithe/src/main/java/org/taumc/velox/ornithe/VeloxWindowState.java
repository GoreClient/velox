package org.taumc.velox.ornithe;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: window state for the frame scheduler, read through LWJGL 2's
// Display API (Pylon provides it on 1.8.9). Each call that the backend lacks is turned off after one failure.
// 2026-12-18: pumpMessages() and fullscreen() for the DXGI present experiment.

//? if >=1.8 {
/*import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

public final class VeloxWindowState {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final long REFRESH_CHECK_INTERVAL_NANOS = 5_000_000_000L;

    private static boolean focusBroken;
    private static boolean visibleBroken;
    private static boolean sizeBroken;
    private static boolean pollBroken;
    private static boolean refreshBroken;
    private static int refreshRate;
    private static long lastRefreshCheck;

    private VeloxWindowState() {
    }

    public static boolean focused() {
        if (focusBroken) {
            return true;
        }

        try {
            return Display.isActive();
        } catch (RuntimeException | LinkageError e) {
            focusBroken = true;
            LOGGER.warn("Velox: Display.isActive unavailable; the unfocused cap is off", e);
            return true;
        }
    }

    public static boolean minimised() {
        if (!visibleBroken) {
            try {
                if (!Display.isVisible()) {
                    return true;
                }
            } catch (RuntimeException | LinkageError e) {
                visibleBroken = true;
            }
        }

        if (!sizeBroken) {
            try {
                // A minimised window has a zero-size client area on Windows (and a zero framebuffer under GLFW).
                return Display.getWidth() <= 0 || Display.getHeight() <= 0;
            } catch (RuntimeException | LinkageError e) {
                sizeBroken = true;
            }
        }

        return false;
    }

    // The desktop's refresh rate in Hz (0 when unknown), re-read every 5 seconds.
    public static int refreshRate() {
        if (refreshBroken) {
            return 0;
        }

        long now = System.nanoTime();

        if (lastRefreshCheck == 0 || now - lastRefreshCheck >= REFRESH_CHECK_INTERVAL_NANOS) {
            lastRefreshCheck = now;

            try {
                DisplayMode mode = Display.getDesktopDisplayMode();
                refreshRate = mode != null ? Math.max(0, mode.getFrequency()) : 0;
            } catch (RuntimeException | LinkageError e) {
                refreshBroken = true;
                refreshRate = 0;
            }
        }

        return refreshRate;
    }

    // Pumps window messages so input that arrived during a wait is seen by the next frame.
    public static void pollInput() {
        pumpMessages();
    }

    // Display.processMessages(); false (for good) when this backend lacks it. Velox 2026-12-18: returns the result,
    // for the DXGI present experiment.
    public static boolean pumpMessages() {
        if (pollBroken) {
            return false;
        }

        try {
            Display.processMessages();
            return true;
        } catch (RuntimeException | LinkageError e) {
            pollBroken = true;
            LOGGER.warn("Velox: Display.processMessages unavailable; input is polled only at the swap", e);
            return false;
        }
    }

    // Display.isFullscreen(); true when unknown, so nothing is resized on a guess. Velox 2026-12-18.
    public static boolean fullscreen() {
        try {
            return Display.isFullscreen();
        } catch (RuntimeException | LinkageError e) {
            return true;
        }
    }
}
*///?}
