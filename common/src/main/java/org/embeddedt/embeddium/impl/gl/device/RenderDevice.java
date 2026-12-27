// Modified by Velox (a fork of Celeritas), 2026-12-24: no OpenGL device in the Vulkan renderer (-Dgore.vulkan=true).
package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.functions.DeviceFunctions;

public interface RenderDevice {
    RenderDevice INSTANCE = org.taumc.velox.vulkan.VkMode.ACTIVE
            ? new org.taumc.velox.vulkan.VkRenderDevice() : new GLRenderDevice();

    CommandList createCommandList();

    static void enterManagedCode() {
        RenderDevice.INSTANCE.makeActive();
    }

    static void exitManagedCode() {
        RenderDevice.INSTANCE.makeInactive();
    }

    void makeActive();
    void makeInactive();

    DeviceFunctions getDeviceFunctions();

    GlDriverInfo getDriverInfo();
}
