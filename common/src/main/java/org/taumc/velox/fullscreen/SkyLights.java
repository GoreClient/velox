package org.taumc.velox.fullscreen;

/**
 * Whether the sun's or the moon's square is in view, for {@code -Dvelox.shadedVignette}. Minecraft draws both as flat
 * squares 100 blocks away on opposite sides of the sky, 60 and 40 blocks wide. Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-22. Render thread only.
 */
public final class SkyLights {
    /** Room around the squares in blocks at that distance, for a camera that starts to turn. */
    private static final float MARGIN = 3;

    private final float[][] last = new float[4][3];
    private float margin;

    /**
     * @param planes the four side planes of the view: direction pointing inwards, then distance from the eye
     * @param angle  the sun's angle in radians, 0 at noon
     */
    public boolean inView(float[][] planes, float angle) {
        return this.sunInView(planes, angle) || square(planes, (float) Math.sin(angle), (float) Math.cos(angle), -100, 20, this.margin);
    }

    public boolean sunInView(float[][] planes, float angle) {
        // The answer is used for the next frame. Leave twice the room the camera turned since the last one.
        float turned = 0;

        for (int i = 0; i < 4; i++) {
            float dx = planes[i][0] - this.last[i][0], dy = planes[i][1] - this.last[i][1], dz = planes[i][2] - this.last[i][2];
            turned = Math.max(turned, dx * dx + dy * dy + dz * dz);
            System.arraycopy(planes[i], 0, this.last[i], 0, 3);
        }

        this.margin = MARGIN + 200 * (float) Math.sqrt(turned);
        return square(planes, (float) Math.sin(angle), (float) Math.cos(angle), 100, 30, this.margin);
    }

    private static boolean square(float[][] planes, float sin, float cos, float height, float half, float margin) {
        for (int i = 0; i < 4; i++) {
            float[] p = planes[i];
            float centre = (p[1] * cos - p[0] * sin) * height + p[3];
            // the corner furthest inside this plane
            float reach = half * (Math.abs(p[0] * cos + p[1] * sin) + Math.abs(p[2]));

            if (centre + reach < -margin) {
                return false;
            }
        }

        return true;
    }
}
