package org.taumc.velox.fullscreen;

import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;

import java.util.List;

/**
 * Per-frame choice between Minecraft's main framebuffer and the window's back buffer ({@code -Dvelox.directRendering}).
 * A frame goes direct unless something this frame reads the main framebuffer: a post shader, spectator outlines, a
 * screenshot, a reduced world render scale. The front end asks {@link #direct()} when the main framebuffer is bound
 * and when the game copies it to the window.
 *
 * <p>Screenshots read the main framebuffer of the frame before the key press, so after a direct frame the front end
 * defers the screenshot with {@link #deferScreenshot}: the next frame keeps the framebuffer and runs it before the copy.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Render thread only.</p>
 */
public final class DirectRendering {
    public enum Keep {
        NONE("none"),
        NO_FBO("framebuffers off or unsupported"),
        POST_SHADER("post shader"),
        OUTLINES("spectator outlines"),
        SCREENSHOT("screenshot"),
        RENDER_SCALE("render scale"),
        OFF("switch off");

        final String label;

        Keep(String label) {
            this.label = label;
        }
    }

    private static boolean enabled = VeloxPlatformTuning.DIRECT_RENDERING;
    private static boolean direct;
    private static boolean lastDirect;
    private static Keep keep = Keep.OFF;
    private static @Nullable Runnable pendingScreenshot;
    private static long framesDirect;
    private static long framesKept;
    private static long staleReads;

    private DirectRendering() {
    }

    public static boolean enabled() {
        return enabled;
    }

    /** Tests and the F3 toggle-free design: the switch is read once, this only exists for tests. */
    static void setEnabledForTest(boolean value) {
        enabled = value;
        direct = lastDirect = false;
        pendingScreenshot = null;
        framesDirect = framesKept = staleReads = 0;
    }

    /**
     * Start of a frame (top of the game loop, before anything binds the main framebuffer).
     *
     * @param fboInUse    the game renders into its main framebuffer at all (framebuffers on and supported)
     * @param postShader  a post shader will read the framebuffer this frame
     * @param outlines    spectator entity outlines are drawn this frame
     * @param renderScale the world is drawn at a reduced scale this frame
     */
    public static void beginFrame(boolean fboInUse, boolean postShader, boolean outlines, boolean renderScale) {
        lastDirect = direct;

        if (!enabled) {
            keep = Keep.OFF;
        } else if (!fboInUse) {
            keep = Keep.NO_FBO;
        } else if (postShader) {
            keep = Keep.POST_SHADER;
        } else if (outlines) {
            keep = Keep.OUTLINES;
        } else if (pendingScreenshot != null) {
            keep = Keep.SCREENSHOT;
        } else if (renderScale) {
            keep = Keep.RENDER_SCALE;
        } else {
            keep = Keep.NONE;
        }

        direct = keep == Keep.NONE;

        if (enabled && fboInUse) {
            if (direct) {
                framesDirect++;
            } else {
                framesKept++;
            }
        }
    }

    /** Whether this frame renders straight to the window. */
    public static boolean direct() {
        return direct;
    }

    /** Whether the previous frame rendered straight to the window (its main framebuffer content is stale). */
    public static boolean lastFrameDirect() {
        return lastDirect;
    }

    /** Runs a screenshot on the next frame that keeps the main framebuffer, just before it is copied to the window. */
    public static void deferScreenshot(Runnable screenshot) {
        pendingScreenshot = screenshot;
    }

    /** The deferred screenshot, once this frame has kept the framebuffer; null otherwise. Clears it. */
    public static @Nullable Runnable takeScreenshotForThisFrame() {
        if (direct || pendingScreenshot == null) {
            return null;
        }

        Runnable screenshot = pendingScreenshot;
        pendingScreenshot = null;
        return screenshot;
    }

    /** Something read the main framebuffer's texture during a direct frame (it saw a stale image). */
    public static void noteStaleRead() {
        staleReads++;
    }

    public static void appendDebugLines(List<String> lines) {
        if (!enabled) {
            return;
        }

        long total = framesDirect + framesKept;
        String share = total == 0 ? "-" : (framesDirect * 100 / total) + "%";
        lines.add("Direct rendering: " + (direct ? "on" : "off (" + keep.label + ")") + " this frame, " + share
                + " of frames direct" + (staleReads > 0 ? ", " + staleReads + " stale framebuffer reads" : ""));
    }
}
