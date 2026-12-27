package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.List;

/**
 * Raw mouse motion and adaptive vsync through the GLFW window that Pylon (LWJGL 3) creates on 1.8.9 (round 3, item 5),
 * both off by default ({@code -Dvelox.rawMouse}, {@code -Dvelox.adaptiveVsync}).
 *
 * <p>Applied at the bottom of the game loop, after the swap: on the first frame, when the vsync option is turned on
 * (vanilla has just set swap interval 1), and after a full-screen toggle (vanilla sets the interval again there).
 * Doing it a frame later rather than inside vanilla's call means a backend that applies the interval lazily at its next
 * swap can't undo it. If the driver lacks {@code *_swap_control_tear}, or a call fails, the feature stays off for the
 * session with one log line. On LWJGL 2 every call is a no-op.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18. Render thread only.</p>
 */
public final class WindowTuning {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** The three native calls (see {@link VeloxNatives}), so the logic is unit-tested without LWJGL. */
    interface Calls {
        int setRawMouseMotion(boolean on);

        boolean hasAdaptiveVsync();

        boolean setSwapInterval(int interval);
    }

    private static final Calls NATIVE = new Calls() {
        @Override
        public int setRawMouseMotion(boolean on) {
            return VeloxNatives.INSTANCE.setRawMouseMotion(on);
        }

        @Override
        public boolean hasAdaptiveVsync() {
            return VeloxNatives.INSTANCE.hasAdaptiveVsync();
        }

        @Override
        public boolean setSwapInterval(int interval) {
            return VeloxNatives.INSTANCE.setSwapInterval(interval);
        }
    };

    private static WindowTuning instance;

    private final Calls natives;
    private final boolean rawMouse;
    private final boolean adaptiveVsync;

    private boolean reapply = true;
    private boolean lastVsync;
    private boolean rawMouseOff;
    private boolean adaptiveOff;
    private String rawMouseState = "not applied yet";
    private String adaptiveState = "not applied yet";
    private int adaptiveApplied;

    WindowTuning(Calls natives, boolean rawMouse, boolean adaptiveVsync) {
        this.natives = natives;
        this.rawMouse = rawMouse;
        this.adaptiveVsync = adaptiveVsync;
    }

    private static WindowTuning instance() {
        if (instance == null) {
            instance = new WindowTuning(NATIVE, VeloxPlatformTuning.RAW_MOUSE,
                    VeloxPlatformTuning.ADAPTIVE_VSYNC);
        }

        return instance;
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.RAW_MOUSE || VeloxPlatformTuning.ADAPTIVE_VSYNC;
    }

    /** The bottom of each game-loop iteration (after the swap). */
    public static void endFrame(boolean vsync) {
        if (enabled()) {
            instance().onFrame(vsync);
        }
    }

    /** Full-screen was toggled: vanilla has set the swap interval again (and the backend may have touched input). */
    public static void windowChanged() {
        if (enabled()) {
            instance().reapply = true;
        }
    }

    void onFrame(boolean vsync) {
        boolean turnedOn = vsync && !this.lastVsync;
        this.lastVsync = vsync;

        if (!this.reapply && !turnedOn) {
            return;
        }

        this.reapply = false;

        if (this.rawMouse && !this.rawMouseOff) {
            this.applyRawMouse();
        }

        if (this.adaptiveVsync && vsync && !this.adaptiveOff) {
            this.applyAdaptiveVsync();
        }
    }

    private void applyRawMouse() {
        try {
            int r = this.natives.setRawMouseMotion(true);

            if (r == 1) {
                this.rawMouseState = "on";
                return;
            }

            this.rawMouseState = r == 0 ? "not supported here" : "unavailable (no GLFW)";
        } catch (RuntimeException | LinkageError e) {
            this.rawMouseState = "failed";
            LOGGER.warn("Velox: raw mouse motion failed", e);
        }

        this.rawMouseOff = true;
        LOGGER.info("Velox: raw mouse motion {}", this.rawMouseState);
    }

    private void applyAdaptiveVsync() {
        try {
            if (!this.natives.hasAdaptiveVsync()) {
                this.adaptiveState = "driver lacks swap_control_tear";
            } else if (this.natives.setSwapInterval(-1)) {
                this.adaptiveState = "on";
                this.adaptiveApplied++;
                return;
            } else {
                this.adaptiveState = "unavailable (no GLFW window)";
            }
        } catch (RuntimeException | LinkageError e) {
            this.adaptiveState = "failed";
            LOGGER.warn("Velox: adaptive vsync failed", e);
        }

        this.adaptiveOff = true;
        LOGGER.info("Velox: adaptive vsync {}", this.adaptiveState);
    }

    int adaptiveApplied() {
        return this.adaptiveApplied;
    }

    String rawMouseState() {
        return this.rawMouseState;
    }

    String adaptiveState() {
        return this.adaptiveState;
    }

    public static void appendDebugLines(List<String> lines) {
        if (!enabled() || instance == null) {
            return;
        }

        StringBuilder sb = new StringBuilder("Window:");

        if (instance.rawMouse) {
            sb.append(" raw mouse ").append(instance.rawMouseState);
        }

        if (instance.adaptiveVsync) {
            sb.append(instance.rawMouse ? "," : "").append(" adaptive vsync ").append(instance.adaptiveState);
        }

        lines.add(sb.toString());
    }
}
