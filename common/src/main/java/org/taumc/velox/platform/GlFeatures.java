package org.taumc.velox.platform;

/**
 * The GL version and the handful of extensions Velox's tiers depend on. Velox, 2026-12-17.
 *
 * @param baseVertex      {@code ARB_draw_elements_base_vertex} (core in 3.2)
 * @param gpuShader4      {@code EXT_gpu_shader4} (core in 3.0)
 * @param timerQuery      {@code ARB_timer_query} (core in 3.3); timestamps and per-pass GPU times
 * @param bufferStorage   {@code ARB_buffer_storage} (core in 4.4)
 * @param multiDrawIndirect {@code ARB_multi_draw_indirect} (core in 4.3)
 * @param baseInstance    {@code ARB_base_instance} (core in 4.2)
 * @param sync            {@code ARB_sync} (core in 3.2); fences for frames in flight
 */
public record GlFeatures(int glMajor, int glMinor, boolean baseVertex, boolean gpuShader4, boolean timerQuery,
                         boolean bufferStorage, boolean multiDrawIndirect, boolean baseInstance, boolean sync) {
    /** Features implied by the core version alone, for tests and for contexts whose extensions can't be listed. */
    public static GlFeatures fromCoreVersion(int major, int minor) {
        GlFeatures f = new GlFeatures(major, minor, false, false, false, false, false, false, false);
        return new GlFeatures(major, minor, f.atLeast(3, 2), f.atLeast(3, 0), f.atLeast(3, 3), f.atLeast(4, 4),
                f.atLeast(4, 3), f.atLeast(4, 2), f.atLeast(3, 2));
    }

    public boolean atLeast(int major, int minor) {
        return this.glMajor > major || (this.glMajor == major && this.glMinor >= minor);
    }

    public boolean hasBaseVertex() {
        return this.baseVertex || this.atLeast(3, 2);
    }

    public boolean hasGpuShader4() {
        return this.gpuShader4 || this.atLeast(3, 0);
    }

    public boolean hasTimerQuery() {
        return this.timerQuery || this.atLeast(3, 3);
    }

    public boolean hasSync() {
        return this.sync || this.atLeast(3, 2);
    }

    public String versionString() {
        return this.glMajor + "." + this.glMinor;
    }
}
