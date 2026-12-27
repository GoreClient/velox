package org.taumc.velox.lwjgl.lwjgl3;

import org.lwjgl.opengl.ARBGetProgramBinary;
import org.lwjgl.opengl.ARBParallelShaderCompile;
import org.lwjgl.opengl.ARBTimerQuery;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL41C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.KHRNoError;
import org.lwjgl.opengl.KHRParallelShaderCompile;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;

/** LWJGL 3 implementation of {@link VeloxNatives}. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. */
public final class Lwjgl3VeloxNatives implements VeloxNatives {
    private Lwjgl3VeloxNatives() {
    }

    public static VeloxNatives create() {
        return new Lwjgl3VeloxNatives();
    }

    private static boolean core33() {
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL33;
    }

    @Override
    public boolean hasTimestampQueries() {
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL33 || caps.GL_ARB_timer_query;
    }

    @Override
    public void queryTimestamp(int id) {
        if (core33()) {
            GL33C.glQueryCounter(id, GL33C.GL_TIMESTAMP);
        } else {
            ARBTimerQuery.glQueryCounter(id, ARBTimerQuery.GL_TIMESTAMP);
        }
    }

    @Override
    public boolean isQueryResultAvailable(int id) {
        return GL15C.glGetQueryObjecti(id, GL15C.GL_QUERY_RESULT_AVAILABLE) != 0;
    }

    @Override
    public long getQueryResult64(int id) {
        if (core33()) {
            return GL33C.glGetQueryObjectui64(id, GL15C.GL_QUERY_RESULT);
        } else {
            return ARBTimerQuery.glGetQueryObjectui64(id, GL15C.GL_QUERY_RESULT);
        }
    }

    // ===================== PROGRAM BINARIES AND PARALLEL COMPILE =====================

    private static boolean core41() {
        return GL.getCapabilities().OpenGL41;
    }

    @Override
    public boolean hasProgramBinaries() {
        GLCapabilities caps = GL.getCapabilities();

        if (!caps.OpenGL41 && !caps.GL_ARB_get_program_binary) {
            return false;
        }

        return GL11C.glGetInteger(GL41C.GL_NUM_PROGRAM_BINARY_FORMATS) > 0;
    }

    @Override
    public void setProgramBinaryRetrievable(int program) {
        if (core41()) {
            GL41C.glProgramParameteri(program, GL41C.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL11C.GL_TRUE);
        } else {
            ARBGetProgramBinary.glProgramParameteri(program, ARBGetProgramBinary.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL11C.GL_TRUE);
        }
    }

    @Override
    public ProgramBinary getProgramBinary(int program) {
        int length = GL20C.glGetProgrami(program, GL41C.GL_PROGRAM_BINARY_LENGTH);

        if (length <= 0) {
            return null;
        }

        ByteBuffer data = MemoryUtil.memAlloc(length);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer written = stack.mallocInt(1);
            IntBuffer format = stack.mallocInt(1);

            if (core41()) {
                GL41C.glGetProgramBinary(program, written, format, data);
            } else {
                ARBGetProgramBinary.glGetProgramBinary(program, written, format, data);
            }

            int size = Math.min(written.get(0), length);

            if (size <= 0) {
                return null;
            }

            byte[] bytes = new byte[size];
            data.get(0, bytes);
            return new ProgramBinary(format.get(0), bytes);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    @Override
    public void loadProgramBinary(int program, int format, byte[] bytes) {
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);

        try {
            data.put(0, bytes);

            if (core41()) {
                GL41C.glProgramBinary(program, format, data);
            } else {
                ARBGetProgramBinary.glProgramBinary(program, format, data);
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    @Override
    public boolean enableParallelShaderCompile() {
        GLCapabilities caps = GL.getCapabilities();

        if (caps.GL_KHR_parallel_shader_compile) {
            KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(0xFFFFFFFF);
            return true;
        } else if (caps.GL_ARB_parallel_shader_compile) {
            ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(0xFFFFFFFF);
            return true;
        }

        return false;
    }

    @Override
    public boolean isCompileComplete(int object, boolean program) {
        GLCapabilities caps = GL.getCapabilities();

        if (!caps.GL_KHR_parallel_shader_compile && !caps.GL_ARB_parallel_shader_compile) {
            return true;
        }

        // GL_COMPLETION_STATUS_KHR and _ARB are the same enum (0x91B1).
        int status = program
                ? GL20C.glGetProgrami(object, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR)
                : GL20C.glGetShaderi(object, KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR);

        return status != GL11C.GL_FALSE;
    }

    private static boolean windows() {
        return Platform.get() == Platform.WINDOWS;
    }

    @Override
    public int optOutOfEcoQos() {
        return windows() ? WindowsCalls.optOutOfEcoQos() : -1;
    }

    @Override
    public boolean raiseTimerResolution() {
        return windows() && WindowsCalls.raiseTimerResolution();
    }

    @Override
    public int powerSource() {
        return windows() ? WindowsCalls.powerSource() : -1;
    }

    @Override
    public List<GpuAdapter> listGpuAdapters() {
        return windows() ? WindowsCalls.listGpuAdapters() : null;
    }

    @Override
    public long createHighResolutionTimer() {
        return windows() ? WindowsCalls.createHighResolutionTimer() : 0L;
    }

    @Override
    public boolean waitOnTimer(long timer, long nanos) {
        return windows() && timer != 0L && WindowsCalls.waitOnTimer(timer, nanos);
    }

    @Override
    public int setRawMouseMotion(boolean on) {
        return GlfwCalls.setRawMouseMotion(on);
    }

    @Override
    public boolean hasAdaptiveVsync() {
        return GlfwCalls.hasSwapControlTear();
    }

    @Override
    public boolean setSwapInterval(int interval) {
        return GlfwCalls.swapInterval(interval);
    }

    @Override
    public org.taumc.velox.lwjgl.NvidiaDrs openNvidiaDrs() {
        return windows() ? NvapiDrs.open() : null;
    }

    @Override
    public org.taumc.velox.lwjgl.DxgiPresenter openDxgiPresenter(int maxFrameLatency)
            throws org.taumc.velox.lwjgl.DxgiPresenter.Failure {
        return windows() ? DxgiInteropPresenter.open(maxFrameLatency) : null;
    }

    @Override
    public int hintNoErrorContext(boolean on) {
        return GlfwCalls.hintNoError(on);
    }

    @Override
    public int isNoErrorContext() {
        GLCapabilities caps = GL.getCapabilities();

        if (!caps.OpenGL30) {
            return -1;
        }

        return (GL11C.glGetInteger(GL30C.GL_CONTEXT_FLAGS) & KHRNoError.GL_CONTEXT_FLAG_NO_ERROR_BIT_KHR) != 0 ? 1 : 0;
    }
}
