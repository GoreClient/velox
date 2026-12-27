package org.taumc.velox;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.device.GlDriverInfo;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.BatchAssembler;
import org.taumc.celeritas.lwjgl.GLExtension;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-16: one log line naming the driver, the GL features Velox's
 * choices depend on and the paths it picked. Paste it into benchmark results so runs can be grouped by hardware tier.
 * {@code -Dvelox.logCapabilities=false} turns it off.
 */
public final class VeloxCapabilities {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static RenderDevice lastReported;

    private VeloxCapabilities() {
    }

    public static synchronized void report(RenderDevice device) {
        if (!VeloxTuning.LOG_CAPABILITIES || device == lastReported) {
            return;
        }

        lastReported = device;

        try {
            LOGGER.info(describe(device));
        } catch (RuntimeException e) {
            // A capability line must never stop the renderer from starting.
            LOGGER.warn("Velox: couldn't describe the GL context", e);
        }
    }

    public static String describe(RenderDevice device) {
        GlDriverInfo info = device.getDriverInfo();

        return "Velox capabilities: vendor=\"" + info.getVendor() + "\" renderer=\"" + info.getRenderer()
                + "\" version=\"" + info.getVersion() + "\" mesa=" + info.isMesa()
                + " gl43=" + LWJGL.isOpenGLVersionSupported(4, 3)
                + " gl44=" + LWJGL.isOpenGLVersionSupported(4, 4)
                + " bufferStorage=" + LWJGL.isExtensionSupported(GLExtension.ARB_buffer_storage)
                + " multiDrawIndirect=" + device.getDeviceFunctions().multiDrawIndirectFunctions().isSupported()
                + " stagingPath=" + (org.taumc.velox.terrain.StagingPathChoice.useMapped(MappedStagingBuffer.isSupported(device), org.taumc.velox.VeloxTerrainTuning.STAGING_PATH) ? "mapped" : "fallback")
                + " multidraw=" + (BatchAssembler.choosesIndirect(device) ? "indirect" : "direct")
                + " multidrawMode=" + VeloxTuning.MULTIDRAW_MODE
                + " uploadBudgetKiB=" + VeloxTuning.UPLOAD_BUDGET_KIB;
    }
}
