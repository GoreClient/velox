package org.taumc.velox.lwjgl.lwjgl2;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBGetProgramBinary;
import org.lwjgl.opengl.ARBTimerQuery;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL41;
import org.lwjgl.opengl.GLContext;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** LWJGL 2 implementation of {@link VeloxNatives}. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. */
public final class Lwjgl2VeloxNatives implements VeloxNatives {
    private Lwjgl2VeloxNatives() {
    }

    public static VeloxNatives create() {
        return new Lwjgl2VeloxNatives();
    }

    private static boolean core33() {
        return GLContext.getCapabilities().OpenGL33;
    }

    @Override
    public boolean hasTimestampQueries() {
        ContextCapabilities caps = GLContext.getCapabilities();
        return caps.OpenGL33 || caps.GL_ARB_timer_query;
    }

    @Override
    public void queryTimestamp(int id) {
        if (core33()) {
            GL33.glQueryCounter(id, GL33.GL_TIMESTAMP);
        } else {
            ARBTimerQuery.glQueryCounter(id, ARBTimerQuery.GL_TIMESTAMP);
        }
    }

    @Override
    public boolean isQueryResultAvailable(int id) {
        return GL15.glGetQueryObjecti(id, GL15.GL_QUERY_RESULT_AVAILABLE) != 0;
    }

    @Override
    public long getQueryResult64(int id) {
        if (core33()) {
            return GL33.glGetQueryObjectui64(id, GL15.GL_QUERY_RESULT);
        } else {
            return ARBTimerQuery.glGetQueryObjectui64(id, GL15.GL_QUERY_RESULT);
        }
    }

    // ===================== PROGRAM BINARIES (LWJGL 2.9 has no parallel-compile bindings) =====================

    private static boolean core41() {
        return GLContext.getCapabilities().OpenGL41;
    }

    @Override
    public boolean hasProgramBinaries() {
        ContextCapabilities caps = GLContext.getCapabilities();

        if (!caps.OpenGL41 && !caps.GL_ARB_get_program_binary) {
            return false;
        }

        return GL11.glGetInteger(GL41.GL_NUM_PROGRAM_BINARY_FORMATS) > 0;
    }

    @Override
    public void setProgramBinaryRetrievable(int program) {
        if (core41()) {
            GL41.glProgramParameteri(program, GL41.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL11.GL_TRUE);
        } else {
            ARBGetProgramBinary.glProgramParameteri(program, ARBGetProgramBinary.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL11.GL_TRUE);
        }
    }

    @Override
    public ProgramBinary getProgramBinary(int program) {
        int length = GL20.glGetProgrami(program, GL41.GL_PROGRAM_BINARY_LENGTH);

        if (length <= 0) {
            return null;
        }

        ByteBuffer data = BufferUtils.createByteBuffer(length);
        IntBuffer written = BufferUtils.createIntBuffer(1);
        IntBuffer format = BufferUtils.createIntBuffer(1);

        if (core41()) {
            GL41.glGetProgramBinary(program, written, format, data);
        } else {
            ARBGetProgramBinary.glGetProgramBinary(program, written, format, data);
        }

        int size = Math.min(written.get(0), length);

        if (size <= 0) {
            return null;
        }

        byte[] bytes = new byte[size];
        data.get(bytes);
        return new ProgramBinary(format.get(0), bytes);
    }

    @Override
    public void loadProgramBinary(int program, int format, byte[] bytes) {
        ByteBuffer data = BufferUtils.createByteBuffer(bytes.length);
        data.put(bytes).flip();

        if (core41()) {
            GL41.glProgramBinary(program, format, data);
        } else {
            ARBGetProgramBinary.glProgramBinary(program, format, data);
        }
    }
}
