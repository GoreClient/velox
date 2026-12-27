package org.taumc.velox.terrain.meshcache;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.gl.util.VertexRange;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxTerrainTuning;

import java.util.EnumMap;
import java.util.Map;

/**
 * Session mesh cache: section meshes kept in native memory, keyed by the section's position and a
 * 128-bit hash of every input its mesh is built from (computed by the front end). When a section is meshed again with
 * the same inputs (a teleport back, the same map next game, a lobby you return to), the worker copies the cached mesh
 * instead of meshing it.
 *
 * <p>Only meshes with no index buffer and no sort state are cached (so no translucent sorted geometry): those depend
 * on the camera position at build time. The front end decides what else is cacheable (1.8.9 also skips sections with
 * block entities, whose render data holds live block-entity objects).</p>
 *
 * <p>Off unless {@code -Dvelox.meshCacheMiB=N} is above 0. Cleared, and its generation advanced, whenever the world
 * renderer reloads (resource packs, video settings), so a mesh from older settings is never reused.</p>
 *
 * <p>Velox, 2026-12-17.</p>
 */
public final class SessionMeshCache {
    private SessionMeshCache() {
    }

    /** What a cached mesh was built from. */
    public record Key(long sectionPos, long hashLow, long hashHigh, int generation) {
    }

    /** One pass's mesh: a private copy of its vertex data and its facing ranges. */
    record Part(NativeBuffer vertices, Map<ModelQuadFacing, VertexRange> ranges) {
    }

    /**
     * A cached section: the mesh parts plus the front end's own data needed to rebuild the render data (opaque here).
     */
    static final class Entry {
        final Reference2ReferenceMap<TerrainRenderPass, Part> parts;
        final Object frontEndData;
        final long bytes;

        Entry(Reference2ReferenceMap<TerrainRenderPass, Part> parts, Object frontEndData, long bytes) {
            this.parts = parts;
            this.frontEndData = frontEndData;
            this.bytes = bytes;
        }

        void free() {
            for (Part part : this.parts.values()) {
                part.vertices().free();
            }
        }
    }

    /** A cache hit: fresh copies of the meshes (owned by the caller) and the front end's data. */
    public record Hit(Reference2ReferenceMap<TerrainRenderPass, BuiltSectionMeshParts> meshes, Object frontEndData) {
    }

    // Per-entry bookkeeping overhead counted against the budget, so many tiny entries can't exceed it
    private static final long ENTRY_OVERHEAD = 256;

    private static final long BUDGET_BYTES = VeloxTerrainTuning.MESH_CACHE_MIB * 1024L * 1024L;

    @Nullable
    private static final ByteBudgetLru<Key, Entry> CACHE = BUDGET_BYTES > 0
            ? new ByteBudgetLru<>(BUDGET_BYTES, entry -> entry.bytes, Entry::free)
            : null;

    private static volatile int generation;

    public static boolean isEnabled() {
        return CACHE != null;
    }

    /** The current settings generation, to put in keys. */
    public static int generation() {
        return generation;
    }

    /** Called when the world renderer reloads: anything meshed before may be stale. */
    public static void onRendererReload() {
        generation++;

        if (CACHE != null) {
            CACHE.clear();
        }
    }

    /**
     * Whether a build's meshes can be cached: every part has neither an index buffer nor sort state.
     */
    public static boolean isCacheable(Reference2ReferenceMap<TerrainRenderPass, BuiltSectionMeshParts> meshes) {
        for (BuiltSectionMeshParts part : meshes.values()) {
            if (part.indexBuffer() != null || part.sortState() != null) {
                return false;
            }
        }

        return true;
    }

    /**
     * Looks up a section. On a hit, returns fresh copies of its meshes, which the caller owns (they are freed after
     * upload like any build output's).
     */
    @Nullable
    public static Hit lookup(Key key) {
        if (CACHE == null) {
            return null;
        }

        return CACHE.getAndRead(key, entry -> {
            Reference2ReferenceMap<TerrainRenderPass, BuiltSectionMeshParts> meshes = new Reference2ReferenceOpenHashMap<>();

            for (var e : entry.parts.reference2ReferenceEntrySet()) {
                Part part = e.getValue();
                NativeBuffer copy = NativeBuffer.copy(part.vertices().getDirectBuffer());
                meshes.put(e.getKey(), new BuiltSectionMeshParts(copy, null, null, new EnumMap<>(part.ranges())));
            }

            return new Hit(meshes, entry.frontEndData);
        });
    }

    /**
     * Stores copies of a build's meshes. The caller keeps ownership of {@code meshes}. Does nothing unless the cache
     * is enabled and the meshes are {@linkplain #isCacheable cacheable}.
     */
    public static void store(Key key, Reference2ReferenceMap<TerrainRenderPass, BuiltSectionMeshParts> meshes,
                             Object frontEndData) {
        if (CACHE == null || key.generation() != generation || !isCacheable(meshes)) {
            return;
        }

        Reference2ReferenceMap<TerrainRenderPass, Part> parts = new Reference2ReferenceOpenHashMap<>();
        long bytes = ENTRY_OVERHEAD;

        for (var e : meshes.reference2ReferenceEntrySet()) {
            BuiltSectionMeshParts mesh = e.getValue();
            NativeBuffer copy = NativeBuffer.copy(mesh.vertexBuffer().getDirectBuffer());
            bytes += copy.getLength();
            parts.put(e.getKey(), new Part(copy, new EnumMap<>(mesh.ranges())));
        }

        CACHE.put(key, new Entry(parts, frontEndData, bytes));
    }

    /** One line for F3, or {@code null} when the cache is off. */
    @Nullable
    public static String debugString() {
        return CACHE == null ? null : "Velox mesh cache: " + CACHE.stats();
    }
}
