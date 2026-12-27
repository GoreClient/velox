package org.taumc.velox.terrain.hiz;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the occlusion test against a max-depth pyramid, shared by CPU Hi-Z
 * ({@code -Dvelox.cpuHiZ}) and, in GLSL, by GPU-driven culling ({@code shaders/velox/gpu_cull.csh}, which must stay in
 * step with this).
 *
 * <p>A box is hidden when its nearest point is farther than the farthest depth drawn anywhere in the screen rectangle
 * it covers. Anything that can't be decided safely counts as visible: a corner behind or on the near plane, a box
 * entirely off screen (the frustum test owns that), or a box past the far plane.</p>
 */
public final class HiZMath {
    private HiZMath() {
    }

    /** Depth margin: about four steps of a 24-bit depth buffer, so a box touching drawn geometry is never hidden. */
    public static final float DEPTH_EPSILON = 1.0f / (1 << 22);

    /** Corners with clip w below this count as crossing the near plane. */
    static final float MIN_W = 1.0e-3f;

    /**
     * @param m the view-projection matrix the pyramid was drawn with, column-major (as GL and JOML store it), over
     *          positions relative to the camera position the pyramid was drawn from
     * @return true if the box (relative to that camera position) is hidden behind the pyramid's depth
     */
    public static boolean isHidden(float[] m, float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
                                   DepthPyramid pyramid) {
        float sx0 = Float.POSITIVE_INFINITY, sy0 = Float.POSITIVE_INFINITY;
        float sx1 = Float.NEGATIVE_INFINITY, sy1 = Float.NEGATIVE_INFINITY;
        float nearest = Float.POSITIVE_INFINITY;

        for (int corner = 0; corner < 8; corner++) {
            float x = (corner & 1) == 0 ? minX : maxX;
            float y = (corner & 2) == 0 ? minY : maxY;
            float z = (corner & 4) == 0 ? minZ : maxZ;

            float cw = m[3] * x + m[7] * y + m[11] * z + m[15];

            if (cw < MIN_W) {
                return false;
            }

            float cx = m[0] * x + m[4] * y + m[8] * z + m[12];
            float cy = m[1] * x + m[5] * y + m[9] * z + m[13];
            float cz = m[2] * x + m[6] * y + m[10] * z + m[14];
            float inv = 1.0f / cw;

            float px = (cx * inv * 0.5f + 0.5f) * pyramid.screenWidth();
            float py = (cy * inv * 0.5f + 0.5f) * pyramid.screenHeight();
            float depth = cz * inv * 0.5f + 0.5f;

            sx0 = Math.min(sx0, px);
            sx1 = Math.max(sx1, px);
            sy0 = Math.min(sy0, py);
            sy1 = Math.max(sy1, py);
            nearest = Math.min(nearest, depth);
        }

        if (sx1 < 0 || sy1 < 0 || sx0 >= pyramid.screenWidth() || sy0 >= pyramid.screenHeight() || nearest >= 1.0f) {
            return false;
        }

        sx0 = Math.max(sx0, 0);
        sy0 = Math.max(sy0, 0);
        sx1 = Math.min(sx1, pyramid.screenWidth() - 1);
        sy1 = Math.min(sy1, pyramid.screenHeight() - 1);

        int level = chooseLevel(sx1 - sx0, sy1 - sy0, pyramid);
        int size = pyramid.texelSize(level);
        float farthest = pyramid.maxDepth(level, (int) sx0 / size, (int) sy0 / size, (int) sx1 / size, (int) sy1 / size);

        return nearest > farthest + DEPTH_EPSILON;
    }

    /** {@return the finest level where the rectangle spans at most two texels along each axis (so at most 3 x 3 read)} */
    static int chooseLevel(float width, float height, DepthPyramid pyramid) {
        float extent = Math.max(width, height);
        int level = 0;

        while (level < pyramid.levelCount() - 1 && extent > 2.0f * pyramid.texelSize(level)) {
            level++;
        }

        return level;
    }
}
