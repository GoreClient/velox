package org.taumc.velox.ornithe.render;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: pooled terrain viewport (-Dvelox.viewportPool, feature
// "viewportpool"). Experimental.

//? if >=1.7 {
/*import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.render.ViewportPool;
import org.taumc.velox.text.TextCacheStats;

// * The terrain viewport for {@code FrustumCuller.sodium$createViewport} from {@link ViewportPool}. Render thread only (the
//  * one caller is Celeritas's {@code WorldRendererMixin.updateFrustums}).
public final class VeloxViewports {
    private static final boolean VERIFY = VeloxFrontendTuning.VIEWPORT_POOL == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final ViewportPool POOL = new ViewportPool();
    private static final TextCacheStats CHECKS = TextCacheStats.create("viewportPool");

    static {
        VeloxDebugLines.register(VeloxViewports::debugLine);
    }

    private VeloxViewports() {
    }

    public static Viewport create(float[] projection, float[] modelView, double x, double y, double z) {
        if (org.taumc.velox.VeloxTerrainTuning.RASTER_OCCLUSION) {
            // The raster occluder needs the view-projection matrix, and a viewport with one is never pooled.
            return ViewportPool.withMatrix(projection, modelView, x, y, z);
        }

        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        Viewport viewport = POOL.acquire(projection, modelView, x, y, z, renderer == null ? null : renderer.getLastViewport());

        if (VERIFY) {
            String difference = POOL.compareWithReference(viewport, projection, modelView, x, y, z);

            if (!CHECKS.check("viewport", difference == null ? "same" : difference, "same")) {
                // The renderer gets upstream's viewport; the pooled one is then not the renderer's, so its slot is
                // rebuilt next time.
                return ViewportPool.reference(projection, modelView, x, y, z);
            }
        }

        return viewport;
    }

    private static String debugLine() {
        return "viewportPool: " + POOL.reused() + " reused, " + POOL.built() + " built (" + POOL.refused()
                + " not provably free), " + POOL.replacedParts() + " position parts replaced"
                + (VERIFY ? ", " + CHECKS.checks() + " checked, " + CHECKS.mismatches() + " differ" : "");
    }
}
*///?}
