package org.taumc.velox;

import java.util.Locale;

/**
 * Switches for Velox's changes to the 1.8.9 (ornithe) front end, read once from JVM system properties
 * ({@code -Dvelox.<name>=<value>}). Kept apart from {@link VeloxTuning} so front-end and core work don't collide.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17.</p>
 */
public final class VeloxFrontendTuning {
    static { VeloxExperimentalProfile.initialize(); }

    private VeloxFrontendTuning() {
    }

    /**
     * Read each fixed-function fog value from GL at most once while one terrain layer is drawn (on by default). Only
     * Celeritas runs between a layer's passes and it never changes fog, so this can't change what is drawn.
     * {@code false} reads every value each time it is asked for, as upstream does.
     */
    public static final boolean LAYER_FOG_MEMO = !"false".equalsIgnoreCase(System.getProperty("velox.layerFogMemo", "true"));

    /**
     * Where terrain gets its matrices and fog state: read back from GL ({@code off}, the default), from Velox's caches
     * ({@code on}, also given as a bare {@code -Dvelox.noGlGet}), or from GL while checking the caches against it
     * ({@code verify}). See {@link NoGlGetMode}.
     */
    public static final NoGlGetMode NO_GL_GET = NoGlGetMode.parse(System.getProperty("velox.noGlGet"));

    /**
     * With {@code -Dvelox.noGlGet=on}: every this many frames, one frame reads from GL anyway and compares (the first
     * frame always does). Any difference turns the caches off for the rest of the session. 0 never checks.
     */
    public static final int NO_GL_GET_CHECK_INTERVAL = Math.max(0, Integer.getInteger("velox.noGlGetCheckInterval", 120));

    /**
     * Measure the bytes the render thread allocates per frame and log a summary (mean, median, 99th percentile, largest
     * frame) every {@link #ALLOC_METER_SECONDS} seconds, with a short line in F3 (off by default). A diagnostic for the
     * allocation work; it costs one counter read (about 35 ns on JDK 21) per frame.
     */
    public static final boolean ALLOC_METER = Boolean.getBoolean("velox.allocMeter");

    /** How often {@code -Dvelox.allocMeter} logs its summary, in seconds (at least 1). */
    public static final int ALLOC_METER_SECONDS = Math.max(1, Integer.getInteger("velox.allocMeterSeconds", 10));

    /**
     * Where {@code -Dvelox.noGlGet=on|verify} takes its values from: {@code mirror} (the default) tracks the game's own
     * matrix and fog calls (1.8.9: {@code GlStateManager} and {@code gluPerspective}) and uses the frustum capture only
     * when the mirror doesn't know; {@code frustum} uses round 2's frustum capture and first-layer fog reads only. Has
     * no effect while {@code noGlGet} is off.
     */
    public static final boolean NO_GL_GET_MIRROR = !"frustum".equalsIgnoreCase(System.getProperty("velox.noGlGetSource", "mirror").trim());

    /**
     * Zero-allocation text: cache nametags, the score under player names, chat lines, the sidebar and the
     * tab list's sorted list, names, header and footer, and draw them from the cache while nothing they depend on has
     * changed (at most {@link #TEXT_CACHE_MAX_AGE_MS} old). {@code off} (default: Bryan hasn't tested it yet), {@code on},
     * or {@code verify} (rebuild everything as vanilla does every frame, draw vanilla's result, and count and log every
     * difference from the cache). 1.8.9 only.
     */
    public static final CheckedMode TEXT_CACHE = CheckedMode.parse(System.getProperty("velox.textCache"));

    /** The safety refresh for {@code -Dvelox.textCache}: cached text is rebuilt at least this often, in milliseconds. */
    public static final long TEXT_CACHE_MAX_AGE_MS = Math.max(1, Long.getLong("velox.textCacheMaxAgeMs", 1000L));

    /**
     * Client tick fixes for lobbies (off by default, experimental): the world's ticking-chunk set is
     * left alone when no player changed chunk (and rebuilt without duplicate squares otherwise), and the item model
     * lookup reuses its map's own {@code Integer} keys instead of boxing per item drawn. Both give vanilla's exact
     * result. 1.8.9 only.
     */
    public static final boolean TICK_FIXES = !"false".equals(System.getProperty("velox.tickFixes"));

    /**
     * Capes by distance: players further than this many blocks from the camera are drawn without their
     * cape. {@code 0} (the default) is off; 48 is a sensible value. Armor, held items, nametags and the local player are
     * never touched. 1.8.9 only.
     */
    public static final int CAPE_DISTANCE = Math.max(0, Integer.getInteger("velox.capeDistance", 0));

    /**
     * Entity pose LOD (off by default, experimental): far player, zombie, skeleton and armor-stand
     * models are re-posed every tick, every 2 or every 4 ticks by projected size instead of every frame, and between
     * re-poses their part walk is replayed from a display list with the cached pose. Position, turning, the hurt flash
     * and armor and item changes stay immediate; within 16 blocks, hurt, swinging or targeted entities are always full.
     * 1.8.9 only.
     */
    public static final boolean POSE_LOD = Boolean.getBoolean("velox.poseLod");

    /** Most display lists {@code -Dvelox.poseLod} keeps (one per entity, model and visible-part set). */
    public static final int POSE_LOD_MAX_LISTS = Math.max(16, Integer.getInteger("velox.poseLodMaxLists", 2048));

    /**
     * Retained HUD: the status bars (health, armor, food, air, mount health) are drawn by vanilla once per
     * client tick or input change while their draw calls are recorded, and replayed on the other frames. {@code off}
     * (default, experimental), {@code on}, or {@code verify} (record every frame, draw vanilla's, and count and log
     * differences from the replayed recording). 1.8.9 only.
     */
    public static final CheckedMode RETAINED_HUD = CheckedMode.parse(System.getProperty("velox.retainedHud"));

    /**
     * With {@code -Dvelox.retainedHud=on}: replay each run of icon rectangles as one draw instead of one draw per icon
     * (default {@code true}). {@code false} replays them through vanilla's own call, one draw each.
     */
    public static final boolean RETAINED_HUD_BATCH = !"false".equalsIgnoreCase(System.getProperty("velox.retainedHudBatch", "true"));

    /**
     * GPU particles: particles that use the base camera-facing quad are drawn as GL 3.3 instances (one
     * 40-byte record each, expanded by a vertex shader) instead of four vertices written through the tessellator; every
     * other particle keeps vanilla's path, and draw order within a layer is kept. {@code off} (default, experimental),
     * {@code on}, or {@code verify} (vanilla draws everything; the corners, uv, colour and light Velox would have used
     * are compared with what vanilla wrote). Falls back to vanilla when the context lacks GL 3.3. 1.8.9 only.
     */
    public static final CheckedMode GPU_PARTICLES = CheckedMode.parse(System.getProperty("velox.gpuParticles"));

    /**
     * Off-thread chunk decode: full chunk packets (single and bulk) are decoded by the game's own decode
     * into a detached chunk on a worker thread as they arrive, and moved into the real chunk on the main thread when the
     * packet is handled, in packet order. {@code off} (default, experimental), {@code on}, or {@code verify} (the main
     * thread decodes as vanilla too and compares the result with the worker's). 1.8.9 only.
     */
    public static final CheckedMode ASYNC_CHUNK_DECODE = CheckedMode.parse(System.getProperty("velox.asyncChunkDecode"));

    /** Detached chunks kept ready for {@code -Dvelox.asyncChunkDecode} (built on the main thread; default 48). */
    public static final int ASYNC_CHUNK_DECODE_AHEAD = Math.max(1, Integer.getInteger("velox.asyncChunkDecodeAhead", 48));

    /**
     * Coalesced client light updates: on the client world, the light check that a block change runs
     * ({@code World.setBlockState} → {@code checkLight}) is queued instead, repeats of a position merge, and the queue is
     * drained once per frame before the world is rendered. {@code off} (default, experimental, and light can differ
     * from vanilla in rare cases), {@code on}, or {@code verify} (as {@code on}, then each drained position is checked
     * a second time and positions whose light around them still changed are counted; a heuristic, not a comparison
     * with vanilla's order). 1.8.9 only.
     */
    public static final CheckedMode COALESCED_LIGHT = CheckedMode.parse(System.getProperty("velox.coalescedLight"));

    /**
     * Parallel entity records: at the start of the entity pass, 1-2 worker threads compute the render
     * brightness of players, armor stands, zombies, zombie pigmen and skeletons (world light reads); the render thread
     * uses a ready record and computes any other itself. {@code off} (default, experimental), {@code on}, or
     * {@code verify} (each used record is compared with vanilla's value). 1.8.9 only.
     */
    public static final CheckedMode PARALLEL_ENTITIES = CheckedMode.parse(System.getProperty("velox.parallelEntities"));

    /** Worker threads for {@code -Dvelox.parallelEntities}: 1 (default) or 2. */
    public static final int PARALLEL_ENTITIES_THREADS = Math.max(1, Math.min(2, Integer.getInteger("velox.parallelEntitiesThreads", 1)));

    /**
     * {@code -Dvelox.viewportPool} (round 3): the terrain viewport built each frame from the vanilla frustum
     * ({@code FrustumCuller}) comes from a two-slot pool and reused scratch matrices instead of about a dozen new objects.
     * A slot is reused only once the renderer has taken the newer viewport, which proves the searches that read the old
     * one were joined. {@code off} (default, experimental), {@code on}, or {@code verify} (each pooled viewport is
     * compared with a freshly built one). 1.8.9 only.
     */
    public static final CheckedMode VIEWPORT_POOL = CheckedMode.parse(System.getProperty("velox.viewportPool"));

    /**
     * Whether a feature of Velox's optional front-end mixins ({@code mixins.velox.json}) is switched on. The front end's
     * mixin plugin applies a feature's mixins only when this says so, so a feature that is off leaves vanilla's
     * bytecode untouched. Unknown features are off.
     */
    public static boolean mixinFeatureEnabled(String feature) {
        switch (feature) {
            case "glmirror":
                return NO_GL_GET != NoGlGetMode.OFF && NO_GL_GET_MIRROR;
            case "textcache":
                return TEXT_CACHE != CheckedMode.OFF;
            case "tickfixes":
                return TICK_FIXES;
            case "capes":
                return CAPE_DISTANCE > 0;
            case "poselod":
                return POSE_LOD;
            case "retainedhud":
                return RETAINED_HUD != CheckedMode.OFF;
            case "gpuparticles":
                return GPU_PARTICLES != CheckedMode.OFF;
            case "asyncchunks":
                return ASYNC_CHUNK_DECODE != CheckedMode.OFF;
            case "coalescedlight":
                return COALESCED_LIGHT != CheckedMode.OFF;
            case "parallelentities":
                return PARALLEL_ENTITIES != CheckedMode.OFF;
            case "viewportpool":
                return VIEWPORT_POOL != CheckedMode.OFF;
            default:
                return false;
        }
    }

    /** A round-3 feature's mode: off, on, or on with every cached result checked against vanilla's ({@code verify}). */
    public enum CheckedMode {
        OFF,
        ON,
        VERIFY;

        /** Null, {@code false} and unknown values are {@code OFF}; empty (a bare {@code -Dvelox.x}) and {@code true} are {@code ON}. */
        public static CheckedMode parse(String value) {
            if (value == null) {
                return OFF;
            }

            switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "":
                case "on":
                case "true":
                    return ON;
                case "verify":
                    return VERIFY;
                default:
                    return OFF;
            }
        }
    }

    public enum NoGlGetMode {
        /** Read the matrices and fog from GL, as upstream (plus the per-layer fog memo). */
        OFF,
        /**
         * Read from GL, and compare with what {@link #ON} would have used: the matrices vanilla read for its frustum,
         * and fog read in the frame's first terrain layer. Differences are counted, logged and shown in F3.
         */
        VERIFY,
        /** Use the cached values, with a periodic check that falls back to GL reads on any difference. */
        ON;

        public static NoGlGetMode parse(String value) {
            if (value == null) {
                return OFF;
            }

            switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "":
                case "on":
                case "true":
                    return ON;
                case "verify":
                    return VERIFY;
                default:
                    return OFF;
            }
        }
    }
}
