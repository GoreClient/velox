package org.taumc.velox.fullscreen;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxPlatformTuning;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/**
 * State for drawing the sky after opaque terrain ({@code -Dvelox.skyLast}). The front end skips the game's sky call
 * (and its clouds call before terrain), keeps the sky's matrices and arguments here, and draws both after the cutout
 * terrain layer with depth range (1, 1), so the sky lands on the far plane and terrain hides it. If that point is never
 * reached in a frame, they are drawn just before the translucent layer instead and the miss is counted; if neither point
 * is reached, the feature turns itself off for the session ({@link #abandon}).
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Render thread only.
 */
public final class SkyLast {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public static final FloatBuffer PROJECTION = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
    public static final FloatBuffer MODELVIEW = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();

    private static boolean abandoned;
    private static boolean drawing;
    private static boolean skyPending;
    private static boolean cloudsPending;
    private static float tickDelta;
    private static int anaglyphPass;
    private static long deferred;
    private static long missed;
    private static boolean warned;

    private SkyLast() {
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.SKY_LAST;
    }

    /** Whether the game's sky call should be deferred: the switch is on and no frame has lost its sky. */
    public static boolean active() {
        return VeloxPlatformTuning.SKY_LAST && !abandoned;
    }

    /**
     * Neither draw point was reached this frame (another mod changed the world pass): the sky is lost for this frame,
     * and every later frame draws it the game's way.
     */
    public static void abandon() {
        skyPending = false;
        cloudsPending = false;
        missed++;

        if (!abandoned) {
            abandoned = true;
            LOGGER.warn("Velox: sky-last found neither draw point in the world pass; it is off for this session. Turn "
                    + "-Dvelox.skyLast off");
        }
    }

    /** Around the deferred {@code renderSky} call, so the front end can keep the depth test on inside it. */
    public static void beginDraw() {
        drawing = true;
    }

    public static void endDraw() {
        drawing = false;
    }

    public static boolean drawing() {
        return drawing;
    }

    /** The game's sky call was skipped; the front end has filled {@link #PROJECTION} and {@link #MODELVIEW}. */
    public static void deferSky(float delta, int pass) {
        skyPending = true;
        tickDelta = delta;
        anaglyphPass = pass;
    }

    /** Whether clouds drawn before terrain should wait for the sky (only when the sky itself waits). */
    public static boolean deferCloudsIfSkyPending() {
        if (skyPending) {
            cloudsPending = true;
            return true;
        }

        return false;
    }

    public static boolean skyPending() {
        return skyPending;
    }

    public static boolean cloudsPending() {
        return cloudsPending;
    }

    public static float tickDelta() {
        return tickDelta;
    }

    public static int anaglyphPass() {
        return anaglyphPass;
    }

    /** The deferred draw ran; {@code late} when it ran before translucent terrain instead of after cutout terrain. */
    public static void drawn(boolean late) {
        skyPending = false;
        cloudsPending = false;
        deferred++;

        if (late) {
            missed++;

            if (!warned) {
                warned = true;
                LOGGER.warn("Velox: sky-last never reached its draw point after cutout terrain; the sky is drawn before "
                        + "translucent terrain instead (translucent entities may show the clear colour). Turn "
                        + "-Dvelox.skyLast off");
            }
        }
    }

    public static void appendDebugLines(List<String> lines) {
        if (!enabled()) {
            return;
        }

        lines.add("Sky last: " + (abandoned ? "off (no draw point found), " : "") + deferred + " frames"
                + (missed > 0 ? ", " + missed + " missed the draw point" : ""));
    }

    /** Tests only. */
    static void resetForTest() {
        abandoned = drawing = skyPending = cloudsPending = warned = false;
        deferred = missed = 0;
    }

    static long deferredFrames() {
        return deferred;
    }

    static long missedFrames() {
        return missed;
    }
}
