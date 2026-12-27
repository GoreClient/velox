package org.taumc.velox.timing;

/**
 * Named CPU/GPU spans for the parts of the frame outside terrain (plan B7's pass list: sky, clouds, entities, block
 * entities, particles, weather, hand, post shader, HUD, screens, the final copy), opened and closed by the front end's
 * timing hooks ({@code -Dvelox.timings}). Terrain setup and the terrain passes (opaque, cutout, translucent) already
 * have their own spans in the terrain renderer.
 *
 * <p>Hooks sit at a method's HEAD and RETURN, so a pass that re-enters itself (or a hook that sees the same pass from
 * two places) is counted once, by its outermost call. {@link #switchTo} closes one pass and opens the next at a section
 * change inside a method (entities to block entities).</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18. Render thread only.</p>
 */
public final class FramePasses {
    public enum Pass {
        SKY("sky"),
        CLOUDS("clouds"),
        ENTITIES("entities"),
        BLOCK_ENTITIES("block entities"),
        PARTICLES("particles"),
        WEATHER("weather"),
        HAND("hand"),
        POST("post shader"),
        HUD("HUD"),
        SCREEN("screen"),
        BLIT("blit");

        final String label;

        Pass(String label) {
            this.label = label;
        }
    }

    /** Where spans go: VeloxTimings in the game, a fake in tests. */
    interface Backend {
        int label(Object key, String name);

        /** @return a token, or -1 when not measured */
        int begin(int label);

        void end(int token);
    }

    private static final Backend TIMINGS = new Backend() {
        @Override
        public int label(Object key, String name) {
            return VeloxTimings.label(key, name);
        }

        @Override
        public int begin(int label) {
            return VeloxTimings.begin(label);
        }

        @Override
        public void end(int token) {
            VeloxTimings.end(token);
        }
    };

    private static final Pass[] PASSES = Pass.values();
    private static Backend backend = TIMINGS;
    private static boolean enabled = VeloxTimings.ENABLED;
    private static final int[] LABELS = new int[PASSES.length];
    private static final int[] TOKENS = new int[PASSES.length];
    private static final int[] DEPTH = new int[PASSES.length];
    private static boolean labelled;

    private FramePasses() {
    }

    private static void ensureLabels() {
        if (!labelled) {
            labelled = true;

            for (Pass pass : PASSES) {
                LABELS[pass.ordinal()] = backend.label(pass, pass.label);
                TOKENS[pass.ordinal()] = -1;
            }
        }
    }

    public static void begin(Pass pass) {
        if (!enabled) {
            return;
        }

        ensureLabels();
        int i = pass.ordinal();

        if (DEPTH[i]++ == 0) {
            TOKENS[i] = backend.begin(LABELS[i]);
        }
    }

    public static void end(Pass pass) {
        if (!enabled) {
            return;
        }

        int i = pass.ordinal();

        if (DEPTH[i] == 0) {
            return; // an end without a begin (a hook that missed): ignore
        }

        if (--DEPTH[i] == 0) {
            backend.end(TOKENS[i]);
            TOKENS[i] = -1;
        }
    }

    /** Closes {@code from} (if open) and opens {@code to}: a section change inside one method. */
    public static void switchTo(Pass from, Pass to) {
        if (!enabled) {
            return;
        }

        int i = from.ordinal();

        if (DEPTH[i] > 0) {
            DEPTH[i] = 1;
            end(from);
        }

        begin(to);
    }

    /** Ends whichever of the two passes is open (the end of a method whose section may have changed). */
    public static void endEither(Pass a, Pass b) {
        end(b);
        end(a);
    }

    /** A new frame: anything left open by a hook that missed is dropped, so one miss can't skew later frames. */
    public static void beginFrame() {
        if (!enabled) {
            return;
        }

        for (int i = 0; i < DEPTH.length; i++) {
            DEPTH[i] = 0;
            TOKENS[i] = -1;
        }
    }

    static void useBackendForTest(Backend fake, boolean on) {
        backend = fake;
        enabled = on;
        labelled = false;

        for (int i = 0; i < DEPTH.length; i++) {
            DEPTH[i] = 0;
            TOKENS[i] = -1;
        }
    }
}
