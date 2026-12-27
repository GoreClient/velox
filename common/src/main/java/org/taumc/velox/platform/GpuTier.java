package org.taumc.velox.platform;

/**
 * Velox's three capability tiers. A tier is picked
 * once at startup and shown on F3. It is a label for bug reports and benchmark grouping, and a place for per-tier
 * defaults; every feature still checks its own requirements. Velox, 2026-12-17.
 */
public enum GpuTier {
    /** Missing base-vertex draws or {@code gpu_shader4}: Celeritas' terrain renderer can't run properly. */
    BELOW_FLOOR("below floor"),
    /** The Celeritas floor on a legacy or old context (macOS 2.1, old drivers). */
    T1_LEGACY("T1 legacy"),
    /** GL 3.3: timestamps, samplers, texture buffers. */
    T2_CLASSIC("T2 classic"),
    /** GL 4.5 with buffer storage, multi-draw indirect, base instance and compute. */
    T3_MODERN("T3 modern");

    private final String displayName;

    GpuTier(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return this.displayName;
    }

    public static GpuTier classify(GlFeatures f) {
        if (!f.hasBaseVertex() || !f.hasGpuShader4()) {
            return BELOW_FLOOR;
        }

        if (f.atLeast(4, 5) && (f.bufferStorage() || f.atLeast(4, 4)) && (f.multiDrawIndirect() || f.atLeast(4, 3))
                && (f.baseInstance() || f.atLeast(4, 2))) {
            return T3_MODERN;
        }

        if (f.atLeast(3, 3)) {
            return T2_CLASSIC;
        }

        return T1_LEGACY;
    }
}
