package org.taumc.velox.frame;

/**
 * The GL calls a {@link FrameArena} makes, behind an interface so the allocation and fence logic can be tested without
 * a GL context. {@link GlArenaGpu} is the real one. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public interface ArenaGpu {
    /** {@link #waitFence} results. */
    int SIGNALED = 0;
    int TIMEOUT = 1;
    int FAILED = 2;

    /** A new buffer of {@code size} bytes for {@code tier} (T1: immutable storage, mappable, persistent, coherent). */
    int createBuffer(long size, ArenaTier tier);

    /** T1: maps the whole buffer for writing, persistently. 0 on failure. */
    long mapPersistent(int buffer, long size);

    /** T2: maps {@code [offset, offset + length)} for writing: unsynchronised, range invalidated, explicit flush. */
    long mapRange(int buffer, long offset, long length);

    /** T2: flushes the first {@code flushLength} bytes of the current mapping and unmaps it. */
    void flushAndUnmap(int buffer, long flushLength);

    /** T3: re-specifies (orphans) the buffer with {@code size} bytes copied from {@code data}. */
    void respecify(int buffer, long size, long data);

    /** {@code glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE)}. */
    long fence();

    /** {@code glClientWaitSync} with the flush bit: {@link #SIGNALED}, {@link #TIMEOUT} or {@link #FAILED}. */
    int waitFence(long fence, long timeoutNanos);

    void deleteFence(long fence);

    void deleteBuffer(int buffer);

    /** T3's CPU copy. 0 on failure. */
    long allocateCpu(long size);

    void freeCpu(long address);
}
