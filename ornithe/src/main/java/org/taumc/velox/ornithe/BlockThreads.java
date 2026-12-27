// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-27: chunks built on worker threads on 1.7.10.
package org.taumc.velox.ornithe;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.apache.logging.log4j.LogManager;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder;
import org.taumc.celeritas.impl.render.terrain.compile.PrimitiveChunkBuildContext;

// Drawing a block on 1.7.10 changes values that every thread shares: the size kept in the block itself, the part of the
// anvil being drawn and the one Tessellator. A worker thread has its own copy of each. What the game thread sees stays
// the vanilla fields. Off with -Dvelox.chunkThreads.forceOff=true, and when another mod adds blocks: those may keep more.
public final class BlockThreads {
    private static final boolean WANTED = !Boolean.getBoolean("velox.chunkThreads.forceOff");
    private static boolean checked, allowed;
    // The game thread asks for a block's size all the time. It skips the thread check while no worker exists.
    public static volatile boolean active;
    private static int count;

    // One per worker thread.
    public static final class Local {
        double[][] shapes = new double[512][];
        public int anvilPart;
    }

    // Size of a block before anything was drawn, and its place in the lists of the workers.
    public interface Shaped {
        double[] velox$default();
        int velox$number();
        void velox$remember(int number);
    }

    private BlockThreads() {
    }

    public static synchronized boolean enabled() {
        if (!checked) {
            checked = true;
            allowed = WANTED;
            for (Object o : Block.REGISTRY) {
                if (o != null && !o.getClass().getName().startsWith("net.minecraft.")) {
                    LogManager.getLogger("Velox").info("Chunks are built on the game thread: {} is not one of the game's own blocks", o.getClass().getName());
                    allowed = false;
                    break;
                }
            }
            active = allowed;
        }
        return allowed;
    }

    public static Local here() {
        return Thread.currentThread() instanceof ChunkBuilder.WorkerThread worker
                && worker.embeddium$getGlobalContext() instanceof PrimitiveChunkBuildContext context ? context.blocks : null;
    }

    // Null on any thread but a worker: use the fields of the block.
    public static double[] shape(Block block) {
        if (!active) {
            return null;
        }
        Local local = here();
        return local == null ? null : shape(local, block);
    }

    private static double[] shape(Local local, Block block) {
        Shaped shaped = (Shaped) block;
        int number = shaped.velox$number();
        if (number == 0) {
            number = remember(shaped);
        }
        if (number >= local.shapes.length) {
            local.shapes = java.util.Arrays.copyOf(local.shapes, number * 2);
        }
        double[] shape = local.shapes[number];
        return shape != null ? shape : (local.shapes[number] = shaped.velox$default().clone());
    }

    private static synchronized int remember(Shaped block) {
        if (block.velox$number() == 0) {
            block.velox$remember(++count);
        }
        return block.velox$number();
    }

    // Right after the game made its blocks, before any world exists.
    public static void rememberAll() {
        for (Object o : Block.REGISTRY) {
            if (o instanceof Shaped block) {
                remember(block);
            }
        }
    }

    // The game's own lookup makes a missing block entity and adds it to the world, which only the game thread may do.
    public static BlockEntity blockEntity(WorldChunk chunk, int x, int y, int z) {
        BlockEntity found = (BlockEntity) chunk.blockEntities.get(new BlockPos(x, y, z));
        return found == null || found.isRemoved() ? null : found;
    }

    // On the game thread, before a worker gets the section: make what is missing, and look up how each is drawn once.
    public static void prepare(WorldChunk chunk, int sectionY) {
        var sections = chunk.getSections();
        if (chunk.isEmpty() || sectionY < 0 || sectionY >= sections.length || sections[sectionY] == null || sections[sectionY].isEmpty()) {
            return;
        }
        var section = sections[sectionY];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (section.getBlock(x, y, z).hasBlockEntity()) {
                        BlockEntityRenderDispatcher.INSTANCE.getRenderer(chunk.getBlockEntity(x, sectionY * 16 + y, z));
                    }
                }
            }
        }
    }
}
*///?} else {
public final class BlockThreads {
    private BlockThreads() {
    }
}
//?}
