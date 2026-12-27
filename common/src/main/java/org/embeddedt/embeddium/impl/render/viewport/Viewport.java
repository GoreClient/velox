// Modified by Velox (a fork of Celeritas), 2026-12-18: fields not final and veloxReuse(), so that
// org.taumc.velox.render.ViewportPool (-Dvelox.viewportPool, default off) can re-aim a viewport nothing reads any more.
package org.embeddedt.embeddium.impl.render.viewport;

import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.RoundingMode;
import org.joml.Vector3d;
import org.joml.Vector3i;
import org.joml.Vector3ic;

public final class Viewport {
    // Velox: not final; see veloxReuse.
    private Frustum frustum;
    private CameraTransform transform;

    private Vector3i chunkCoords;
    private Vector3i blockCoords;

    private final @Nullable Matrix4fc vpMatrix;

    public Viewport(Frustum frustum, Vector3d position) {
        this(frustum, position, null);
    }

    public Viewport(Frustum frustum, Vector3d position, @Nullable Matrix4fc vpMatrix) {
        this.frustum = frustum;
        this.transform = new CameraTransform(position.x, position.y, position.z);

        this.vpMatrix = vpMatrix == null ? null : new Matrix4f(vpMatrix);

        this.chunkCoords = new Vector3i(
                PositionUtil.posToSectionCoord(position.x),
                PositionUtil.posToSectionCoord(position.y),
                PositionUtil.posToSectionCoord(position.z)
        );

        this.blockCoords = new Vector3i(position.x, position.y, position.z, RoundingMode.FLOOR);
    }

    /**
     * Velox ({@code -Dvelox.viewportPool}): re-aims this viewport for a new frame, giving the same state as
     * {@code new Viewport(frustum, new Vector3d(x, y, z))}. Only for a viewport that no search or renderer reads any
     * more ({@code ViewportPool} checks this) and that has no view-projection matrix. The transform and the coordinate
     * vectors are replaced, never changed in place, when their values differ, because holders keep them across frames
     * ({@code RenderSectionManager.cameraBlockPosition} is this viewport's block coordinates).
     *
     * @return how many of the three objects (transform, chunk and block coordinates) had to be replaced
     */
    public int veloxReuse(Frustum frustum, double x, double y, double z) {
        if (this.vpMatrix != null) {
            throw new IllegalStateException("a viewport with a view-projection matrix is not reused");
        }

        int replaced = 0;
        this.frustum = frustum;

        CameraTransform transform = this.transform;

        if (transform.x != x || transform.y != y || transform.z != z) {
            this.transform = new CameraTransform(x, y, z);
            replaced++;
        }

        int chunkX = PositionUtil.posToSectionCoord(x);
        int chunkY = PositionUtil.posToSectionCoord(y);
        int chunkZ = PositionUtil.posToSectionCoord(z);

        if (this.chunkCoords.x != chunkX || this.chunkCoords.y != chunkY || this.chunkCoords.z != chunkZ) {
            this.chunkCoords = new Vector3i(chunkX, chunkY, chunkZ);
            replaced++;
        }

        Vector3i block = this.blockCoords;

        if (block.x != (int) Math.floor(x) || block.y != (int) Math.floor(y) || block.z != (int) Math.floor(z)) {
            this.blockCoords = new Vector3i(x, y, z, RoundingMode.FLOOR);
            replaced++;
        }

        return replaced;
    }

    public boolean isBoxVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return this.frustum.testAab(
                (float)(minX - this.transform.intX) - this.transform.fracX,
                (float)(minY - this.transform.intY) - this.transform.fracY,
                (float)(minZ - this.transform.intZ) - this.transform.fracZ,
                (float)(maxX - this.transform.intX) - this.transform.fracX,
                (float)(maxY - this.transform.intY) - this.transform.fracY,
                (float)(maxZ - this.transform.intZ) - this.transform.fracZ
        );
    }

    public boolean isBoxVisible(int intOriginX, int intOriginY, int intOriginZ, float floatSize) {
        return isBoxVisible(intOriginX, intOriginY, intOriginZ, floatSize, floatSize, floatSize);
    }

    public boolean isBoxVisible(int intOriginX, int intOriginY, int intOriginZ, float floatSizeX, float floatSizeY, float floatSizeZ) {
        float floatOriginX = (intOriginX - this.transform.intX) - this.transform.fracX;
        float floatOriginY = (intOriginY - this.transform.intY) - this.transform.fracY;
        float floatOriginZ = (intOriginZ - this.transform.intZ) - this.transform.fracZ;

        return this.frustum.testAab(
                floatOriginX - floatSizeX,
                floatOriginY - floatSizeY,
                floatOriginZ - floatSizeZ,

                floatOriginX + floatSizeX,
                floatOriginY + floatSizeY,
                floatOriginZ + floatSizeZ
        );
    }

    public int intersectCameraRelativeBox(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return this.frustum.intersectAab(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public @Nullable Matrix4fc getVpMatrix() {
        return this.vpMatrix;
    }

    public Frustum getFrustum() {
        return this.frustum;
    }

    public CameraTransform getTransform() {
        return this.transform;
    }

    public Vector3ic getChunkCoord() {
        return this.chunkCoords;
    }

    public Vector3ic getBlockCoord() {
        return this.blockCoords;
    }
}
