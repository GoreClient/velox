package org.taumc.velox.platform;

/** Who made the GPU (or the software renderer) behind the GL context. Velox, 2026-12-17. */
public enum GpuVendor {
    NVIDIA("NVIDIA"),
    AMD("AMD"),
    INTEL("Intel"),
    APPLE("Apple"),
    /** Microsoft's Direct3D 12 mapping layer (Windows on ARM, or no native driver). */
    D3D12_LAYER("D3D12 layer"),
    /** A CPU rasterizer: GDI Generic, Microsoft Basic Render Driver, llvmpipe, softpipe, SwiftShader. */
    SOFTWARE("software"),
    OTHER("other");

    private final String displayName;

    GpuVendor(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return this.displayName;
    }
}
