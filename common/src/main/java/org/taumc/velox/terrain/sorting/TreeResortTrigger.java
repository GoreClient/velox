package org.taumc.velox.terrain.sorting;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import org.embeddedt.embeddium.impl.render.chunk.sorting.PartitionTree;
import org.joml.Matrix4fc;
import org.taumc.velox.VeloxTerrainTuning;

import java.util.Collection;
import java.util.function.Consumer;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-18: decides when a tree-sorted translucent section needs a new
 * order, in place of upstream's cut-plane crossings ({@code -Dvelox.translucencyTrigger}).
 *
 * <p>Each section keeps the box of camera positions in which the order last submitted for it stays correct
 * ({@link SortValidity}, {@code PartitionTree.veloxValidBox}). Inside the box nothing is re-sorted. Outside it, the
 * order can only be wrong along rays that cross one of the box's planes inside the section: a camera a distance e
 * beyond the box, at distance d from the section's quads, sees such rays drift at most e / d per unit of length, so
 * every wrongly blended pixel lies in a band at most min(e, L e / d) thick (L: the quads' diagonal) at distance d or
 * more, which is min(e, L e / d) / d radians on screen. The section is re-sorted once that band could be wider than
 * {@code -Dvelox.translucencyTolerancePx} pixels (default 0.25; 0 keeps every order exact). Near sections are therefore
 * re-sorted as soon as they leave their box, and far ones only once the camera has moved enough to matter.</p>
 *
 * <p>Pixels are measured at the centre of the screen for the current vertical field of view, on
 * {@link #REFERENCE_LINES} lines; a taller window makes them proportionally smaller.</p>
 */
public final class TreeResortTrigger<T> {
    /** the screen height pixels are measured on */
    public static final float REFERENCE_LINES = 1080;

    /** the tree's own tolerance for a quad overlapping a cut, which the box does not include (QuadSet.OVERLAP_EPSILON) */
    static final float OVERLAP = 0.008f;

    /** until the first frame: vanilla's 70 degrees of vertical field of view */
    private static volatile float radiansPerPixel = (float) (2 * Math.tan(Math.toRadians(35)) / REFERENCE_LINES);

    /** Takes the vertical field of view from a perspective projection; other projections are ignored. */
    public static void onProjection(Matrix4fc projection) {
        float m11 = projection.m11();

        // a perspective projection has -1 in the w row and 0 in the corner; a shadow pass's orthographic one does not
        if (projection.m23() != -1.0f || projection.m33() != 0.0f || !(m11 > 0) || !Float.isFinite(m11)) {
            return;
        }

        // the angle of one pixel at the centre of the screen: 2 tan(fov / 2) / lines, with m11 = 1 / tan(fov / 2)
        radiansPerPixel = 2.0f / (m11 * REFERENCE_LINES);
    }

    public static float radiansPerPixel() {
        return radiansPerPixel;
    }

    private static final class Entry {
        final PartitionTree[] trees;
        final int originX, originY, originZ;
        final float[] quadBounds = new float[6];
        final float diagonal;
        final float[] box = new float[6];
        final float[] scratch = new float[6];
        /** whether the camera of the section's order is known, so the box holds */
        boolean known;
        /** reported as needing a re-sort that has not been submitted yet */
        boolean reported;

        Entry(PartitionTree[] trees, int originX, int originY, int originZ) {
            this.trees = trees;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;

            quadBounds[0] = quadBounds[1] = quadBounds[2] = Float.POSITIVE_INFINITY;
            quadBounds[3] = quadBounds[4] = quadBounds[5] = Float.NEGATIVE_INFINITY;
            for (PartitionTree tree : trees) {
                float[] b = tree.veloxQuadBounds();
                for (int i = 0; i < 3; i++) {
                    quadBounds[i] = Math.min(quadBounds[i], b[i]);
                    quadBounds[i + 3] = Math.max(quadBounds[i + 3], b[i + 3]);
                }
            }
            float dx = quadBounds[3] - quadBounds[0], dy = quadBounds[4] - quadBounds[1], dz = quadBounds[5] - quadBounds[2];
            this.diagonal = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    private final Reference2ObjectOpenHashMap<T, Entry> entries = new Reference2ObjectOpenHashMap<>();
    private final float tolerancePx;

    public TreeResortTrigger() {
        this(VeloxTerrainTuning.TRANSLUCENCY_TOLERANCE_PX);
    }

    public TreeResortTrigger(float tolerancePx) {
        this.tolerancePx = tolerancePx;
    }

    /**
     * Registers a section's trees, replacing any earlier ones. Returns false, registering nothing, when a tree lacks
     * the bounds (built with the trigger off); the caller then keeps upstream's planes for it.
     */
    public boolean put(T owner, Collection<PartitionTree> trees, int originX, int originY, int originZ) {
        this.entries.remove(owner);

        for (PartitionTree tree : trees) {
            if (tree.veloxQuadBounds() == null) {
                return false;
            }
        }

        this.entries.put(owner, new Entry(trees.toArray(new PartitionTree[0]), originX, originY, originZ));
        return true;
    }

    public void remove(T owner) {
        this.entries.remove(owner);
    }

    public boolean contains(T owner) {
        return this.entries.containsKey(owner);
    }

    public int size() {
        return this.entries.size();
    }

    /** Records that the section's order is (being) written for this camera, in world coordinates. */
    public void sortedFor(T owner, double camX, double camY, double camZ) {
        Entry entry = this.entries.get(owner);

        if (entry == null) {
            return;
        }

        float x = (float) (camX - entry.originX), y = (float) (camY - entry.originY), z = (float) (camZ - entry.originZ);
        float[] box = entry.box;
        box[0] = box[1] = box[2] = Float.NEGATIVE_INFINITY;
        box[3] = box[4] = box[5] = Float.POSITIVE_INFINITY;

        for (PartitionTree tree : entry.trees) {
            if (!tree.veloxValidBox(x, y, z, entry.scratch)) {
                // cannot happen for a registered entry; re-sort on every frame rather than keep a wrong order
                box[0] = box[3] = x;
                box[1] = box[4] = y;
                box[2] = box[5] = z;
                break;
            }
            for (int i = 0; i < 3; i++) {
                box[i] = Math.max(box[i], entry.scratch[i]);
                box[i + 3] = Math.min(box[i + 3], entry.scratch[i + 3]);
            }
        }

        entry.known = true;
        entry.reported = false;
    }

    /**
     * Reports each section whose order may now be wrong by more than the tolerance. A reported section is not
     * reported again until {@link #sortedFor} gives it a new order's camera. Sections registered without a camera are
     * reported at once.
     */
    public void query(double camX, double camY, double camZ, Consumer<T> out) {
        float radians = this.tolerancePx * radiansPerPixel;

        for (var iterator = this.entries.reference2ObjectEntrySet().fastIterator(); iterator.hasNext(); ) {
            var mapEntry = iterator.next();
            Entry entry = mapEntry.getValue();

            if (entry.reported) {
                continue;
            }

            if (!entry.known) {
                entry.reported = true;
                out.accept(mapEntry.getKey());
                continue;
            }

            double x = camX - entry.originX, y = camY - entry.originY, z = camZ - entry.originZ;

            if (SortValidity.contains(entry.box, x, y, z)) {
                continue;
            }

            if (radians > 0 && errorRadians(entry.box, entry.quadBounds, entry.diagonal, x, y, z) <= radians) {
                continue;
            }

            entry.reported = true;
            out.accept(mapEntry.getKey());
        }
    }

    /**
     * The widest band of the screen, in radians, in which an order kept for {@code box} may blend two quads in the
     * wrong order with the camera at (x, y, z), all section-local; infinite with the camera among the quads.
     */
    public static double errorRadians(float[] box, float[] quadBounds, float diagonal, double x, double y, double z) {
        double excess = 0;
        excess += excessOn(box[0], box[3], x);
        excess += excessOn(box[1], box[4], y);
        excess += excessOn(box[2], box[5], z);

        if (excess == 0) {
            return 0;
        }

        double dx = Math.max(0, Math.max(quadBounds[0] - x, x - quadBounds[3]));
        double dy = Math.max(0, Math.max(quadBounds[1] - y, y - quadBounds[4]));
        double dz = Math.max(0, Math.max(quadBounds[2] - z, z - quadBounds[5]));
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);

        if (d <= 0) {
            return Double.POSITIVE_INFINITY;
        }

        return Math.min(excess, diagonal * excess / d) / d;
    }

    private static double excessOn(float lo, float hi, double c) {
        double e = Math.max(lo - c, c - hi);
        return e > 0 ? e + OVERLAP : 0;
    }
}
