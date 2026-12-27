package org.taumc.velox.terrain.hiz;

import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.lwjgl.VeloxTerrainGl;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: CPU Hi-Z ({@code -Dvelox.cpuHiZ}). After each depth
 * pyramid build, one small level (at most {@link #MAX_READBACK_WIDTH} texels wide) is read into a pixel buffer behind a
 * fence; a later frame collects it once the fence has passed, without waiting, and publishes an immutable
 * {@link Snapshot}. The section graph search then drops sections hidden behind it (traversal still goes through them).
 *
 * <p>The depth is a frame or two old. A snapshot is only used while the camera is within
 * {@link VeloxTerrainTuning#HIZ_MAX_MOVE_BLOCKS} of where it was drawn and it is younger than
 * {@link VeloxTerrainTuning#HIZ_MAX_AGE_MS}; boxes are grown by the distance moved. Turning the camera doesn't matter:
 * a box outside the old view counts as visible.</p>
 *
 * <p>Untested on a GPU.</p>
 */
public final class CpuHiZ {
    static final int MAX_READBACK_WIDTH = 160;
    private static final int RING = 3;

    private static final int GL_PIXEL_PACK_BUFFER = 0x88EB, GL_PIXEL_PACK_BUFFER_BINDING = 0x88ED, GL_STREAM_READ = 0x88E1;
    private static final int GL_PACK_ALIGNMENT = 0x0D05;
    private static final int GL_SYNC_GPU_COMMANDS_COMPLETE = 0x9117, GL_ALREADY_SIGNALED = 0x911A, GL_CONDITION_SATISFIED = 0x911C;
    private static final int GL_WAIT_FAILED = 0x911D;

    private static volatile @Nullable Snapshot latest;

    private final int[] buffers = new int[RING];
    private final long[] fences = new long[RING];
    private final Pending[] pending = new Pending[RING];
    private long scratch;
    private long scratchSize;

    /** {@return whether this GL context can read the pyramid back without stalling} */
    public static boolean isSupported() {
        return VeloxTerrainGl.INSTANCE.hasDepthPyramid() && VeloxTerrainGl.INSTANCE.hasFences();
    }

    /** What one read-back was taken with. */
    private record Pending(int width, int height, int texelSize, int screenWidth, int screenHeight, float[] viewProjection,
                           double cameraX, double cameraY, double cameraZ, long nanoTime) {
    }

    /** Collects every read-back whose fence has passed (newest wins). Never waits. */
    void collect() {
        Pending newest = null;
        int newestSlot = -1;

        for (int slot = 0; slot < RING; slot++) {
            if (this.fences[slot] == 0) {
                continue;
            }

            int status = LWJGL.glClientWaitSync(this.fences[slot], 0, 0L);

            if (status == GL_WAIT_FAILED) {
                this.release(slot);
                continue;
            }

            if (status != GL_ALREADY_SIGNALED && status != GL_CONDITION_SATISFIED) {
                continue;
            }

            if (newest == null || this.pending[slot].nanoTime() > newest.nanoTime()) {
                if (newestSlot >= 0) {
                    this.release(newestSlot);
                }

                newest = this.pending[slot];
                newestSlot = slot;
            } else {
                this.release(slot);
            }
        }

        if (newest == null) {
            return;
        }

        int count = newest.width() * newest.height();
        long bytes = (long) count * 4L;

        if (this.scratchSize < bytes) {
            if (this.scratch != 0) {
                LWJGL.nmemFree(this.scratch);
            }

            this.scratch = LWJGL.nmemAlloc(bytes);
            this.scratchSize = bytes;
        }

        int previous = LWJGL.glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        LWJGL.glBindBuffer(GL_PIXEL_PACK_BUFFER, this.buffers[newestSlot]);
        VeloxTerrainGl.INSTANCE.getBufferSubData(GL_PIXEL_PACK_BUFFER, 0L, bytes, this.scratch);
        LWJGL.glBindBuffer(GL_PIXEL_PACK_BUFFER, previous);
        this.release(newestSlot);

        float[] base = new float[count];

        for (int i = 0; i < count; i++) {
            base[i] = LWJGL.memGetFloat(this.scratch + (long) i * 4L);
        }

        DepthPyramid pyramid = DepthPyramid.build(base, newest.width(), newest.height(), newest.texelSize(),
                newest.screenWidth(), newest.screenHeight());
        if (latest == null) {
            org.apache.logging.log4j.LogManager.getLogger("Velox").info("Velox: CPU Hi-Z read back {}x{}", newest.width(), newest.height());
        }
        latest = new Snapshot(newest.viewProjection(), newest.cameraX(), newest.cameraY(), newest.cameraZ(), pyramid, newest.nanoTime());
    }

    /** Starts reading back the coarse level of a pyramid that was just built, if a ring slot is free. */
    void issue(GpuDepthPyramid source) {
        int slot = -1;

        for (int i = 0; i < RING; i++) {
            if (this.fences[i] == 0) {
                slot = i;
                break;
            }
        }

        if (slot < 0) {
            return;
        }

        int level = 0;

        while (level < source.levelCount() - 1 && source.levelWidth(level) > MAX_READBACK_WIDTH) {
            level++;
        }

        int width = source.levelWidth(level), height = source.levelHeight(level);
        long bytes = (long) width * height * 4L;

        if (this.buffers[slot] == 0) {
            this.buffers[slot] = LWJGL.glGenBuffers();
        }

        int previous = LWJGL.glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        LWJGL.glBindBuffer(GL_PIXEL_PACK_BUFFER, this.buffers[slot]);
        LWJGL.glBufferData(GL_PIXEL_PACK_BUFFER, bytes, GL_STREAM_READ);
        LWJGL.glPixelStorei(GL_PACK_ALIGNMENT, 4);
        source.bindLevelForReading(level);
        VeloxTerrainGl.INSTANCE.readPixelsToPackBuffer(0, 0, width, height, GpuDepthPyramid.GL_RED, GpuDepthPyramid.GL_FLOAT, 0L);
        LWJGL.glBindBuffer(GL_PIXEL_PACK_BUFFER, previous);

        this.fences[slot] = LWJGL.glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        this.pending[slot] = new Pending(width, height, 2 << level, source.screenWidth(), source.screenHeight(),
                source.viewProjection().clone(), source.cameraX(), source.cameraY(), source.cameraZ(), System.nanoTime());
    }

    private void release(int slot) {
        if (this.fences[slot] != 0) {
            LWJGL.glDeleteSync(this.fences[slot]);
            this.fences[slot] = 0;
        }

        this.pending[slot] = null;
    }

    void delete() {
        for (int slot = 0; slot < RING; slot++) {
            this.release(slot);

            if (this.buffers[slot] != 0) {
                LWJGL.glDeleteBuffers(this.buffers[slot]);
                this.buffers[slot] = 0;
            }
        }

        if (this.scratch != 0) {
            LWJGL.nmemFree(this.scratch);
            this.scratch = 0;
            this.scratchSize = 0;
        }

        latest = null;
    }

    /**
     * {@return a query against the newest read-back depth for a search from {@code camera}, or null if there is none,
     * it is too old, or the camera has moved too far}
     */
    public static @Nullable Query query(CameraTransform camera) {
        if (!VeloxTerrainTuning.CPU_HIZ) {
            return null;
        }

        Snapshot snapshot = latest;

        if (snapshot == null || System.nanoTime() - snapshot.nanoTime() > VeloxTerrainTuning.HIZ_MAX_AGE_MS * 1_000_000L) {
            return null;
        }

        double dx = camera.x - snapshot.cameraX(), dy = camera.y - snapshot.cameraY(), dz = camera.z - snapshot.cameraZ();
        double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);

        if (moved > VeloxTerrainTuning.HIZ_MAX_MOVE_BLOCKS) {
            return null;
        }

        return new Query(snapshot, (float) moved);
    }

    /** Read-back depth with what it was drawn with. Immutable. */
    public record Snapshot(float[] viewProjection, double cameraX, double cameraY, double cameraZ, DepthPyramid pyramid,
                           long nanoTime) {
    }

    /** One search's view of a snapshot. Safe to use from the thread running the search. */
    public static final class Query {
        private final Snapshot snapshot;
        private final float grow;

        Query(Snapshot snapshot, float grow) {
            this.snapshot = snapshot;
            this.grow = grow;
        }

        /** {@return true if the 16-block section at these section coordinates is hidden in the read-back depth} */
        public boolean isSectionHidden(int chunkX, int chunkY, int chunkZ) {
            Snapshot s = this.snapshot;
            float minX = (float) ((chunkX << 4) - s.cameraX()) - this.grow;
            float minY = (float) ((chunkY << 4) - s.cameraY()) - this.grow;
            float minZ = (float) ((chunkZ << 4) - s.cameraZ()) - this.grow;
            float size = 16.0f + 2.0f * this.grow;

            return HiZMath.isHidden(s.viewProjection(), minX, minY, minZ, minX + size, minY + size, minZ + size, s.pyramid());
        }
    }
}
