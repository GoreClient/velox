package org.taumc.velox.render;

import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.jetbrains.annotations.Nullable;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * A two-slot pool for the terrain viewport that the 1.8.9 front end builds every frame from the vanilla frustum
 * ({@code -Dvelox.viewportPool}). Gives the same viewport as Celeritas's {@code FrustumCuller.sodium$createViewport}
 * ({@link #reference}) with reused scratch matrices and, once warm, no new viewport or frustum.
 *
 * <p>Why reuse is safe: a slot is re-aimed only when the viewport handed out after it is the renderer's current one
 * ({@code SimpleWorldRenderer.getLastViewport()}). The renderer sets that in {@code setupTerrain} after
 * {@code finishAllGraphUpdates}, which joins every terrain search submitted earlier, so no search still reads the older
 * slot, and the renderer itself holds the newer one. Searches read a viewport only while they run (the occlusion
 * culler's region cache re-reads its viewport only after {@code begin} gives it the new one). The one holder kept across
 * frames, {@code RenderSectionManager.cameraBlockPosition}, is the viewport's block-coordinate vector, which
 * {@link Viewport#veloxReuse} replaces instead of changing. When the check fails (first frames, a world change, a
 * frame whose {@code setupTerrain} did not get that far) the pool builds a new viewport, as upstream does. Assumes no
 * shadow pass (true on 1.8.9, where the terrain set-up always joins first).</p>
 *
 * <p>Render thread only. Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-18 (round 3).</p>
 */
public final class ViewportPool {
    /** The frustum the pool re-aims: same answers as upstream's {@code jomlFrustum::testAab} lambda. */
    static final class PooledFrustum implements Frustum {
        final FrustumIntersection intersection = new FrustumIntersection();

        @Override
        public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            return this.intersection.testAab(minX, minY, minZ, maxX, maxY, maxZ);
        }
        // intersectAab: the interface default, as for upstream's lambda.
    }

    private final Matrix4f modelMatrix = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private final Matrix4f viewProjection = new Matrix4f();
    private final Vector3f eyeOffset = new Vector3f();
    private final Vector3d position = new Vector3d();

    private final Viewport[] viewports = new Viewport[2];
    private final PooledFrustum[] frusta = new PooledFrustum[2];
    private int next;
    private @Nullable Viewport lastHandedOut;

    private long reused;
    private long built;
    private long refused;
    private long replacedParts;

    /**
     * Upstream's construction, unchanged (Celeritas ornithe {@code FrustumCullerMixin.sodium$createViewport}): the
     * reference for tests and verify mode.
     */
    public static Viewport reference(float[] projection, float[] modelView, double x, double y, double z) {
        Matrix4f modelMatrix = new Matrix4f().set(modelView);
        Vector3f eyeOffset = new Matrix4f(modelMatrix).invert().transformPosition(new Vector3f());
        Matrix4f viewProjection = new Matrix4f().set(projection)
                .mul(modelMatrix)
                .translate(eyeOffset);
        FrustumIntersection jomlFrustum = new FrustumIntersection(viewProjection, true);
        return new Viewport(jomlFrustum::testAab, new Vector3d(x, y, z).add(eyeOffset));
    }

    /**
     * As {@link #reference}, but the viewport also carries the eye-relative view-projection matrix, which the CPU
     * raster occluder needs ({@code velox.rasterOcclusion}). Never pooled: {@link Viewport#veloxReuse} refuses a
     * viewport with a matrix.
     */
    public static Viewport withMatrix(float[] projection, float[] modelView, double x, double y, double z) {
        Matrix4f modelMatrix = new Matrix4f().set(modelView);
        Vector3f eyeOffset = new Matrix4f(modelMatrix).invert().transformPosition(new Vector3f());
        Matrix4f viewProjection = new Matrix4f().set(projection)
                .mul(modelMatrix)
                .translate(eyeOffset);
        FrustumIntersection jomlFrustum = new FrustumIntersection(viewProjection, true);
        return new Viewport(jomlFrustum::testAab, new Vector3d(x, y, z).add(eyeOffset), viewProjection);
    }

    /**
     * The viewport for this frame.
     *
     * @param projection      the vanilla frustum's projection matrix (column-major, 16 floats)
     * @param modelView       the vanilla frustum's model-view matrix
     * @param x               camera position the vanilla frustum was positioned at
     * @param rendererCurrent the renderer's current viewport ({@code getLastViewport()}), or {@code null}
     */
    public Viewport acquire(float[] projection, float[] modelView, double x, double y, double z, @Nullable Viewport rendererCurrent) {
        // Same operations, in the same order, as reference(), on reused objects.
        this.modelMatrix.set(modelView);
        this.inverse.set(this.modelMatrix).invert().transformPosition(this.eyeOffset.set(0.0f, 0.0f, 0.0f));
        this.viewProjection.set(projection).mul(this.modelMatrix).translate(this.eyeOffset);
        this.position.set(x, y, z).add(this.eyeOffset);

        int slot = this.next;
        this.next = slot ^ 1;

        Viewport candidate = this.viewports[slot];
        Viewport last = this.lastHandedOut;
        Viewport result;

        if (candidate != null && last != null && candidate != last && rendererCurrent == last) {
            PooledFrustum frustum = this.frusta[slot];
            frustum.intersection.set(this.viewProjection, true);
            this.replacedParts += candidate.veloxReuse(frustum, this.position.x, this.position.y, this.position.z);
            this.reused++;
            result = candidate;
        } else {
            if (candidate != null) {
                this.refused++;
            }

            PooledFrustum frustum = new PooledFrustum();
            frustum.intersection.set(this.viewProjection, true);
            result = new Viewport(frustum, this.position);
            this.viewports[slot] = result;
            this.frusta[slot] = frustum;
            this.built++;
        }

        this.lastHandedOut = result;
        return result;
    }

    /**
     * Verify mode: compares the viewport {@link #acquire} just returned with {@link #reference} for the same inputs.
     * Returns {@code null} when they agree, else what differs. The frusta are compared through the matrices they were
     * built from (equal matrices give equal planes) and through a few sample boxes.
     */
    public @Nullable String compareWithReference(Viewport pooled, float[] projection, float[] modelView, double x, double y, double z) {
        Viewport reference = reference(projection, modelView, x, y, z);

        if (!pooled.getTransform().equals(reference.getTransform())) {
            return "camera position";
        }

        if (!pooled.getChunkCoord().equals(reference.getChunkCoord()) || !pooled.getBlockCoord().equals(reference.getBlockCoord())) {
            return "camera coordinates";
        }

        Matrix4f modelMatrix = new Matrix4f().set(modelView);
        Vector3f eyeOffset = new Matrix4f(modelMatrix).invert().transformPosition(new Vector3f());
        Matrix4f viewProjection = new Matrix4f().set(projection).mul(modelMatrix).translate(eyeOffset);

        if (!viewProjection.equals(this.viewProjection)) {
            return "view-projection matrix";
        }

        for (int i = 0; i < 27; i++) {
            float cx = (i % 3 - 1) * 40.0f;
            float cy = (i / 3 % 3 - 1) * 40.0f;
            float cz = (i / 9 - 1) * 40.0f;

            if (pooled.intersectCameraRelativeBox(cx - 8, cy - 8, cz - 8, cx + 8, cy + 8, cz + 8)
                    != reference.intersectCameraRelativeBox(cx - 8, cy - 8, cz - 8, cx + 8, cy + 8, cz + 8)) {
                return "frustum test of a sample box";
            }
        }

        return null;
    }

    /** Viewports re-aimed from the pool. */
    public long reused() {
        return this.reused;
    }

    /** Viewports built new (first frames, or a slot whose reuse could not be proven safe). */
    public long built() {
        return this.built;
    }

    /** Times a slot was not reused because the renderer had not taken the newer viewport. */
    public long refused() {
        return this.refused;
    }

    /** Transforms and coordinate vectors replaced during reuse (the camera moved). */
    public long replacedParts() {
        return this.replacedParts;
    }
}
