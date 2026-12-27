package org.taumc.velox.terrain.page;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.VanillaLikeChunkVertex;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Velox (a fork of Celeritas), 2026-12-17: writes a region's page slot ({@link RegionSlotSet}) into every vertex of a
 * built mesh before upload ({@code -Dvelox.pageMultidraw}). Together with the region-local section index the vertex
 * already holds (8 bits), the slot names the vertex's section within its page: the "section slot in each vertex".
 *
 * <p>Only bits that the formats leave unused are taken; the shader decodes them when {@code VELOX_PAGE_SLOTS} is
 * defined (see the vertex format includes):</p>
 * <ul>
 *     <li>{@code VANILLA_LIKE} (32 B): bits 3-7 of the material byte (materials use bits 0-2) - 5 bits, 32 regions
 *     per page.</li>
 *     <li>{@code COMPACT} (24 B): bit 3 of the draw parameters (materials use bits 0-2, the field has 4) and bit 15 of
 *     the packed low position bits (positions use bits 0-14) - 2 bits, 4 regions per page.</li>
 *     <li>Anything else (the pulled formats): none, so page multidraw is not used.</li>
 * </ul>
 * Vertices are written in native byte order by the encoders; the patch works on bytes, so it follows that order.
 */
public final class VertexSlotPatcher {
    private VertexSlotPatcher() {
    }

    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    // VANILLA_LIKE: low byte of the int at 24 (draw parameters in its low 16 bits, material in the low byte)
    private static final int VANILLA_MATERIAL_BYTE = LITTLE_ENDIAN ? 24 : 27;

    // COMPACT: low byte of the int at 16 (draw parameters), and the high byte of the short at 6 (packed low bits)
    private static final int COMPACT_PARAMS_BYTE = LITTLE_ENDIAN ? 16 : 19;
    private static final int COMPACT_POSW_HIGH_BYTE = LITTLE_ENDIAN ? 7 : 6;

    /** {@return how many slot bits a vertex of this type can carry (0 = page multidraw unsupported)} */
    public static int slotBits(ChunkVertexType type) {
        if (type instanceof VanillaLikeChunkVertex) {
            return 5;
        } else if (type instanceof CompactChunkVertex) {
            return 2;
        }

        return 0;
    }

    /** Writes {@code slot} into every whole vertex in {@code data} (from 0 to its limit). */
    public static void patch(ByteBuffer data, ChunkVertexType type, int slot) {
        int bits = slotBits(type);

        if (bits == 0 || slot < 0 || slot >= (1 << bits)) {
            throw new IllegalArgumentException("slot " + slot + " doesn't fit " + type);
        }

        int stride = type.getLayout().vertex().getStride();
        int end = data.limit() - stride;

        if (type instanceof VanillaLikeChunkVertex) {
            int value = slot << 3;

            for (int base = 0; base <= end; base += stride) {
                int index = base + VANILLA_MATERIAL_BYTE;
                data.put(index, (byte) ((data.get(index) & 0x07) | value));
            }
        } else {
            int paramBit = (slot & 1) << 3;
            int posBit = (slot & 2) << 6;

            for (int base = 0; base <= end; base += stride) {
                int params = base + COMPACT_PARAMS_BYTE;
                data.put(params, (byte) ((data.get(params) & ~0x08) | paramBit));

                int posw = base + COMPACT_POSW_HIGH_BYTE;
                data.put(posw, (byte) ((data.get(posw) & 0x7F) | posBit));
            }
        }
    }

    /** {@return the slot stored in the vertex at {@code base}}; for tests and debugging */
    public static int readSlot(ByteBuffer data, ChunkVertexType type, int base) {
        if (type instanceof VanillaLikeChunkVertex) {
            return (data.get(base + VANILLA_MATERIAL_BYTE) & 0xF8) >>> 3;
        }

        return ((data.get(base + COMPACT_PARAMS_BYTE) & 0x08) >>> 3) | ((data.get(base + COMPACT_POSW_HIGH_BYTE) & 0x80) >>> 6);
    }
}
