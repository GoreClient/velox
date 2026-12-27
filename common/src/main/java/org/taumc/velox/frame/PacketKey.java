package org.taumc.velox.frame;

/**
 * The sort key of a draw packet (plan cpu-frame #4), high bits to low: phase 5, order 16, program 8, state block 8,
 * texture set 12, geometry 8 (57 bits; the top 7 stay 0 so signed and unsigned order agree). Packets sort by phase
 * first, then by order (submission sequence in ordered phases, back-to-front distance for translucent ones, 0 for
 * opaque), then by the GL objects they need, so a flush changes state as rarely as it can. Ties keep submission order
 * ({@link PacketSort} is stable). Programs, state blocks, texture sets and geometry are small ids the caller interns,
 * not GL names. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class PacketKey {
    public static final int PHASE_BITS = 5;
    public static final int ORDER_BITS = 16;
    public static final int PROGRAM_BITS = 8;
    public static final int STATE_BITS = 8;
    public static final int TEXTURE_BITS = 12;
    public static final int GEOMETRY_BITS = 8;

    private static final int GEOMETRY_SHIFT = 0;
    private static final int TEXTURE_SHIFT = GEOMETRY_SHIFT + GEOMETRY_BITS;
    private static final int STATE_SHIFT = TEXTURE_SHIFT + TEXTURE_BITS;
    private static final int PROGRAM_SHIFT = STATE_SHIFT + STATE_BITS;
    private static final int ORDER_SHIFT = PROGRAM_SHIFT + PROGRAM_BITS;
    private static final int PHASE_SHIFT = ORDER_SHIFT + ORDER_BITS;

    // Flush phases in vanilla 1.8.9 order (end of the entity pass, then particles, weather, HUD, screens).
    public static final int PHASE_BLOB_SHADOWS = 0;
    public static final int PHASE_ENTITIES_OPAQUE = 1;
    public static final int PHASE_ENTITIES_CUTOUT = 2;
    public static final int PHASE_ENTITIES_GLINT = 3;
    public static final int PHASE_BLOCK_ENTITIES = 4;
    public static final int PHASE_ENTITIES_TRANSLUCENT = 5;
    public static final int PHASE_TAGS_SEE_THROUGH = 6;
    public static final int PHASE_TAGS_DEPTH = 7;
    public static final int PHASE_PARTICLES = 8;
    public static final int PHASE_WEATHER = 9;
    public static final int PHASE_HUD = 10;
    public static final int PHASE_SCREEN = 11;

    private PacketKey() {
    }

    public static long of(int phase, int order, int program, int stateBlock, int textureSet, int geometry) {
        return field(phase, PHASE_BITS, "phase") << PHASE_SHIFT
                | field(order, ORDER_BITS, "order") << ORDER_SHIFT
                | field(program, PROGRAM_BITS, "program") << PROGRAM_SHIFT
                | field(stateBlock, STATE_BITS, "state block") << STATE_SHIFT
                | field(textureSet, TEXTURE_BITS, "texture set") << TEXTURE_SHIFT
                | field(geometry, GEOMETRY_BITS, "geometry") << GEOMETRY_SHIFT;
    }

    private static long field(int value, int bits, String name) {
        if (value < 0 || value >= 1 << bits) {
            throw new IllegalArgumentException(name + " " + value + " does not fit in " + bits + " bits");
        }

        return value;
    }

    public static int phase(long key) {
        return (int) (key >>> PHASE_SHIFT) & ((1 << PHASE_BITS) - 1);
    }

    public static int order(long key) {
        return (int) (key >>> ORDER_SHIFT) & ((1 << ORDER_BITS) - 1);
    }

    public static int program(long key) {
        return (int) (key >>> PROGRAM_SHIFT) & ((1 << PROGRAM_BITS) - 1);
    }

    public static int stateBlock(long key) {
        return (int) (key >>> STATE_SHIFT) & ((1 << STATE_BITS) - 1);
    }

    public static int textureSet(long key) {
        return (int) (key >>> TEXTURE_SHIFT) & ((1 << TEXTURE_BITS) - 1);
    }

    public static int geometry(long key) {
        return (int) (key >>> GEOMETRY_SHIFT) & ((1 << GEOMETRY_BITS) - 1);
    }

    /**
     * The order field for a translucent packet: farther first. {@code distanceSq} is clamped to
     * {@code [0, maxDistanceSq]} and quantised into 16 bits, the farthest getting 0.
     */
    public static int backToFront(float distanceSq, float maxDistanceSq) {
        if (!(maxDistanceSq > 0)) {
            return 0;
        }

        float t = distanceSq / maxDistanceSq;
        t = t != t ? 1 : Math.max(0, Math.min(1, t)); // NaN counts as far
        int max = (1 << ORDER_BITS) - 1;
        return max - Math.round(t * max);
    }
}
