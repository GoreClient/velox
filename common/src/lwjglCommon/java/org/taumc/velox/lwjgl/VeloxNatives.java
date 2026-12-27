package org.taumc.velox.lwjgl;

import java.util.List;

/**
 * GL and OS calls Velox needs that Celeritas' {@code LWJGLService} doesn't cover, behind the same LWJGL 2/3 split.
 * Kept separate from {@code LWJGLService} so Velox doesn't have to change that upstream interface.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Every GL method needs a current context. Nothing here throws for a missing feature: callers check the
 * {@code has*} methods first.</p>
 */
public interface VeloxNatives {
    VeloxNatives INSTANCE = VeloxNativesProvider.create();

    // ===================== TIMER QUERIES =====================

    /** {@code glQueryCounter(GL_TIMESTAMP)}: GL 3.3 or ARB_timer_query. False on macOS' EXT_timer_query-only contexts. */
    boolean hasTimestampQueries();

    /** Records the GPU time at which all earlier commands finish into query object {@code id}. */
    void queryTimestamp(int id);

    /** {@code GL_QUERY_RESULT_AVAILABLE}: reading the result now won't stall. */
    boolean isQueryResultAvailable(int id);

    /** The 64-bit result ({@code GL_QUERY_RESULT}). Stalls if not available, so check first. */
    long getQueryResult64(int id);

    // ===================== PROGRAM BINARIES AND PARALLEL COMPILE (Velox round 3, B9) =====================

    /**
     * Whether program binaries can be read back and loaded: GL 4.1 or {@code ARB_get_program_binary}, and the driver
     * reports at least one binary format.
     */
    default boolean hasProgramBinaries() {
        return false;
    }

    /** {@code glProgramParameteri(program, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE)}; call before linking. */
    default void setProgramBinaryRetrievable(int program) {
    }

    /** The linked program's binary ({@code glGetProgramBinary}), or null when it has none. */
    default ProgramBinary getProgramBinary(int program) {
        return null;
    }

    /**
     * {@code glProgramBinary}: loads a binary into a fresh program object. The caller checks {@code GL_LINK_STATUS}
     * afterwards: drivers reject binaries from another driver version.
     */
    default void loadProgramBinary(int program, int format, byte[] data) {
    }

    /**
     * Lets the driver compile shaders on its own threads ({@code glMaxShaderCompilerThreadsKHR/ARB(0xFFFFFFFF)}).
     *
     * @return whether KHR_ or ARB_parallel_shader_compile is present (and the call was made)
     */
    default boolean enableParallelShaderCompile() {
        return false;
    }

    /**
     * {@code GL_COMPLETION_STATUS_KHR} of a shader or program: false while the driver is still compiling or linking
     * it. Always true without parallel shader compile, meaning "a status query may block".
     */
    default boolean isCompileComplete(int object, boolean program) {
        return true;
    }

    /** A program binary and the driver-specific format it is in. */
    record ProgramBinary(int format, byte[] data) {
    }

    // ===================== WINDOWS (no-ops elsewhere and on LWJGL 2) =====================

    /**
     * Opts the process out of Windows' EcoQoS ("efficiency mode"), which can lower CPU clocks or move threads to
     * efficiency cores: {@code SetProcessInformation(ProcessPowerThrottling)} with ControlMask EXECUTION_SPEED and
     * StateMask 0.
     *
     * @return 1 done, 0 refused by Windows (e.g. before Windows 10 1709), -1 not available here
     */
    default int optOutOfEcoQos() {
        return -1;
    }

    /** {@code timeBeginPeriod(1)}, so sleeps wake within about 1 ms. Kept for the life of the process. */
    default boolean raiseTimerResolution() {
        return false;
    }

    /** @return 1 on battery, 0 on mains, -1 unknown or not available ({@code GetSystemPowerStatus}) */
    default int powerSource() {
        return -1;
    }

    /** The GPUs Windows lists (DXGI), or null when that isn't available. */
    default List<GpuAdapter> listGpuAdapters() {
        return null;
    }

    /**
     * A high-resolution waitable timer ({@code CreateWaitableTimerExW(CREATE_WAITABLE_TIMER_HIGH_RESOLUTION)}), for one
     * thread's waits. Kept for the life of the process.
     *
     * @return its handle, or 0 when Windows refuses it (before Windows 10 1803) or it isn't available here
     */
    default long createHighResolutionTimer() {
        return 0L;
    }

    /**
     * Sleeps on a timer from {@link #createHighResolutionTimer()} ({@code SetWaitableTimer} with a relative due time,
     * then {@code WaitForSingleObject}).
     *
     * @return false when a call failed (nothing was waited, or not all of it)
     */
    default boolean waitOnTimer(long timer, long nanos) {
        return false;
    }

    // ===================== WINDOW (GLFW under Pylon or another LWJGL 3 backend; no-ops on LWJGL 2) =====================

    /**
     * {@code glfwSetInputMode(window, GLFW_RAW_MOUSE_MOTION, on)} on the window whose context is current. GLFW applies it
     * whenever the cursor is captured ({@code GLFW_CURSOR_DISABLED}).
     *
     * @return 1 set, 0 not supported (GLFW before 3.3, or the platform has no raw input) or no GLFW window is current,
     * -1 not available here
     */
    default int setRawMouseMotion(boolean on) {
        return -1;
    }

    /** Whether the current context allows a negative swap interval ({@code WGL_/GLX_EXT_swap_control_tear}), via GLFW. */
    default boolean hasAdaptiveVsync() {
        return false;
    }

    /** {@code glfwSwapInterval(interval)} on the current context. @return false when no GLFW window is current */
    default boolean setSwapInterval(int interval) {
        return false;
    }

    /**
     * {@code glfwWindowHint(GLFW_CONTEXT_NO_ERROR, on)}: applies to the next window GLFW creates. GLFW ignores it where
     * the platform lacks {@code *_ARB_create_context_no_error}.
     *
     * @return 1 set, -1 no GLFW here
     */
    default int hintNoErrorContext(boolean on) {
        return -1;
    }

    /**
     * Whether the current context was made with {@code GL_CONTEXT_FLAG_NO_ERROR_BIT_KHR} (GL 3.0+ context flags).
     *
     * @return 1 yes, 0 no, -1 can't tell (before GL 3.0, or not available here)
     */
    default int isNoErrorContext() {
        return -1;
    }

    /**
     * Opens a session with NVIDIA's driver settings (NVAPI DRS) with the current settings loaded, or returns null when
     * NVAPI isn't available (not Windows, no NVIDIA driver, 32-bit Java, LWJGL 2). Close it after use.
     */
    default NvidiaDrs openNvidiaDrs() {
        return null;
    }

    // ===================== DXGI PRESENTATION (Velox round 3, B11; research) =====================

    /**
     * Makes a flip-model DXGI swap chain for the window of the current GL context, shared with GL through
     * WGL_NV_DX_interop2. Null when this backend can't (LWJGL 2, not Windows, 32-bit Java). Render thread only.
     *
     * @param maxFrameLatency DXGI's maximum frame latency, or 0 to leave its default
     * @throws DxgiPresenter.Failure with the step that failed (no interop extension, D3D 11 or DXGI 1.2 missing, the
     *                               swap chain refused, GL and D3D on different GPUs, ...)
     */
    default DxgiPresenter openDxgiPresenter(int maxFrameLatency) throws DxgiPresenter.Failure {
        return null;
    }

    /** One DXGI adapter. {@code software} marks Microsoft's Basic Render Driver and the like. */
    record GpuAdapter(String name, int vendorId, int deviceId, long dedicatedVideoMemory, boolean software) {
    }
}
