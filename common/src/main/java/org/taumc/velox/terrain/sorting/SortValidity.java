package org.taumc.velox.terrain.sorting;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.embeddedt.embeddium.impl.render.chunk.sorting.QuadSet;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-18: how far the camera may move before a tree-sorted order goes
 * wrong, for the re-sort trigger behind {@code -Dvelox.translucencyTrigger}.
 *
 * <p>A split of a partition tree cuts its quads along one axis into groups that are ordered along that axis: slab 0,
 * the quads lying on plane 0, slab 1, ..., slab k. With the camera in slab j, the tree draws the groups below it from
 * the bottom up, then the groups above it from the top down, then slab j. Two quads can only be drawn in the wrong
 * order if the nearer one is drawn first. For a group drawn before something above it, that needs a ray from the
 * camera through one of its quads into a quad higher up the axis; such a ray rises along the axis, so it starts no
 * higher than the quad it passes through. So the "bottom up" part stays right while the camera is at or above the
 * highest point of every group drawn that way, and the "top down" part while it is at or below the lowest point of
 * every group drawn that way. Upstream re-sorts whenever the camera crosses any cut plane; this interval reaches past
 * the planes wherever the nearest group leaves a gap.</p>
 *
 * <p>Back faces are culled in the translucent pass, which the sorter already relies on (it treats quads as one-sided).
 * A quad lying flat across the axis and facing up the axis is only visible from above its plane, which is exactly
 * where it cannot be the nearer quad of a wrongly ordered pair while drawn bottom up; so it does not limit that side.
 * The same holds for a flat quad facing down the axis on the top-down side.</p>
 *
 * <p>The interval for a camera slab always contains the slab itself: inside it the order is exactly the one a re-sort
 * would write. The box for a whole tree is the intersection of the intervals of every split, each taken for the slab
 * the camera is in, since every subtree's order depends on the camera, not just the one holding it.</p>
 */
public final class SortValidity {
    /** As in the sorter: a quad thinner than this along an axis lies on one plane (QuadSet.EPSILON) */
    static final float FLAT_EPSILON = 1e-4f;

    private SortValidity() {
    }

    /**
     * For each camera slab j of a split (0 to planes.length), the lowest and highest camera coordinate along
     * {@code axis} for which the split's order for slab j stays correct.
     *
     * @param slabEpsilon the tolerance the tree uses to put the camera in a slab (the camera is in slab j when
     *                    planes[j - 1] &lt;= coordinate + slabEpsilon &lt; planes[j])
     * @return {@code {lower, upper}}, each of length planes.length + 1
     */
    public static float[][] splitBounds(QuadSet quads, int axis, float[] planes, IntArrayList[] slabs, IntArrayList[] onPlane, float slabEpsilon) {
        int k = planes.length;
        int groupCount = 2 * k + 1;

        // group g: slab g / 2 when even, the quads on plane g / 2 when odd
        float[] prefixHigh = new float[groupCount];
        float[] suffixLow = new float[groupCount];

        float running = Float.NEGATIVE_INFINITY;
        for (int g = 0; g < groupCount; g++) {
            running = Math.max(running, highestLimiting(quads, axis, (g & 1) == 0 ? slabs[g >> 1] : onPlane[g >> 1]));
            prefixHigh[g] = running;
        }

        running = Float.POSITIVE_INFINITY;
        for (int g = groupCount - 1; g >= 0; g--) {
            running = Math.min(running, lowestLimiting(quads, axis, (g & 1) == 0 ? slabs[g >> 1] : onPlane[g >> 1]));
            suffixLow[g] = running;
        }

        float[] lower = new float[k + 1];
        float[] upper = new float[k + 1];

        for (int j = 0; j <= k; j++) {
            // groups 0 .. 2j - 1 are drawn bottom up, groups 2j + 1 .. 2k top down
            float geometricLower = j == 0 ? Float.NEGATIVE_INFINITY : prefixHigh[2 * j - 1];
            float geometricUpper = j == k ? Float.POSITIVE_INFINITY : suffixLow[2 * j + 1];

            // inside the slab itself the order is the one a re-sort would write
            float slabLower = j == 0 ? Float.NEGATIVE_INFINITY : planes[j - 1] - slabEpsilon;
            float slabUpper = j == k ? Float.POSITIVE_INFINITY : planes[j] - slabEpsilon;

            lower[j] = Math.min(geometricLower, slabLower);
            upper[j] = Math.max(geometricUpper, slabUpper);
        }

        return new float[][] { lower, upper };
    }

    /** The highest point along the axis of the group's quads that can be the nearer of a wrong bottom-up pair */
    static float highestLimiting(QuadSet quads, int axis, IntArrayList group) {
        float high = Float.NEGATIVE_INFINITY;

        for (int i = 0, n = group.size(); i < n; i++) {
            int quad = group.getInt(i);

            if (quads.isDegenerate(quad)) {
                continue;
            }

            float lo = quads.boundsMin(quad, axis), hi = quads.boundsMax(quad, axis);

            if (hi - lo <= FLAT_EPSILON && normal(quads, quad, axis) > 0) {
                // flat and facing up the axis: culled whenever the camera is below it
                continue;
            }

            high = Math.max(high, hi);
        }

        return high;
    }

    /** The lowest point along the axis of the group's quads that can be the nearer of a wrong top-down pair */
    static float lowestLimiting(QuadSet quads, int axis, IntArrayList group) {
        float low = Float.POSITIVE_INFINITY;

        for (int i = 0, n = group.size(); i < n; i++) {
            int quad = group.getInt(i);

            if (quads.isDegenerate(quad)) {
                continue;
            }

            float lo = quads.boundsMin(quad, axis), hi = quads.boundsMax(quad, axis);

            if (hi - lo <= FLAT_EPSILON && normal(quads, quad, axis) < 0) {
                // flat and facing down the axis: culled whenever the camera is above it
                continue;
            }

            low = Math.min(low, lo);
        }

        return low;
    }

    private static float normal(QuadSet quads, int quad, int axis) {
        return switch (axis) {
            case 0 -> quads.normalX(quad);
            case 1 -> quads.normalY(quad);
            default -> quads.normalZ(quad);
        };
    }

    /** Whether a section-local camera position lies in a box from {@code PartitionTree.veloxValidBox} */
    public static boolean contains(float[] box, double x, double y, double z) {
        return x >= box[0] && y >= box[1] && z >= box[2] && x <= box[3] && y <= box[4] && z <= box[5];
    }
}
