package org.taumc.velox;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Velox's terrain and GPU-pipeline switches, read once from JVM system properties ({@code -Dvelox.<name>=<value>}).
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-16. Kept apart from {@link VeloxTuning} so
 * each area's switches live in one place. Every switch exists so a change can be turned off, or compared against
 * upstream's behaviour, on real hardware without rebuilding.</p>
 */
public final class VeloxTerrainTuning {
    static { VeloxExperimentalProfile.initialize(); }

    private VeloxTerrainTuning() {
    }

    /**
     * Most draws issued by one {@code glMultiDrawElementsIndirect} call; a longer command list is split into several
     * calls. Intel forum reports describe flicker above 4096 draws per call, so the default leaves a 2x margin.
     * 0 removes the cap.
     */
    public static final int MAX_INDIRECT_DRAWS_PER_CALL =
            Math.max(0, Integer.getInteger("velox.maxIndirectDraws", 2048));

    /**
     * Ignore Velox's built-in driver rules for indirect multidraw (see
     * {@link org.taumc.velox.terrain.MultiDrawDriverRules}). User rules from {@link #INDIRECT_DENY} still apply.
     */
    public static final boolean IGNORE_DRIVER_RULES = Boolean.getBoolean("velox.ignoreDriverRules");

    /**
     * Extra drivers on which indirect multidraw must not be used: a regular expression, matched case-insensitively
     * against {@code "<GL_VENDOR> | <GL_RENDERER> | <GL_VERSION>"}. Empty (the default) adds no rule. An invalid
     * expression is ignored.
     */
    @Nullable
    public static final Pattern INDIRECT_DENY = compileUserPattern(System.getProperty("velox.indirectDeny", ""));

    /**
     * Keep the terrain vertex array bound from one region's draw to the next within a pass, unbinding once at the end,
     * instead of binding vertex array 0 after every region. {@code false} restores upstream's per-region unbind.
     */
    public static final boolean KEEP_VAO_BOUND = !"false".equalsIgnoreCase(System.getProperty("velox.keepVaoBound", "true"));

    /**
     * How chunk uploads are staged: {@code auto} (the default, upstream's choice: the persistently mapped ring where
     * supported) or {@code fallback} (the orphaning scratch buffer everywhere). See
     * {@link org.taumc.velox.terrain.StagingPathChoice}.
     */
    public static final org.taumc.velox.terrain.StagingPathChoice.Mode STAGING_PATH =
            org.taumc.velox.terrain.StagingPathChoice.parse(System.getProperty("velox.stagingPath", "auto"));

    // ---- Round 3 (2026-12-17). Every switch below is off by default and untested in the game. ----

    /**
     * Use upstream's CPU raster occluder on the 1.8.9 front end: the mesher also records each section's opaque
     * blocks as occluder boxes, and the graph search drops sections hidden behind nearby ones. Off by default
     * (untested in the game). See terrain notes, round 3, R1.
     */
    public static final boolean RASTER_OCCLUSION = Boolean.getBoolean("velox.rasterOcclusion");

    /**
     * Mesh 1.8.9 terrain into the 24-byte COMPACT vertex format instead of the 32-byte VANILLA_LIKE one: 25% less mesh
     * memory and upload. Off by default (untested in the game; upstream keeps VANILLA_LIKE as the default on every
     * front end because of z-fighting with some resource packs). See
     * {@link org.taumc.velox.terrain.TerrainVertexFormatChoice}.
     */
    public static final boolean COMPACT_VERTICES = Boolean.getBoolean("velox.compactVertices");

    /**
     * Two-rate visibility: search without the frustum only when the camera changes section or the
     * graph changes, and filter that set by the frustum on the render thread every frame. Off by default: measured
     * slower in round 2 (the per-frame filter costs about as much as today's whole search, and moves it onto the
     * render thread). Never used with a shadow pass. See {@link org.taumc.velox.terrain.TwoRateVisibleSet}.
     */
    public static final boolean TWO_RATE_VISIBILITY = Boolean.getBoolean("velox.twoRateVisibility");

    /**
     * Session mesh cache size in MiB of native memory: section meshes are kept, keyed by a hash of
     * every mesh input, and reused when the same section is meshed again with the same inputs. 0 (the default) turns
     * it off. See {@link org.taumc.velox.terrain.meshcache.SessionMeshCache}.
     */
    public static final int MESH_CACHE_MIB = Math.max(0, Integer.getInteger("velox.meshCacheMiB", 0));

    /**
     * Terrain geometry in fixed-size shared pages instead of one growable buffer per region: each
     * region's arena is a span of a page, moved between pages by GPU copies, and under-used pages are emptied in the
     * background. Off by default. See {@link org.taumc.velox.terrain.page.VeloxPageArena}.
     */
    public static final boolean PAGE_MULTIDRAW = Boolean.getBoolean("velox.pageMultidraw");

    /** {@code -Dvelox.pageArena}; also on whenever {@link #PAGE_MULTIDRAW} is. */
    public static final boolean PAGE_ARENA = Boolean.getBoolean("velox.pageArena") || PAGE_MULTIDRAW;

    /**
     * Size of an ordinary page in MiB ({@code -Dvelox.pageMiB}, 4..512). Default 32, or 128 with page multidraw, where
     * a page is one draw and bigger pages mean fewer draws (see terrain.md R5).
     */
    public static final int PAGE_MIB = Math.max(4, Math.min(512, Integer.getInteger("velox.pageMiB", PAGE_MULTIDRAW ? 128 : 32)));

    /** Bytes of region moves per frame when emptying an under-used page ({@code -Dvelox.pageMoveKiB}, default 2048). */
    public static final int PAGE_MOVE_KIB_PER_FRAME = Math.max(64, Integer.getInteger("velox.pageMoveKiB", 2048));

    /**
     * Mesh terrain into 48-byte quad records read by the vertex shader through a texture buffer,
     * instead of the attribute format: 48 bytes per quad against 128 (VANILLA_LIKE) or 96 (COMPACT). Needs texture
     * buffers (GL 3.1 or the ARB/EXT extension); without them the front end keeps the attribute format. Off by default
     * (untested on a GPU). See {@link org.taumc.velox.terrain.quad.QuadRecordChunkVertex}.
     */
    public static final boolean QUAD_RECORDS = Boolean.getBoolean("velox.quadRecords");

    /**
     * GPU-driven occlusion culling: after the solid pass, a max-depth pyramid is built from the depth
     * buffer, and a compute shader drops indirect draw commands whose section box is hidden behind it, in two phases
     * (last frame's pyramid first, then this frame's for what the first phase dropped). Needs GL 4.3 and indirect
     * multidraw; turns indirect batches on for unsorted passes and page multidraw off. Off by default (untested on a
     * GPU). See {@link org.taumc.velox.terrain.hiz.GpuCuller}.
     */
    public static final boolean GPU_CULLING = Boolean.getBoolean("velox.gpuCulling");

    /**
     * CPU Hi-Z: a small level of the depth pyramid is read back without stalling (pixel buffer and
     * fence), and the section graph search drops sections hidden behind it. Needs GL 3.0 and fences. Off by default
     * (untested on a GPU). See {@link org.taumc.velox.terrain.hiz.CpuHiZ}.
     */
    public static final boolean CPU_HIZ = Boolean.getBoolean("velox.cpuHiZ");

    /** Oldest read-back depth CPU Hi-Z still uses, in milliseconds ({@code -Dvelox.hiZMaxAgeMs}, default 250). */
    public static final int HIZ_MAX_AGE_MS = Math.max(1, Integer.getInteger("velox.hiZMaxAgeMs", 250));

    /**
     * How far the camera may have moved since a depth pyramid was drawn before Hi-Z stops using it, in blocks
     * ({@code -Dvelox.hiZMaxMoveBlocks}, default 2). Boxes are grown by the distance moved.
     */
    public static final float HIZ_MAX_MOVE_BLOCKS = parseFloat("velox.hiZMaxMoveBlocks", 2.0f, 0.0f, 16.0f);

    /**
     * Greedy merging with in-atlas tiling: coplanar unit faces with the same texture, color and light
     * are merged into one quad whose texture repeats in the fragment shader. Needs GL 3.2 and the VANILLA_LIKE format
     * (the 1.8.9 default; not with compact vertices, quad records or page multidraw). Off by default (untested on a
     * GPU). See {@link org.taumc.velox.terrain.greedy.GreedyQuadMerger}.
     */
    public static final boolean GREEDY_MESHING = Boolean.getBoolean("velox.greedyMeshing");

    /**
     * S3TC (DXT5) block atlas for HD resource packs: after stitching, each mip level of the block
     * atlas is compressed on the CPU and re-uploaded with {@code glCompressedTexImage2D} (4:1 against RGBA8, so a
     * quarter of the texture memory and bandwidth). Only when the median sprite is at least
     * {@link #COMPRESSED_ATLAS_MIN_SPRITE} texels wide and the driver has {@code EXT_texture_compression_s3tc}.
     * Animated sprites are compressed as they update. Off by default (front end not compiled, untested on a GPU). See
     * {@link org.taumc.velox.terrain.atlas.Bc3Encoder}.
     */
    public static final boolean COMPRESSED_ATLAS = Boolean.getBoolean("velox.compressedAtlas");

    /** Median sprite width at which the compressed atlas starts ({@code -Dvelox.compressedAtlasMinSprite}, default 64). */
    public static final int COMPRESSED_ATLAS_MIN_SPRITE = Math.max(16, Integer.getInteger("velox.compressedAtlasMinSprite", 64));

    /**
     * 16-bit indices for unsorted terrain draws: a batch whose longest command stays under
     * 65,535 vertices draws from a 16-bit copy of the shared quad index buffer; anything longer, sorted passes and page
     * multidraw keep 32-bit indices. Off by default (untested on a GPU). See
     * {@link org.taumc.velox.terrain.index.ShortIndices}.
     */
    public static final boolean U16_INDICES = Boolean.getBoolean("velox.u16Indices");

    /**
     * Per-frame uniform block: the projection and model-view matrices of the chunk shaders
     * live in one uniform buffer shared by every terrain program, written once when they change instead of set on each
     * program every pass. Only with the GLSL 3.30 path (GL 3.2+); never on GL 2.1, where the plain uniforms stay. Off
     * by default (untested on a GPU). See {@link org.taumc.velox.terrain.frame.FrameUniforms}.
     */
    public static final boolean FRAME_UBO = Boolean.getBoolean("velox.frameUbo");

    /**
     * Staging self-calibration (plan B8): once per driver, when the first world loads, the mapped ring and the
     * orphaning fallback upload the same synthetic load and the faster one is kept (the fallback only if it wins by
     * 10%); the answer is stored per GL vendor, renderer and version in
     * {@code config/velox-staging-calibration.properties}. Setting {@code -Dvelox.stagingPath} turns it off. Off by
     * default (untested on a GPU). See {@link org.taumc.velox.terrain.staging.StagingCalibrator}.
     */
    public static final boolean CALIBRATE_STAGING = Boolean.getBoolean("velox.calibrateStaging");

    /** Measure the staging paths again even if this driver has a stored answer ({@code -Dvelox.recalibrate}). */
    public static final boolean RECALIBRATE = Boolean.getBoolean("velox.recalibrate");

    /**
     * Translucency re-sort trigger: tree-sorted sections keep their order while the camera stays
     * in the box where that order is still correct, or, for far sections, while the order can be wrong by less than
     * {@link #TRANSLUCENCY_TOLERANCE_PX}; instead of re-sorting on every cut-plane crossing. Off by default (untested in
     * game). See {@link org.taumc.velox.terrain.sorting.TreeResortTrigger}.
     */
    public static final boolean TRANSLUCENCY_TRIGGER = Boolean.getBoolean("velox.translucencyTrigger");

    /**
     * How many pixels (on 1080 lines at the current field of view) an order kept by the re-sort trigger may be wrong
     * by before a far section is re-sorted ({@code -Dvelox.translucencyTolerancePx}, default 0.25, 0 to 8). 0 keeps
     * every order exact, which re-sorts about as often as upstream.
     */
    public static final float TRANSLUCENCY_TOLERANCE_PX = parseFloat("velox.translucencyTolerancePx", 0.25f, 0.0f, 8.0f);

    @Nullable
    static Pattern compileUserPattern(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            return Pattern.compile(value, Pattern.CASE_INSENSITIVE);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    static float parseFloat(String property, float fallback, float min, float max) {
        String value = System.getProperty(property);

        if (value == null) {
            return fallback;
        }

        try {
            float parsed = Float.parseFloat(value.trim());
            return Float.isNaN(parsed) ? fallback : Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
