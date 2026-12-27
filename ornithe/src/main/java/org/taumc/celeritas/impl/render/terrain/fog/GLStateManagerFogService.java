// Modified by Velox (a fork of Celeritas), 2026-12-17: getFogColor() reuses one array; fog reads go through Velox's read-back cache.
package org.taumc.celeritas.impl.render.terrain.fog;

import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkFogMode;
import org.taumc.velox.gl.FogReadbackCache;
import org.taumc.velox.ornithe.VeloxGlReadback;

public class GLStateManagerFogService implements FogService {
    public static final GLStateManagerFogService INSTANCE = new GLStateManagerFogService();

    public static float fogColorRed, fogColorGreen, fogColorBlue;

    // Velox: callers copy the colour into a uniform or read one element, and none keeps the array, so it is reused.
    // Every call rewrites all four elements. Render thread only.
    private final float[] fogColor = new float[] { 0.0F, 0.0F, 0.0F, 1.0F };

    @Override
    public float getFogEnd() {
        return VeloxGlReadback.FOG.get(FogReadbackCache.END);
    }

    @Override
    public float getFogStart() {
        return VeloxGlReadback.FOG.get(FogReadbackCache.START);
    }

    @Override
    public float getFogDensity() {
        return VeloxGlReadback.FOG.get(FogReadbackCache.DENSITY);
    }

    @Override
    public int getFogShapeIndex() {
        return 0;
    }

    @Override
    public float getFogCutoff() {
        return getFogEnd();
    }

    @Override
    public float[] getFogColor() {
        float[] color = this.fogColor;
        color[0] = fogColorRed;
        color[1] = fogColorGreen;
        color[2] = fogColorBlue;
        color[3] = 1.0F;
        return color;
    }

    @Override
    public ChunkFogMode getFogMode() {
        // Velox: same reads as before (GL_FOG, then GL_FOG_MODE), remembered within one terrain layer
        if (VeloxGlReadback.FOG.get(FogReadbackCache.ENABLED) == 0.0F) {
            return ChunkFogMode.NONE;
        }
        return ChunkFogMode.fromGLMode((int) VeloxGlReadback.FOG.get(FogReadbackCache.MODE));
    }
}
