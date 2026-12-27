package org.taumc.velox.frame;

/**
 * Runs recorded packets: sorts them once, then walks them, binding a program, state block, texture set or geometry
 * only when it differs from the previous packet's (plan cpu-frame #4: "each flush sorts once and runs them through
 * one state tracker"). GL-free: the {@link Target} does the GL calls. State is assumed unknown at the start of every
 * flush (vanilla code may have changed it in between), and {@link Target#finish()} puts back what the caller's own
 * state caches (e.g. vanilla's GlStateManager) believe. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class StateTracker {
    /** What a flush calls; ids are the ones packed into the keys. */
    public interface Target {
        void useProgram(int program);

        void applyState(int stateBlock);

        void bindTextures(int textureSet);

        void bindGeometry(int geometry);

        /** One draw; {@code arenaOffset} and {@code uniformOffset} are -1 when unused. */
        void draw(int mode, int first, int count, int arenaOffset, int instances, int uniformOffset);

        /** End of a flush: restore whatever outside code expects. */
        void finish();
    }

    private final PacketSort sort = new PacketSort();
    private int[] order = new int[64];

    private int program;
    private int state;
    private int textures;
    private int geometry;

    // counts this frame and last frame: binds by kind, draws, flushes
    private final long[] counts = new long[6];
    private final long[] lastFrame = new long[6];

    private static final int PROGRAMS = 0;
    private static final int STATES = 1;
    private static final int TEXTURES = 2;
    private static final int GEOMETRIES = 3;
    private static final int DRAWS = 4;
    private static final int FLUSHES = 5;

    /** Sorts, draws and clears {@code packets}. */
    public void flush(DrawPackets packets, Target target) {
        int n = packets.size;

        if (n == 0) {
            return;
        }

        if (this.order.length < n) {
            this.order = new int[Math.max(n, this.order.length * 2)];
        }

        for (int i = 0; i < n; i++) {
            this.order[i] = i;
        }

        long[] keys = packets.keys;
        this.sort.sort(keys, this.order, n);

        this.program = -1;
        this.state = -1;
        this.textures = -1;
        this.geometry = -1;
        this.counts[FLUSHES]++;

        try {
            int[] data = packets.data;

            for (int i = 0; i < n; i++) {
                long key = keys[i];
                int p = PacketKey.program(key);
                int s = PacketKey.stateBlock(key);
                int t = PacketKey.textureSet(key);
                int g = PacketKey.geometry(key);

                if (p != this.program) {
                    target.useProgram(p);
                    this.program = p;
                    this.counts[PROGRAMS]++;
                }

                if (s != this.state) {
                    target.applyState(s);
                    this.state = s;
                    this.counts[STATES]++;
                }

                if (t != this.textures) {
                    target.bindTextures(t);
                    this.textures = t;
                    this.counts[TEXTURES]++;
                }

                if (g != this.geometry) {
                    target.bindGeometry(g);
                    this.geometry = g;
                    this.counts[GEOMETRIES]++;
                }

                int o = this.order[i] * DrawPackets.STRIDE;
                target.draw(data[o + DrawPackets.MODE], data[o + DrawPackets.FIRST], data[o + DrawPackets.COUNT],
                        data[o + DrawPackets.ARENA_OFFSET], data[o + DrawPackets.INSTANCES],
                        data[o + DrawPackets.UNIFORM_OFFSET]);
                this.counts[DRAWS]++;
            }
        } finally {
            packets.clear();
            target.finish();
        }
    }

    /** Rolls this frame's counts over for F3. */
    public void endFrame() {
        System.arraycopy(this.counts, 0, this.lastFrame, 0, this.counts.length);
        java.util.Arrays.fill(this.counts, 0);
    }

    public String describe() {
        long[] c = this.lastFrame;
        return c[DRAWS] + " draws in " + c[FLUSHES] + " flushes; binds: " + c[PROGRAMS] + " programs, " + c[STATES]
                + " states, " + c[TEXTURES] + " textures, " + c[GEOMETRIES] + " geometry";
    }

    long count(int kind) {
        return this.counts[kind];
    }

    static int kindDraws() {
        return DRAWS;
    }

    static int kindPrograms() {
        return PROGRAMS;
    }

    static int kindStates() {
        return STATES;
    }

    static int kindTextures() {
        return TEXTURES;
    }

    static int kindGeometries() {
        return GEOMETRIES;
    }
}
