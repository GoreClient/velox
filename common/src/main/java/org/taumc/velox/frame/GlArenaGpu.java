package org.taumc.velox.frame;

import java.nio.ByteBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * The {@link ArenaGpu} on Celeritas's LWJGL service (LWJGL 2 and 3). T1 and T2 bind the arena's buffer to
 * GL_COPY_WRITE_BUFFER, which vanilla 1.8.9 never uses, and unbind it afterwards; T3 (GL 2.1, no copy targets) binds
 * GL_ARRAY_BUFFER and puts back the previous binding. Only call it outside Celeritas's managed code (its state tracker
 * caches buffer bindings while active). Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
final class GlArenaGpu implements ArenaGpu {
    private static final int GL_ARRAY_BUFFER = 0x8892;
    private static final int GL_ARRAY_BUFFER_BINDING = 0x8894;
    private static final int GL_COPY_WRITE_BUFFER = 0x8F37;
    private static final int GL_STREAM_DRAW = 0x88E0;
    private static final int GL_MAP_WRITE_BIT = 0x0002;
    private static final int GL_MAP_INVALIDATE_RANGE_BIT = 0x0004;
    private static final int GL_MAP_FLUSH_EXPLICIT_BIT = 0x0010;
    private static final int GL_MAP_UNSYNCHRONIZED_BIT = 0x0020;
    private static final int GL_MAP_PERSISTENT_BIT = 0x0040;
    private static final int GL_MAP_COHERENT_BIT = 0x0080;
    private static final int GL_SYNC_GPU_COMMANDS_COMPLETE = 0x9117;
    private static final int GL_SYNC_FLUSH_COMMANDS_BIT = 0x0001;
    private static final int GL_ALREADY_SIGNALED = 0x911A;
    private static final int GL_TIMEOUT_EXPIRED = 0x911B;
    private static final int GL_CONDITION_SATISFIED = 0x911C;

    private final ArenaTier tier;

    GlArenaGpu(ArenaTier tier) {
        this.tier = tier;
    }

    @Override
    public int createBuffer(long size, ArenaTier tier) {
        int buffer = LWJGL.glGenBuffers();

        if (tier == ArenaTier.PERSISTENT) {
            LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
            LWJGL.glBufferStorage(GL_COPY_WRITE_BUFFER, size,
                    GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT);
            LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        } else if (tier == ArenaTier.MAP_RANGE) {
            LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
            LWJGL.glBufferData(GL_COPY_WRITE_BUFFER, size, GL_STREAM_DRAW);
            LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        } else {
            int previous = LWJGL.glGetInteger(GL_ARRAY_BUFFER_BINDING);
            LWJGL.glBindBuffer(GL_ARRAY_BUFFER, buffer);
            LWJGL.glBufferData(GL_ARRAY_BUFFER, size, GL_STREAM_DRAW);
            LWJGL.glBindBuffer(GL_ARRAY_BUFFER, previous);
        }

        return buffer;
    }

    @Override
    public long mapPersistent(int buffer, long size) {
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
        ByteBuffer mapping = LWJGL.glMapBufferRange(GL_COPY_WRITE_BUFFER, 0, size,
                GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT);
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        return mapping == null ? 0 : LWJGL.memAddress(mapping);
    }

    @Override
    public long mapRange(int buffer, long offset, long length) {
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);
        ByteBuffer mapping = LWJGL.glMapBufferRange(GL_COPY_WRITE_BUFFER, offset, length, GL_MAP_WRITE_BIT
                | GL_MAP_INVALIDATE_RANGE_BIT | GL_MAP_FLUSH_EXPLICIT_BIT | GL_MAP_UNSYNCHRONIZED_BIT);
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
        return mapping == null ? 0 : LWJGL.memAddress(mapping);
    }

    @Override
    public void flushAndUnmap(int buffer, long flushLength) {
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, buffer);

        if (flushLength > 0) {
            LWJGL.glFlushMappedBufferRange(GL_COPY_WRITE_BUFFER, 0, flushLength); // relative to the mapping
        }

        LWJGL.glUnmapBuffer(GL_COPY_WRITE_BUFFER);
        LWJGL.glBindBuffer(GL_COPY_WRITE_BUFFER, 0);
    }

    @Override
    public void respecify(int buffer, long size, long data) {
        int previous = LWJGL.glGetInteger(GL_ARRAY_BUFFER_BINDING);
        LWJGL.glBindBuffer(GL_ARRAY_BUFFER, buffer);
        LWJGL.glBufferData(GL_ARRAY_BUFFER, size, data, GL_STREAM_DRAW);
        LWJGL.glBindBuffer(GL_ARRAY_BUFFER, previous);
    }

    @Override
    public long fence() {
        return LWJGL.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
    }

    @Override
    public int waitFence(long fence, long timeoutNanos) {
        int result = LWJGL.glClientWaitSync(fence, GL_SYNC_FLUSH_COMMANDS_BIT, timeoutNanos);

        if (result == GL_ALREADY_SIGNALED || result == GL_CONDITION_SATISFIED) {
            return SIGNALED;
        }

        return result == GL_TIMEOUT_EXPIRED ? TIMEOUT : FAILED;
    }

    @Override
    public void deleteFence(long fence) {
        LWJGL.glDeleteSync(fence);
    }

    @Override
    public void deleteBuffer(int buffer) {
        LWJGL.glDeleteBuffers(buffer);
    }

    @Override
    public long allocateCpu(long size) {
        return LWJGL.nmemAlloc(size);
    }

    @Override
    public void freeCpu(long address) {
        LWJGL.nmemFree(address);
    }

    @Override
    public String toString() {
        return "GlArenaGpu[" + this.tier + "]";
    }
}
