package org.taumc.velox.terrain.quad;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

/**
 * Velox (a fork of Celeritas), 2026-12-17: encodes one quad into the 12 words of a {@link QuadRecordChunkVertex}
 * record, and decodes it again the way {@code vertex_format/velox_quad_record.glsl} does (the decoder exists for tests
 * and must stay in step with the shader). Not thread-safe: one instance per encoder.
 */
public final class QuadRecordCodec {
    public static final int WORDS = 12;

    // Positions: a global grid of 2^-GRID_BITS block, origin in quarter blocks, 10-bit offsets with a shift of 0..7
    static final int GRID_BITS = 9;
    static final float GRID_SCALE = 1 << GRID_BITS;
    private static final float POSITION_MIN = -8 * GRID_SCALE;
    private static final float POSITION_MAX = 24 * GRID_SCALE - 1;
    private static final int ORIGIN_BITS = 7;
    private static final int ORIGIN_MAX = (1 << ORIGIN_BITS) - 1;
    private static final int ORIGIN_UNIT_SHIFT = GRID_BITS - 2;
    private static final int ORIGIN_BIAS = 8 << 2;
    private static final int OFFSET_BITS = 10;
    private static final int OFFSET_MAX = (1 << OFFSET_BITS) - 1;
    private static final int MAX_POSITION_SHIFT = 7;

    // Texture coordinates: 20 bits across the atlas, 8-bit offsets with a shift of 0..15
    static final int TEXTURE_BITS = 20;
    static final float TEXTURE_SCALE = 1 << TEXTURE_BITS;
    // The atlas's far edge (1.0) is representable for every corner but the origin; the shader keeps results below 1.0
    private static final int TEXTURE_MAX = 1 << TEXTURE_BITS;
    private static final int TEXTURE_ORIGIN_MAX = (1 << TEXTURE_BITS) - 1;
    static final float TEXTURE_TOP = 0.99999994f;
    private static final int TEXTURE_OFFSET_MAX = 0xFF;
    private static final int MAX_TEXTURE_SHIFT = 15;

    private final int[] px = new int[4], py = new int[4], pz = new int[4];
    private final int[] tu = new int[4], tv = new int[4];
    private final int[] light7 = new int[8];

    /**
     * Fills {@code out[0..11]} with the record of the given quad.
     */
    public void encode(Vertex[] vertices, int materialBits, int sectionIndex, int[] out) {
        // ---- Positions ----
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        for (int i = 0; i < 4; i++) {
            Vertex v = vertices[i];
            int x = quantizePosition(v.x), y = quantizePosition(v.y), z = quantizePosition(v.z);
            this.px[i] = x;
            this.py[i] = y;
            this.pz[i] = z;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }

        int ox = encodeOrigin(minX), oy = encodeOrigin(minY), oz = encodeOrigin(minZ);
        int posShift = choosePositionShift(maxX, maxY, maxZ, ox, oy, oz);

        out[0] = ox | (oy << 7) | (oz << 14) | (posShift << 21) | ((sectionIndex & 0xFF) << 24);

        // ---- Texture coordinates, rounded towards the quad's middle ----
        float uCenter = 0, vCenter = 0;

        for (Vertex v : vertices) {
            uCenter += v.u;
            vCenter += v.v;
        }

        uCenter *= 0.25f * TEXTURE_SCALE;
        vCenter *= 0.25f * TEXTURE_SCALE;

        int minU = Integer.MAX_VALUE, minV = Integer.MAX_VALUE, maxDu = 0, maxDv = 0;

        for (int i = 0; i < 4; i++) {
            this.tu[i] = quantizeTexture(vertices[i].u, uCenter);
            this.tv[i] = quantizeTexture(vertices[i].v, vCenter);
            minU = Math.min(minU, this.tu[i]);
            minV = Math.min(minV, this.tv[i]);
        }

        for (int i = 0; i < 4; i++) {
            maxDu = Math.max(maxDu, this.tu[i] - minU);
            maxDv = Math.max(maxDv, this.tv[i] - minV);
        }

        if (minU > TEXTURE_ORIGIN_MAX || minV > TEXTURE_ORIGIN_MAX) {
            // Only a quad with every corner on the atlas's far edge gets here (it has no area in the atlas)
            minU = Math.min(minU, TEXTURE_ORIGIN_MAX);
            minV = Math.min(minV, TEXTURE_ORIGIN_MAX);
            maxDu = 0;
            maxDv = 0;
            for (int i = 0; i < 4; i++) {
                this.tu[i] = minU;
                this.tv[i] = minV;
            }
        }

        int texShift = chooseTextureShift(Math.max(maxDu, maxDv));
        int uvPairs01 = 0, uvPairs23 = 0;

        for (int i = 0; i < 4; i++) {
            int du = encodeTextureOffset(this.tu[i] - minU, this.tu[i] > uCenter, this.tu[i] < uCenter, texShift, maxDu >> texShift);
            int dv = encodeTextureOffset(this.tv[i] - minV, this.tv[i] > vCenter, this.tv[i] < vCenter, texShift, maxDv >> texShift);
            int pair = du | (dv << 8);

            if (i < 2) {
                uvPairs01 |= pair << (16 * i);
            } else {
                uvPairs23 |= pair << (16 * (i - 2));
            }
        }

        // ---- Color: quad RGB x corner brightness, one alpha ----
        int baseR = 0, baseG = 0, baseB = 0, alphaSum = 0;

        for (Vertex v : vertices) {
            baseR = Math.max(baseR, v.color & 0xFF);
            baseG = Math.max(baseG, (v.color >>> 8) & 0xFF);
            baseB = Math.max(baseB, (v.color >>> 16) & 0xFF);
            alphaSum += (v.color >>> 24) & 0xFF;
        }

        int alpha = (alphaSum + 2) >> 2;
        int baseDot = baseR * baseR + baseG * baseG + baseB * baseB;
        int brightness = 0;

        for (int i = 0; i < 4; i++) {
            int c = vertices[i].color;
            int b;

            if (baseDot == 0) {
                b = 0;
            } else {
                long dot = (long) (c & 0xFF) * baseR + (long) ((c >>> 8) & 0xFF) * baseG + (long) ((c >>> 16) & 0xFF) * baseB;
                b = (int) Math.min(255, Math.round(255.0 * dot / baseDot));
            }

            brightness |= b << (8 * i);
        }

        out[1] = (materialBits & 0xF) | (texShift << 4) | (baseR << 8) | (baseG << 16) | (baseB << 24);

        // ---- Light, 7 bits each: the high 6 in the header, the lowest in the corner word ----
        int[] light7 = this.light7;

        for (int i = 0; i < 4; i++) {
            int light = vertices[i].light;
            light7[i * 2] = encodeLight(light & 0xFF);
            light7[i * 2 + 1] = encodeLight((light >>> 16) & 0xFF);
        }

        out[2] = minU | (lightHigh(light7, 0) << 20);
        out[3] = minV | (lightHigh(light7, 1) << 20);
        out[4] = brightness;
        out[5] = uvPairs01;
        out[6] = uvPairs23;
        out[7] = lightHigh(light7, 2) | (lightHigh(light7, 3) << 12) | (alpha << 24);

        for (int i = 0; i < 4; i++) {
            int x = encodeOffset(this.px[i], ox, posShift);
            int y = encodeOffset(this.py[i], oy, posShift);
            int z = encodeOffset(this.pz[i], oz, posShift);
            out[8 + i] = x | (y << 10) | (z << 20) | ((light7[i * 2] & 1) << 30) | ((light7[i * 2 + 1] & 1) << 31);
        }
    }

    private static int lightHigh(int[] light7, int corner) {
        return (light7[corner * 2] >> 1) | ((light7[corner * 2 + 1] >> 1) << 6);
    }

    static int encodeLight(int value) {
        return Math.min(127, (value + 1) >> 1);
    }

    static int quantizePosition(float value) {
        return Math.round(Math.max(POSITION_MIN, Math.min(POSITION_MAX, value * GRID_SCALE)));
    }

    static int encodeOrigin(int min) {
        return Math.max(0, Math.min(ORIGIN_MAX, (min >> ORIGIN_UNIT_SHIFT) + ORIGIN_BIAS));
    }

    static int originUnits(int origin) {
        return (origin - ORIGIN_BIAS) << ORIGIN_UNIT_SHIFT;
    }

    private static int roundToShift(int value, int shift) {
        return shift == 0 ? value : (value + (1 << (shift - 1))) >> shift;
    }

    static int choosePositionShift(int maxX, int maxY, int maxZ, int ox, int oy, int oz) {
        for (int shift = 0; shift < MAX_POSITION_SHIFT; shift++) {
            if (roundToShift(maxX, shift) - (originUnits(ox) >> shift) <= OFFSET_MAX
                    && roundToShift(maxY, shift) - (originUnits(oy) >> shift) <= OFFSET_MAX
                    && roundToShift(maxZ, shift) - (originUnits(oz) >> shift) <= OFFSET_MAX) {
                return shift;
            }
        }

        return MAX_POSITION_SHIFT;
    }

    static int encodeOffset(int position, int origin, int shift) {
        return Math.max(0, Math.min(OFFSET_MAX, roundToShift(position, shift) - (originUnits(origin) >> shift)));
    }

    static int quantizeTexture(float value, float center) {
        float scaled = value * TEXTURE_SCALE;
        float rounded;

        if (scaled < center) {
            rounded = (float) Math.ceil(scaled);
        } else if (scaled > center) {
            rounded = (float) Math.floor(scaled);
        } else {
            rounded = Math.round(scaled);
        }

        return (int) Math.max(0, Math.min(TEXTURE_MAX, rounded));
    }

    static int chooseTextureShift(int maxOffset) {
        for (int shift = 0; shift < MAX_TEXTURE_SHIFT; shift++) {
            if (((maxOffset + (1 << shift) - 1) >> shift) <= TEXTURE_OFFSET_MAX) {
                return shift;
            }
        }

        return MAX_TEXTURE_SHIFT;
    }

    /**
     * Rounds an offset from the quad's lowest coordinate onto the shift's grid: down for corners past the quad's middle,
     * up for corners before it, so corners never move outward. {@code cap} is the encoded offset of the quad's furthest
     * corner (rounded down), which no corner may pass.
     */
    static int encodeTextureOffset(int offset, boolean pastCenter, boolean beforeCenter, int shift, int cap) {
        int step = 1 << shift;
        int units;

        if (pastCenter) {
            units = offset >> shift;
        } else if (beforeCenter) {
            units = (offset + step - 1) >> shift;
        } else {
            units = (offset + (step >> 1)) >> shift;
        }

        return Math.min(Math.min(TEXTURE_OFFSET_MAX, cap), units);
    }

    // ---- Reference decoder (mirrors velox_quad_record.glsl) ----

    /** {@return the decoded section-relative position of a corner, as {x, y, z}} */
    public static float[] decodePosition(int[] r, int corner) {
        int w0 = r[0];
        int shift = (w0 >>> 21) & 0x7;
        int c = r[8 + corner];
        float[] p = new float[3];

        for (int axis = 0; axis < 3; axis++) {
            int origin = (((w0 >>> (7 * axis)) & 0x7F) - 32) << 7;
            int offset = (c >>> (10 * axis)) & 0x3FF;
            p[axis] = (origin + (offset << shift)) * (1.0f / 512.0f);
        }

        return p;
    }

    /** {@return the decoded atlas coordinates of a corner, as {u, v}} */
    public static float[] decodeTexture(int[] r, int corner) {
        int shift = (r[1] >>> 4) & 0xF;
        int pair = (corner < 2 ? r[5] : r[6]) >>> (16 * (corner & 1));
        int du = pair & 0xFF, dv = (pair >>> 8) & 0xFF;
        int u0 = r[2] & 0xFFFFF, v0 = r[3] & 0xFFFFF;
        return new float[] {
                Math.min(TEXTURE_TOP, (u0 + (du << shift)) * (1.0f / 1048576.0f)),
                Math.min(TEXTURE_TOP, (v0 + (dv << shift)) * (1.0f / 1048576.0f)) };
    }

    /** {@return the decoded color of a corner as normalised {r, g, b, a}} */
    public static float[] decodeColor(int[] r, int corner) {
        float b = ((r[4] >>> (8 * corner)) & 0xFF) / 255.0f;
        return new float[] {
                ((r[1] >>> 8) & 0xFF) / 255.0f * b,
                ((r[1] >>> 16) & 0xFF) / 255.0f * b,
                ((r[1] >>> 24) & 0xFF) / 255.0f * b,
                ((r[7] >>> 24) & 0xFF) / 255.0f };
    }

    /** {@return the decoded light of a corner as {block, sky}, each 0..254} */
    public static int[] decodeLight(int[] r, int corner) {
        int high = switch (corner) {
            case 0 -> r[2] >>> 20;
            case 1 -> r[3] >>> 20;
            default -> r[7] >>> (12 * (corner - 2));
        } & 0xFFF;
        int c = r[8 + corner];
        int block = (((high & 0x3F) << 1) | ((c >>> 30) & 1)) << 1;
        int sky = ((((high >>> 6) & 0x3F) << 1) | ((c >>> 31) & 1)) << 1;
        return new int[] { block, sky };
    }

    public static int decodeMaterial(int[] r) {
        return r[1] & 0xF;
    }

    public static int decodeSection(int[] r) {
        return r[0] >>> 24;
    }
}
