package org.taumc.velox.vulkan;

import org.apache.logging.log4j.LogManager;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * How long new sections fade in. With OpenGL, Gore Client changes the length with mixins on classes the Vulkan
 * renderer does not use, so this asks the client's setting directly. Without the client the pass decides, as upstream.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
final class VkChunkFade {
    private static final MethodHandle CLIENT = find();

    private VkChunkFade() {
    }

    private static MethodHandle find() {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("gg.gore.client.performance.RenderOptions"),
                    "terrainFadeDuration", MethodType.methodType(int.class, int.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            LogManager.getLogger("Velox").info("Velox: chunk fade follows the renderer's own setting ({})", e.toString());
            return null;
        }
    }

    /** {@return milliseconds, 0 for no fade} */
    static int millis(TerrainRenderPass pass) {
        int own = pass.chunkFadeInDurationMs();

        if (CLIENT == null) {
            return own;
        }

        try {
            return Math.max(0, (int) CLIENT.invokeExact(own));
        } catch (Throwable e) {
            throw new IllegalStateException("RenderOptions.terrainFadeDuration failed", e);
        }
    }
}
