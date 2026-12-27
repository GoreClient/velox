package org.taumc.velox.render;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.timing.VeloxTimings;

import java.util.List;
import java.util.Locale;

/**
 * World-only render scale (plan B10): the world pass draws into a smaller framebuffer, then one or two upscale passes
 * fill the main framebuffer, and the HUD, text and menus draw at native resolution on top. The front end calls
 * {@link #beginWorldPass} and {@link #endWorldPass} around the world pass and does the GL work; this class decides the
 * scale (fixed, dynamic from the timings' verdict, or the window's logical size on HiDPI) and the sizes.
 *
 * <p>The scaled framebuffer is allocated at the largest size the current mode can use, and each frame renders into
 * its lower-left {@link #renderWidth()} x {@link #renderHeight()} corner, so dynamic steps never reallocate it.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18. Render thread only.</p>
 */
public final class RenderScale {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public enum Filter {
        NEAREST("nearest"),
        BILINEAR("bilinear"),
        /** Bilinear upscale and RCAS sharpening in one pass. */
        RCAS("bilinear + RCAS"),
        /** FSR 1: EASU upscale into a native-size buffer, then RCAS. */
        FSR("FSR 1 (EASU + RCAS)");

        public final String label;

        Filter(String label) {
            this.label = label;
        }

        public static Filter parse(String value) {
            switch (value == null ? "" : value.trim().toLowerCase(Locale.ROOT)) {
                case "nearest":
                case "point":
                    return NEAREST;
                case "rcas":
                case "bilinear+rcas":
                    return RCAS;
                case "fsr":
                case "fsr1":
                case "easu":
                    return FSR;
                default:
                    return BILINEAR;
            }
        }
    }

    private static final boolean ENABLED = VeloxPlatformTuning.RENDER_SCALE < 0.999 || VeloxPlatformTuning.DYNAMIC_RESOLUTION
            || VeloxPlatformTuning.HIDPI_WORLD_1X;
    private static final Filter FILTER = Filter.parse(VeloxPlatformTuning.RENDER_SCALE_FILTER);
    private static final DynamicResolution DYNAMIC = VeloxPlatformTuning.DYNAMIC_RESOLUTION
            ? new DynamicResolution(VeloxPlatformTuning.RENDER_SCALE_MIN, VeloxPlatformTuning.RENDER_SCALE,
            VeloxPlatformTuning.RENDER_SCALE_STEP) : null;

    private static float pixelScale = 1.0F;
    private static boolean inWorldPass;
    private static double frameScale = 1.0;
    private static int windowWidth;
    private static int windowHeight;
    private static int renderWidth;
    private static int renderHeight;
    private static int targetWidth;
    private static int targetHeight;
    private static String lastSkip = "";
    private static long scaledFrames;
    private static VeloxTimings.Snapshot lastSnapshot;
    private static boolean failed;

    private RenderScale() {
    }

    public static boolean enabled() {
        return ENABLED && !failed;
    }

    public static Filter filter() {
        return FILTER;
    }

    /** RCAS's sharpness as a linear factor, from {@code velox.rcasSharpness} in stops. */
    public static float rcasSharpness() {
        return (float) Math.pow(2.0, -VeloxPlatformTuning.RCAS_SHARPNESS);
    }

    /** The window's pixels per logical pixel (above 1 on HiDPI); the front end sets it when it can read it. */
    public static void setPixelScale(float scale) {
        pixelScale = scale > 0 && !Float.isNaN(scale) ? scale : 1.0F;
    }

    /** The scale the next world pass will use, before per-frame checks. */
    public static double currentScale() {
        double base = DYNAMIC != null ? DYNAMIC.scale() : VeloxPlatformTuning.RENDER_SCALE;
        return effectiveScale(base, VeloxPlatformTuning.HIDPI_WORLD_1X, pixelScale);
    }

    /** Whether the next world pass will be drawn below native resolution (it needs the main framebuffer). */
    public static boolean reducedNextWorldPass() {
        return enabled() && currentScale() < 0.999;
    }

    static double effectiveScale(double base, boolean hidpi1x, float pixelScale) {
        double scale = base;

        if (hidpi1x && pixelScale > 1.0F) {
            scale = Math.min(scale, 1.0 / pixelScale);
        }

        return Math.max(0.1, Math.min(1.0, scale));
    }

    /** {@code size * scale}, rounded, at least 1. */
    static int scaled(int size, double scale) {
        return Math.max(1, (int) Math.round(size * scale));
    }

    /** The largest scale the current mode can reach, for the allocation. */
    static double allocationScale(double current) {
        double max = DYNAMIC != null ? VeloxPlatformTuning.RENDER_SCALE : current;
        return Math.max(current, effectiveScale(max, VeloxPlatformTuning.HIDPI_WORLD_1X, pixelScale));
    }

    /**
     * Start of the world pass.
     *
     * @return true if this pass is scaled: the front end then binds the scaled framebuffer and maps full-window
     * viewports to {@link #renderWidth()} x {@link #renderHeight()}
     */
    public static boolean beginWorldPass(int width, int height, boolean fboInUse, boolean outlines) {
        inWorldPass = false;

        if (!enabled() || width <= 0 || height <= 0) {
            return false;
        }

        double scale = currentScale();

        if (scale >= 0.999) {
            lastSkip = "native";
            return false;
        } else if (!fboInUse) {
            lastSkip = "framebuffers off";
            return false;
        } else if (outlines) {
            // Spectator outlines bind the main framebuffer mid-pass and composite at native size.
            lastSkip = "spectator outlines";
            return false;
        }

        double alloc = allocationScale(scale);
        frameScale = scale;
        windowWidth = width;
        windowHeight = height;
        renderWidth = scaled(width, scale);
        renderHeight = scaled(height, scale);
        targetWidth = Math.max(renderWidth, scaled(width, alloc));
        targetHeight = Math.max(renderHeight, scaled(height, alloc));
        lastSkip = "";
        inWorldPass = true;
        scaledFrames++;
        return true;
    }

    /** End of the world pass (before the upscale); steps dynamic resolution on each new timings second. */
    public static void endWorldPass() {
        inWorldPass = false;

        if (DYNAMIC != null) {
            VeloxTimings.Snapshot snapshot = VeloxTimings.snapshot();

            if (snapshot != null && snapshot != lastSnapshot) {
                lastSnapshot = snapshot;
                DYNAMIC.update(snapshot.bound());
            }
        }
    }

    /** The scaled path broke (framebuffer or shader failure): native resolution for the rest of the session. */
    public static void fail(String why, Throwable error) {
        inWorldPass = false;

        if (!failed) {
            failed = true;
            LOGGER.warn("Velox: render scale turned off ({})", why, error);
        }
    }

    public static boolean inWorldPass() {
        return inWorldPass;
    }

    public static int windowWidth() {
        return windowWidth;
    }

    public static int windowHeight() {
        return windowHeight;
    }

    public static int renderWidth() {
        return renderWidth;
    }

    public static int renderHeight() {
        return renderHeight;
    }

    public static int targetWidth() {
        return targetWidth;
    }

    public static int targetHeight() {
        return targetHeight;
    }

    public static void appendDebugLines(List<String> lines) {
        if (!ENABLED) {
            return;
        }

        if (failed) {
            lines.add("Render scale: off (failed, see log)");
            return;
        }

        StringBuilder line = new StringBuilder("Render scale: ");

        if (!lastSkip.isEmpty()) {
            line.append("native (").append(lastSkip).append(")");
        } else {
            line.append(String.format(Locale.ROOT, "%.2f, %dx%d -> %dx%d", frameScale, renderWidth, renderHeight,
                    windowWidth, windowHeight));
        }

        line.append(", ").append(FILTER.label);

        if (DYNAMIC != null) {
            line.append(String.format(Locale.ROOT, ", dynamic %.2f-%.2f (down %d, up %d, raise after %d s)",
                    VeloxPlatformTuning.RENDER_SCALE_MIN, VeloxPlatformTuning.RENDER_SCALE, DYNAMIC.timesLowered(),
                    DYNAMIC.timesRaised(), DYNAMIC.raiseAfterSeconds()));
        }

        if (pixelScale > 1.0F) {
            line.append(String.format(Locale.ROOT, ", HiDPI x%.2f", pixelScale));
        }

        lines.add(line.toString());
    }
}
