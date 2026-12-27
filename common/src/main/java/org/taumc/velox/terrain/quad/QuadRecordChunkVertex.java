package org.taumc.velox.terrain.quad;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexLayout;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: a pulled terrain format of 48 bytes per quad ({@code -Dvelox.quadRecords},
 * see TerrainTuning). VANILLA_LIKE takes 128 bytes per quad, COMPACT 96 and upstream's QUAD_RELATIVE 88.
 *
 * <p>Each quad is one record of 12 words: an 8-word header followed by one word per corner. The vertex shader reads the
 * record through the region's texture buffer ({@code vertex_format/velox_quad_record.glsl}), so it needs texture buffers
 * (GL 3.1 or {@code ARB/EXT_texture_buffer_object}); the front end falls back to an attribute format without them.</p>
 *
 * <p>What is kept, and how precisely ({@link QuadRecordCodec} is the reference encoder and decoder):</p>
 * <ul>
 *     <li>Positions: an origin per quad in quarter blocks from 8 blocks below the section, and per corner three 10-bit
 *     offsets on a global grid of 1/512 block (the same scheme as QUAD_RELATIVE, coarser). Quads up to 1.75 blocks
 *     across keep the full grid; larger ones shift onto a coarser global grid (1/256, 1/128 ... 1/4 block). Every
 *     1.8.9 model element on the 1/32-block (half-pixel) grid is exact; rotated elements round by at most 1/1024
 *     block. Range [-8, 24) blocks around the section, as QUAD_RELATIVE.</li>
 *     <li>Texture coordinates: a 20-bit atlas origin per quad and per corner two 8-bit offsets with a per-quad shift,
 *     rounded towards the middle of the quad so no corner moves outside the region of the atlas it covers.
 *     Texel-aligned coordinates are exact for any span up to 255 texels and for power-of-two spans.</li>
 *     <li>Color: one RGB color per quad and an 8-bit brightness per corner (corner = color x brightness), plus one alpha
 *     per quad. 1.8.9's vertex colors are a per-block tint times a per-corner shade (face shading x ambient occlusion),
 *     which this represents within about one step of 1/255; colors that differ in hue between corners (smooth biome
 *     blending at borders) are approximated by their projection on the quad color.</li>
 *     <li>Light: block and sky light in steps of 2 (of 0..255; one level is 16), so within 1 of the original.</li>
 *     <li>Material (4 bits) and the region-local section index (8 bits), as QUAD_RELATIVE.</li>
 *     <li>No stored AO correction factor: the shader computes it from the four decoded corner colors, exactly as the
 *     attribute formats precompute it.</li>
 * </ul>
 *
 * <p>Header words: 0 = origin X, Y, Z (7 bits each), position shift (3), section index (8); 1 = material (4), texture
 * shift (4), color R, G, B (8 each); 2 = U origin (20), corner 0 light (12: block 6, sky 6); 3 = V origin (20), corner 1
 * light (12); 4 = brightness of corners 0-3 (8 each); 5 = texture offsets of corners 0 and 1 (U 8, V 8 each); 6 = the
 * same for corners 2 and 3; 7 = corner 2 light (12), corner 3 light (12), alpha (8). Corner word: offsets X, Y, Z (10
 * bits each), then the lowest bit of the corner's block light and of its sky light.</p>
 *
 * <p>Page multidraw (R5) needs spare bits for a region slot; this format has none, so it is used without it.</p>
 */
public final class QuadRecordChunkVertex implements ChunkVertexType {
    public static final int HEADER_STRIDE = 32;
    public static final int CORNER_STRIDE = 4;
    public static final int RECORD_BYTES = HEADER_STRIDE + 4 * CORNER_STRIDE;

    public static final GlVertexFormat HEADER_FORMAT = GlVertexFormat.builder(HEADER_STRIDE)
            .addElement("a_QuadA", 0, GlVertexAttributeFormat.UNSIGNED_INT, 4, false, true)
            .addElement("a_QuadB", 16, GlVertexAttributeFormat.UNSIGNED_INT, 4, false, true)
            .build();

    public static final GlVertexFormat CORNER_FORMAT = GlVertexFormat.builder(CORNER_STRIDE)
            .addElement("a_Corner", 0, GlVertexAttributeFormat.UNSIGNED_INT, 1, false, true)
            .build();

    public static final ChunkVertexLayout LAYOUT = ChunkVertexLayout.withHeader(CORNER_FORMAT, HEADER_FORMAT, 4);

    @Override
    public ChunkVertexLayout getLayout() {
        return LAYOUT;
    }

    @Override
    public String getShaderLibrary() {
        return "sodium:include/vertex_format/velox_quad_record.glsl";
    }

    @Override
    public ChunkVertexEncoder createEncoder() {
        return new Encoder();
    }

    @Override
    public String toString() {
        return "VeloxQuadRecord";
    }

    static final class Encoder implements ChunkVertexEncoder {
        private final QuadRecordCodec codec = new QuadRecordCodec();
        private final int[] words = new int[QuadRecordCodec.WORDS];

        @Override
        public long writePrimitive(long ptr, Material material, Vertex[] vertices, int sectionIndex) {
            if (vertices.length != 4) {
                throw new IllegalArgumentException("Quad records hold quads only, not " + vertices.length + "-vertex primitives");
            }

            int[] words = this.words;
            this.codec.encode(vertices, material.bits(), sectionIndex, words);

            for (int i = 0; i < QuadRecordCodec.WORDS; i++) {
                LWJGL.memPutInt(ptr + (i * 4L), words[i]);
            }

            return ptr + RECORD_BYTES;
        }
    }
}
