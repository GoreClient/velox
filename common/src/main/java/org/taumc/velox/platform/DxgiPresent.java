package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.DxgiPresenter;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.List;

/**
 * RESEARCH (round 3 item 9, plan B11): present through a flip-model DXGI swap chain fed by WGL_NV_DX_interop2 instead
 * of the GL swap, with {@code -Dvelox.dxgiPresent=true}. Off by default and untested. What it may give: lower latency,
 * tearing with vsync off (so VRR works in a window) and independent flip in borderless full screen. What it costs: a
 * full-screen copy and a GL/D3D lock and unlock every frame, so FPS MAY DROP (Godot's experiment went from 1846 to 660
 * FPS). Any failure, at set-up or later, goes back to the GL swap for the rest of the session.
 *
 * <p>The front end calls {@link #present} where 1.8.9 calls {@code Display.update()}: true means the frame went out
 * through DXGI and the caller only pumps window messages; false means swap as usual. Render thread only. Velox (a fork
 * of Celeritas, LGPL-3.0), 2026-12-18.</p>
 */
public final class DxgiPresent {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final int E_FAIL = 0x80004005;

    interface Opener {
        DxgiPresenter open(int maxFrameLatency) throws DxgiPresenter.Failure;
    }

    private static boolean enabled = VeloxPlatformTuning.DXGI_PRESENT && HostOs.current() == HostOs.WINDOWS;
    private static boolean allowTearing = VeloxPlatformTuning.DXGI_ALLOW_TEARING;
    private static Opener opener = latency -> VeloxNatives.INSTANCE.openDxgiPresenter(latency);

    private static DxgiPresenter presenter;
    private static boolean tried;
    private static volatile String state;
    private static long presented;
    private static long skipped;

    private DxgiPresent() {
    }

    /** {@code -Dvelox.dxgiPresent=true} on Windows. Also gates the front end's mixin. */
    public static boolean enabled() {
        return enabled;
    }

    /** Whether the next frame may go out through DXGI: on, and not given up on. The front end checks it first. */
    public static boolean wanted() {
        return enabled && (presenter != null || !tried);
    }

    /** True while frames go out through DXGI. */
    public static boolean active() {
        return presenter != null;
    }

    /**
     * Presents the frame that was rendered at {@code width} x {@code height} in GL's back buffer.
     *
     * @return true when DXGI presented it (or there was nothing to show): the caller must not swap GL's buffers.
     * False: swap as usual (off, not available, or it just failed and fell back)
     */
    public static boolean present(int width, int height, boolean vsync) {
        if (!enabled) {
            return false;
        }

        DxgiPresenter p = presenter;

        if (p == null) {
            if (tried) {
                return false;
            }

            tried = true;
            p = open();

            if (p == null) {
                return false;
            }
        }

        int flags = !vsync && allowTearing && p.tearingSupported() ? DxgiPresenter.PRESENT_ALLOW_TEARING : 0;
        int hr;
        String step;

        try {
            hr = p.present(width, height, vsync ? 1 : 0, flags);
            step = p.lastFailedStep();
        } catch (RuntimeException | LinkageError e) {
            hr = E_FAIL;
            step = e.getClass().getSimpleName();
            LOGGER.warn("Velox: DXGI present threw", e);
        }

        if (hr == DxgiPresenter.SKIPPED) {
            skipped++;
            return true;
        }

        if (hr < 0) {
            fallBack(p, (step == null || step.isEmpty() ? "present" : step) + " " + DxgiPresenter.hex(hr));
            return false;
        }

        presented++;
        return true;
    }

    private static DxgiPresenter open() {
        try {
            DxgiPresenter p = opener.open(VeloxPlatformTuning.DXGI_MAX_FRAME_LATENCY);

            if (p == null) {
                state = "unavailable (needs LWJGL 3 and 64-bit Java on Windows)";
                LOGGER.info("Velox: -Dvelox.dxgiPresent: {}; using the GL swap", state);
                return null;
            }

            presenter = p;
            state = "on (" + p.description() + ")";
            LOGGER.warn("Velox: RESEARCH -Dvelox.dxgiPresent: presenting through DXGI, {}. FPS may drop; compare "
                    + "with it off.", p.description());
            return p;
        } catch (DxgiPresenter.Failure e) {
            state = "unavailable: " + e.getMessage();
        } catch (RuntimeException | LinkageError e) {
            state = "unavailable: " + e.getClass().getSimpleName();
            LOGGER.warn("Velox: DXGI swap chain set-up threw", e);
        }

        LOGGER.info("Velox: -Dvelox.dxgiPresent: {}; using the GL swap", state);
        return null;
    }

    private static void fallBack(DxgiPresenter p, String why) {
        presenter = null;
        state = "fell back to the GL swap after " + presented + " frames: " + why;
        LOGGER.warn("Velox: DXGI present {}", state);

        try {
            p.close();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox: closing the DXGI swap chain failed", e);
        }
    }

    /**
     * The size Minecraft should resize to after a present, as {@code width << 32 | height}, or -1 for none. LWJGL 2's
     * Display (and maybe its LWJGL 3 stand-ins) only notices a resize in the {@code Display.update()} this replaces,
     * so while DXGI presents, the window's client size is compared with Minecraft's here.
     */
    public static long resizeTo(int width, int height, boolean fullscreen) {
        DxgiPresenter p = presenter;
        return p == null ? -1 : resizeTo(p.clientSize(), width, height, fullscreen);
    }

    static long resizeTo(long clientSize, int width, int height, boolean fullscreen) {
        int cw = (int) (clientSize >>> 32);
        int ch = (int) clientSize;

        if (fullscreen || cw <= 0 || ch <= 0 || (cw == width && ch == height)) {
            return -1;
        }

        return clientSize;
    }

    public static void appendDebugLines(List<String> lines) {
        String s = state;

        if (enabled && s != null) {
            String line = "DXGI present (research): " + s;

            if (presenter != null) {
                line += " | " + presented + " frames" + (skipped > 0 ? ", " + skipped + " skipped" : "");
            }

            lines.add(line.length() > 140 ? line.substring(0, 140) + "..." : line);
        }
    }

    /** Tests only. */
    static void reset(boolean on, boolean tearing, Opener newOpener) {
        if (presenter != null) {
            presenter.close();
        }

        enabled = on;
        allowTearing = tearing;
        opener = newOpener;
        presenter = null;
        tried = false;
        state = null;
        presented = 0;
        skipped = 0;
    }

    static String state() {
        return state;
    }
}
