package org.taumc.velox.terrain.index;

import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.taumc.velox.VeloxTerrainTuning;

import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Velox (a fork of Celeritas), 2026-12-17: 16-bit indices for unsorted terrain draws ({@code -Dvelox.u16Indices}).
 *
 * <p>Unsorted passes draw every run from the shared sequential index buffer with a base vertex, so a draw's largest
 * index is its own vertex count minus one. A batch whose longest command stays under 65,535 vertices is drawn from a
 * 16-bit copy of the shared buffer (half the index memory and index fetch); any longer command keeps the whole batch
 * on 32-bit indices. Index 0xFFFF is never produced, so a primitive-restart setting left on elsewhere can't cut a
 * quad. Sorted passes keep 32-bit indices: their index data is written per section by the sorter.</p>
 */
public final class ShortIndices {
    /** The largest index a 16-bit buffer holds: one below 0xFFFF, the fixed primitive-restart index. */
    public static final int MAX_INDEX = 0xFFFE;

    private ShortIndices() {
    }

    /** {@return the most primitives a 16-bit shared buffer holds for this primitive type} */
    public static int maxPrimitives(ChunkPrimitiveType type) {
        return (MAX_INDEX + 1) / type.getVerticesPerPrimitive();
    }

    /** {@return the largest per-command element count a 16-bit draw can take} */
    public static int maxElements(ChunkPrimitiveType type) {
        return maxPrimitives(type) * type.getIndexBufferElementsPerPrimitive();
    }

    /** {@return whether a batch of this pass whose longest command has {@code maxElementCount} elements uses 16-bit indices} */
    public static boolean applies(TerrainRenderPass pass, int maxElementCount) {
        return VeloxTerrainTuning.U16_INDICES
                && !pass.isSorted()
                && !org.taumc.velox.terrain.page.VeloxPages.usesSlots(pass)
                && fits(pass.primitiveType(), maxElementCount);
    }

    static boolean fits(ChunkPrimitiveType type, int maxElementCount) {
        return maxElementCount > 0 && maxElementCount <= maxElements(type);
    }

    /** Copies {@code count} 32-bit indices into 16-bit ones; every value must be at most {@link #MAX_INDEX}. */
    public static void narrow(IntBuffer source, ShortBuffer target, int count) {
        for (int i = 0; i < count; i++) {
            int index = source.get(i);

            if ((index & ~0xFFFF) != 0 || index > MAX_INDEX) {
                throw new IllegalArgumentException("Index " + index + " doesn't fit in 16 bits");
            }

            target.put(i, (short) index);
        }
    }

    /** The tessellation of a region drawn with the 16-bit shared buffer, cached beside the pass's normal one. */
    public record Key(TerrainRenderPass.TessellationKey base) {
    }
}
