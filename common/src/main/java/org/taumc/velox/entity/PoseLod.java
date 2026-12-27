package org.taumc.velox.entity;

/**
 * Tier rules for entity pose LOD ({@code -Dvelox.poseLod}, cpu-frame #2): how often a far entity's model is re-posed.
 * Position, body yaw, the hurt flash and everything outside the model's own part walk stay per frame; only the limb
 * pose (the model's {@code setAngles} and its part walk) is reused between re-poses.
 *
 * <pre>
 * px   = projected height in pixels = height * pixelsPerUnit / distance
 * tier = near || px &gt; 120 ? every frame : px &gt; 40 ? every tick : px &gt; 12 ? every 2 ticks : every 4 ticks
 * </pre>
 * "Near" is decided by the caller: within 16 blocks, hurt, swinging, the crosshair target, riding or ridden by the camera.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class PoseLod {
    /** Re-pose every frame (vanilla). */
    public static final int EVERY_FRAME = 0;
    /** Within this distance an entity is always posed every frame. */
    public static final double NEAR_DISTANCE = 16.0;

    private PoseLod() {
    }

    /** Pixels per block of height at distance 1, for a viewport this many pixels high with this vertical FOV. */
    public static double pixelsPerUnit(int viewportHeight, float fovDegrees) {
        double fov = Math.toRadians(Math.max(1.0f, Math.min(179.0f, fovDegrees)));
        return viewportHeight / (2.0 * Math.tan(fov / 2.0));
    }

    /** Ticks between re-poses ({@link #EVERY_FRAME} = every frame), from the squared distance to the camera. */
    public static int intervalTicks(double distanceSq, float height, double pixelsPerUnit, boolean near) {
        if (near || distanceSq < NEAR_DISTANCE * NEAR_DISTANCE) {
            return EVERY_FRAME;
        }

        double px = height * pixelsPerUnit / Math.sqrt(distanceSq);

        if (px > 120) {
            return EVERY_FRAME;
        }

        if (px > 40) {
            return 1;
        }

        return px > 12 ? 2 : 4;
    }
}
