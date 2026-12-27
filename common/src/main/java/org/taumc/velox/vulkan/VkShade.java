package org.taumc.velox.vulkan;

import org.taumc.velox.fullscreen.ShadedVignette;

/**
 * The vignette while the world is drawn, on the Vulkan engine: it knows every draw's blending by itself.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-25 for Gore Client.</p>
 */
public final class VkShade implements ShadedVignette.Engine {
    @Override
    public void begin(float r, float g, float b, int texture, int width, int height) {
        VkTerrain.shade(texture, r, g, b, width, height);
    }

    @Override
    public boolean end() {
        return VkTerrain.unshade();
    }
}
