package org.taumc.velox.ornithe.chunk;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: off-thread chunk decode (-Dvelox.asyncChunkDecode, feature
// "asyncchunks"). Experimental.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.network.packet.s2c.play.WorldChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunksS2CPacket;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkNibbleStorage;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.chunk.AsyncChunkDecoder;
import org.taumc.velox.ornithe.mixin.asyncchunks.WorldChunkInvoker;
import org.taumc.velox.text.TextCacheStats;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// * Decodes full chunk packets on a worker thread with the game's own {@code WorldChunk.update} (MCP {@code fillChunk})
//  * into a detached chunk, and moves the result into the real chunk when the main thread handles the packet.
//  *
//  * <p>Why the result is the same: for a full chunk, vanilla's handler first creates a new, empty chunk
//  * ({@code doPreChunk}) and then decodes into it; the decode overwrites every section in the packet's mask, nulls the
//  * others, copies the biomes, recounts blocks, sets the two "populated" flags and rebuilds the height map, and its only
//  * other step (refreshing block entities) has nothing to do in an empty chunk. Decoding into another empty chunk of the
//  * same world therefore yields the same sections and biomes (assumed from well-known 1.8.9 behaviour; {@code verify} mode
//  * compares them in game). The main thread checks that the real chunk is still empty, moves the sections and biomes in,
//  * sets the two flags and runs the game's own height-map rebuild on it, so that part is exact by construction.</p>
public final class VeloxChunkDecode {
    private static final boolean VERIFY = VeloxFrontendTuning.ASYNC_CHUNK_DECODE == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final int AHEAD = VeloxFrontendTuning.ASYNC_CHUNK_DECODE_AHEAD;
    private static final int TOP_UP_PER_CALL = 16;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Velox chunk decode");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    private static final AsyncChunkDecoder<WorldChunk> DECODER = new AsyncChunkDecoder<>(
            (scratch, data, mask) -> scratch.update(data, mask, true), WORKER, 256);
    private static final TextCacheStats CHECKS = TextCacheStats.create("asyncChunkDecode");

    private static long adopted;
    private static long waited;
    private static long onMainThread;
    private static long checksPassed;

    static {
        VeloxDebugLines.register(VeloxChunkDecode::debugLine);
    }

    // The packet the main thread is handling, and which of its chunks comes next.
    private static AsyncChunkDecoder.Job<WorldChunk>[] current;
    private static int index;

    private VeloxChunkDecode() {
    }

    // At the start of {@code handleWorldChunk}, on either thread.
    @SuppressWarnings("unchecked")
    public static void single(WorldChunkS2CPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();

        if (!minecraft.isOnSameThread()) {
            if (packet.isFull() && packet.getSections() != 0) {
                AsyncChunkDecoder.Job<WorldChunk> job = DECODER.submit(packet.getChunkData(), packet.getSections());

                if (job != null) {
                    DECODER.register(packet, new AsyncChunkDecoder.Job[]{job});
                }
            }

            return;
        }

        beginMain(packet, minecraft.world);
    }

    // At the start of {@code handleWorldChunks}, on either thread.
    @SuppressWarnings("unchecked")
    public static void bulk(WorldChunksS2CPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();

        if (!minecraft.isOnSameThread()) {
            int count = packet.getChunkCount();
            AsyncChunkDecoder.Job<WorldChunk>[] jobs = new AsyncChunkDecoder.Job[count];
            boolean any = false;

            for (int i = 0; i < count; i++) {
                if (packet.getSections(i) != 0) {
                    jobs[i] = DECODER.submit(packet.getData(i), packet.getSections(i));
                    any |= jobs[i] != null;
                }
            }

            if (any) {
                DECODER.register(packet, jobs);
            }

            return;
        }

        beginMain(packet, minecraft.world);
    }

    private static void beginMain(Object packet, World world) {
        current = DECODER.take(packet);
        index = 0;
        topUp(world);
    }

    // At the normal end of either handler (main thread).
    public static void end() {
        current = null;
        index = 0;
    }

    // After the client joins or changes world (main thread): rebuilds the pool for the new world.
    public static void worldChanged() {
        if (Minecraft.getInstance().isOnSameThread()) {
            topUp(Minecraft.getInstance().world);
        }
    }

    private static void topUp(World world) {
        if (world == null) {
            DECODER.reset();
            return;
        }

        WorldChunk head = DECODER.peekPooled();

        if (head != null && head.getWorld() != world) {
            DECODER.reset(); // built for a world that is gone; jobs for its packets are dropped too
        }

        DECODER.topUp(Math.min(AHEAD, DECODER.pooled() + TOP_UP_PER_CALL), () -> new WorldChunk(world, 0, 0));
    }

    // Replaces the handlers' {@code chunk.update(data, mask, full)} call (main thread, in packet order).
    public static void fill(WorldChunk chunk, byte[] data, int mask, boolean full) {
        AsyncChunkDecoder.Job<WorldChunk> job = current != null && index < current.length ? current[index] : null;
        index++;

        if (job == null || !full || job.data != data || job.mask != mask) {
            onMainThread++;
            chunk.update(data, mask, full);
            return;
        }

        if (!job.isDone()) {
            waited++;
        }

        WorldChunk scratch = job.scratch;

        if (!job.await() || scratch.getWorld() != chunk.getWorld() || !isEmpty(chunk)) {
            onMainThread++;
            chunk.update(data, mask, full);
            return;
        }

        if (VERIFY) {
            chunk.update(data, mask, full);
            compare(chunk, scratch);
            return;
        }

        WorldChunkSection[] sections = chunk.getSections();
        System.arraycopy(scratch.getSections(), 0, sections, 0, sections.length);
        byte[] biomes = chunk.getBiomes();
        System.arraycopy(scratch.getBiomes(), 0, biomes, 0, biomes.length);
        chunk.setLightPopulated(true);
        chunk.setTerrainPopulated(true);
        ((WorldChunkInvoker) chunk).velox$populateHeightmap();
        adopted++;
    }

    // A chunk as the constructor leaves it: no sections, biomes all -1 ("unknown"), no block entities.
    private static boolean isEmpty(WorldChunk chunk) {
        for (WorldChunkSection section : chunk.getSections()) {
            if (section != null) {
                return false;
            }
        }

        for (byte biome : chunk.getBiomes()) {
            if (biome != -1) {
                return false;
            }
        }

        return chunk.getBlockEntities().isEmpty();
    }

    private static void compare(WorldChunk vanilla, WorldChunk decoded) {
        String difference = difference(vanilla, decoded);

        if (difference == null) {
            checksPassed++;
        } else {
            CHECKS.check("chunk " + difference, "worker's decode", "vanilla's decode");
        }
    }

    private static String difference(WorldChunk a, WorldChunk b) {
        WorldChunkSection[] sa = a.getSections(), sb = b.getSections();

        for (int j = 0; j < sa.length; j++) {
            if (sa[j] == null || sb[j] == null) {
                if (sa[j] != sb[j]) {
                    return "section " + j + " present in one decode only";
                }

                continue;
            }

            if (sa[j].getOffsetY() != sb[j].getOffsetY() || !Arrays.equals(sa[j].getBlockStates(), sb[j].getBlockStates())) {
                return "section " + j + " blocks";
            }

            if (sa[j].isEmpty() != sb[j].isEmpty() || sa[j].hasRandomTickingBlocks() != sb[j].hasRandomTickingBlocks()) {
                return "section " + j + " block counts";
            }

            if (!sameNibbles(sa[j].getBlockLightStorage(), sb[j].getBlockLightStorage())
                    || !sameNibbles(sa[j].getSkyLightStorage(), sb[j].getSkyLightStorage())) {
                return "section " + j + " light";
            }
        }

        if (!Arrays.equals(a.getBiomes(), b.getBiomes())) {
            return "biomes";
        }

        if (!Arrays.equals(a.getHeightMap(), b.getHeightMap()) || a.getLowestHeight() != b.getLowestHeight()) {
            return "height map";
        }

        if (a.isLightPopulated() != b.isLightPopulated() || a.isTerrainPopulated() != b.isTerrainPopulated()) {
            return "flags";
        }

        return null;
    }

    private static boolean sameNibbles(ChunkNibbleStorage a, ChunkNibbleStorage b) {
        return a == null || b == null ? a == b : Arrays.equals(a.getData(), b.getData());
    }

    private static String debugLine() {
        String line = "Velox asyncChunkDecode: " + adopted + " decoded off-thread (" + waited + " waited), " + onMainThread
                + " on the main thread, " + DECODER.failed() + " failed, pool " + DECODER.pooled() + " (" + DECODER.poolEmpty() + " empty)";
        return VERIFY ? line + ", verify " + (checksPassed + CHECKS.mismatches()) + " checks, " + CHECKS.mismatches() + " mismatches" : line;
    }
}
*///?}
