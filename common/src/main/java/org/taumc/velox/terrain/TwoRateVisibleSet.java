package org.taumc.velox.terrain;

import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.OcclusionCuller;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionLattice;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.joml.Vector3d;

import java.util.Arrays;

/**
 * The cached half of two-rate visibility: the sections a graph search reaches from the
 * camera's section <em>without</em> the frustum or the angular clamp, in search order (front to back). It is rebuilt
 * only when the camera changes section or the graph changes; every frame, {@link #filter} tests it against that
 * frame's frustum and feeds the result to the usual collector, so the render lists always match the current camera
 * direction (no one-frame-late sections on fast turns).
 *
 * <p>Entries keep their world position and section, not their lattice index: the lattice may slide its window or
 * unload a section between the search and a later filter, so each entry is looked up again and dropped if the section
 * there is no longer the one recorded. Metadata (geometry flags, pending rebuilds) is read fresh from the lattice at
 * filter time.</p>
 *
 * <p>Velox, 2026-12-17. Used only with {@code -Dvelox.twoRateVisibility=true}.
 * It is slower on the render thread.</p>
 */
public final class TwoRateVisibleSet {
    /** Accepts every box: turns the graph search into the frustum-free search. */
    public static final Frustum EVERYTHING = new Frustum() {
        @Override
        public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            return true;
        }

        @Override
        public int intersectAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            return Frustum.FULLY_INSIDE;
        }
    };

    // Margin around a region's box, in blocks, so a section's own frustum test never sees a box its region test missed
    private static final float REGION_MARGIN = 1.125f;

    /** What the set was built for; a filter with any other key should trigger a rebuild. */
    public record Key(int sectionX, int sectionY, int sectionZ, long graphVersion, float searchDistance,
                      boolean useOcclusionCulling) {
        public boolean sameSection(Key other) {
            return this.sectionX == other.sectionX && this.sectionY == other.sectionY && this.sectionZ == other.sectionZ;
        }

        /** Chebyshev distance in sections between the two keys' camera sections. */
        public int sectionDistance(Key other) {
            return Math.max(Math.abs(this.sectionX - other.sectionX),
                    Math.max(Math.abs(this.sectionY - other.sectionY), Math.abs(this.sectionZ - other.sectionZ)));
        }
    }

    private final Key key;
    private final int count;
    private final int[] chunkX, chunkY, chunkZ, sectionIndex;
    private final RenderSection[] sections;

    // Per-filter region classification, stamped so it needs no clearing
    private int[] regionStamp = new int[0];
    private int[] regionClass = new int[0];
    private int stamp;

    private TwoRateVisibleSet(Key key, Recorder recorder) {
        this.key = key;
        this.count = recorder.count;
        this.chunkX = Arrays.copyOf(recorder.chunkX, this.count);
        this.chunkY = Arrays.copyOf(recorder.chunkY, this.count);
        this.chunkZ = Arrays.copyOf(recorder.chunkZ, this.count);
        this.sectionIndex = Arrays.copyOf(recorder.sectionIndex, this.count);
        this.sections = Arrays.copyOf(recorder.sections, this.count);
    }

    public Key key() {
        return this.key;
    }

    public int size() {
        return this.count;
    }

    /**
     * A viewport at the camera's position whose frustum accepts everything and which has no view-projection matrix,
     * so the search neither clamps to the view cone nor runs the raster occluder (which is view-dependent).
     */
    public static Viewport frustumFreeViewport(Viewport viewport) {
        var t = viewport.getTransform();
        return new Viewport(EVERYTHING, new Vector3d(t.x, t.y, t.z));
    }

    /**
     * Runs the frustum-free search. The caller must follow the lattice's rules for a search (window covered, no
     * structural change while it runs), exactly as for {@link SectionLattice#findVisible}.
     *
     * @return the set, and through {@code snapshotOut[0]} the search's visibility snapshot
     */
    public static TwoRateVisibleSet search(SectionLattice lattice, Key key, Viewport viewport, int regionIdsLength,
                                           int frame, SectionLattice.VisibilitySnapshot[] snapshotOut) {
        var recorder = new Recorder(lattice);
        snapshotOut[0] = lattice.findVisible(recorder, frustumFreeViewport(viewport), key.searchDistance(),
                regionIdsLength, key.useOcclusionCulling(), false, frame);
        return new TwoRateVisibleSet(key, recorder);
    }

    /**
     * Tests every entry against {@code viewport}'s frustum, region first, and passes the visible ones, in set order,
     * to {@code visitor} with fresh lattice indices and metadata. Entries whose section was unloaded or moved out of
     * the lattice window are skipped.
     *
     * @return how many entries were passed on as visible
     */
    public int filter(SectionLattice lattice, Viewport viewport, int regionIdsLength, OcclusionCuller.Visitor visitor) {
        if (this.regionStamp.length < regionIdsLength) {
            this.regionStamp = new int[regionIdsLength];
            this.regionClass = new int[regionIdsLength];
            this.stamp = 0;
        }

        int stamp = ++this.stamp;
        int[] regionStamp = this.regionStamp, regionClass = this.regionClass;
        var transform = viewport.getTransform();
        int passed = 0;

        for (int i = 0; i < this.count; i++) {
            int x = this.chunkX[i], y = this.chunkY[i], z = this.chunkZ[i];
            int idx = lattice.installedIndexOf(x, y, z);

            if (idx < 0 || lattice.sectionAt(idx) != this.sections[i]) {
                continue;
            }

            int region = lattice.regionIdAt(idx);

            if (region < 0 || region >= regionIdsLength) {
                continue;
            }

            if (regionStamp[region] != stamp) {
                regionStamp[region] = stamp;
                float ox = ((x & ~(RenderRegion.REGION_WIDTH - 1)) << 4) - transform.intX - transform.fracX;
                float oy = ((y & ~(RenderRegion.REGION_HEIGHT - 1)) << 4) - transform.intY - transform.fracY;
                float oz = ((z & ~(RenderRegion.REGION_LENGTH - 1)) << 4) - transform.intZ - transform.fracZ;
                regionClass[region] = viewport.intersectCameraRelativeBox(
                        ox - REGION_MARGIN, oy - REGION_MARGIN, oz - REGION_MARGIN,
                        ox + RenderRegion.REGION_BLOCK_WIDTH + REGION_MARGIN,
                        oy + RenderRegion.REGION_BLOCK_HEIGHT + REGION_MARGIN,
                        oz + RenderRegion.REGION_BLOCK_LENGTH + REGION_MARGIN);
            }

            int cls = regionClass[region];

            if (cls == Frustum.OUTSIDE
                    || (cls == Frustum.PARTIALLY_INSIDE && !OcclusionCuller.isWithinFrustum(viewport, x, y, z))) {
                continue;
            }

            visitor.visit(idx, region, this.sectionIndex[i], x, y, z, lattice.compactMetaAt(idx), true);
            passed++;
        }

        return passed;
    }

    /** Records the visible entries of a search, in order. */
    static final class Recorder implements OcclusionCuller.Visitor {
        private final SectionLattice lattice;
        int count;
        int[] chunkX = new int[1024], chunkY = new int[1024], chunkZ = new int[1024], sectionIndex = new int[1024];
        RenderSection[] sections = new RenderSection[1024];

        Recorder(SectionLattice lattice) {
            this.lattice = lattice;
        }

        @Override
        public void visit(int latticeIndex, int regionId, int sectionIndex, int chunkX, int chunkY, int chunkZ, int meta, boolean visible) {
            if (!visible) {
                return;
            }

            if (this.count == this.chunkX.length) {
                int n = this.count * 2;
                this.chunkX = Arrays.copyOf(this.chunkX, n);
                this.chunkY = Arrays.copyOf(this.chunkY, n);
                this.chunkZ = Arrays.copyOf(this.chunkZ, n);
                this.sectionIndex = Arrays.copyOf(this.sectionIndex, n);
                this.sections = Arrays.copyOf(this.sections, n);
            }

            int i = this.count++;
            this.chunkX[i] = chunkX;
            this.chunkY[i] = chunkY;
            this.chunkZ[i] = chunkZ;
            this.sectionIndex[i] = sectionIndex;
            this.sections[i] = this.lattice.sectionAt(latticeIndex);
        }
    }
}
