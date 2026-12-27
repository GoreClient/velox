package org.taumc.velox.ornithe;

import net.minecraft.world.World;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.terrain.meshcache.MeshInputHasher;
import org.taumc.velox.terrain.meshcache.SessionMeshCache;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the front end's half of the session mesh cache
 * ({@code -Dvelox.meshCacheMiB}): a hash of every input a section's 1.8.9 mesh is built from.
 *
 * <p>Inputs hashed, for the 3x3x3 sections around the one being meshed (every vanilla 1.8.9 block model reads at most
 * one block beyond its own: face culling, smooth lighting, fluid heights, connecting blocks, double plants, doors):
 * each section's block-state array and its block-light and sky-light arrays (or a marker for a missing section); for
 * the 3x3 chunks, the biome array (grass, foliage and water colours blend over neighbouring columns) and the height
 * map (it decides sky light inside missing sections). Plus fancy graphics and smooth lighting. Everything else a
 * mesh depends on (resource packs, other video settings) reloads the world renderer, which clears the cache and
 * advances its generation. The section's position is part of the key (some models offset by position).</p>
 *
 * <p>Only 1.8.9 is supported; on other versions {@link #key} returns {@code null} and the cache is never used.</p>
 */
public final class VeloxMeshInputs {
    private VeloxMeshInputs() {
    }

    /** The part of a section's render data that the cache keeps (everything else is rebuilt or empty). */
    public record CachedData(long visibilityData, int @Nullable [] occluderBoxes, boolean hasSkyLight) {
    }

    private static final ThreadLocal<MeshInputHasher> HASHER = ThreadLocal.withInitial(MeshInputHasher::new);

    /**
     * {@return the cache key for meshing {@code render} now, or {@code null} when the cache is off or this version
     * isn't supported}
     */
    @Nullable
    public static SessionMeshCache.Key key(World world, RenderSection render) {
        if (!SessionMeshCache.isEnabled()) {
            return null;
        }

        //? if <1.8 {
        return null;
        //?} else {
        /*var hasher = HASHER.get().reset();
        int sectionX = render.getChunkX(), sectionY = render.getChunkY(), sectionZ = render.getChunkZ();
        var options = org.taumc.celeritas.mixin.core.MinecraftAccessor.celeritas$getInstance().options;
        hasher.putBoolean(options.fancyGraphics).putInt(options.ambientOcclusion);

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var chunk = world.getChunkAt(sectionX + dx, sectionZ + dz);

                if (chunk == null || chunk.isEmpty()) {
                    hasher.putAbsent();
                    continue;
                }

                hasher.putBytes(chunk.getBiomes()).putInts(chunk.getHeightMap());
                var sections = chunk.getSections();

                for (int dy = -1; dy <= 1; dy++) {
                    int y = sectionY + dy;
                    var section = (y < 0 || y >= sections.length) ? null : sections[y];

                    if (section == null) {
                        hasher.putAbsent();
                        continue;
                    }

                    hasher.putChars(section.getBlockStates());
                    var blockLight = section.getBlockLightStorage();
                    var skyLight = section.getSkyLightStorage();
                    hasher.putBytes(blockLight == null ? null : blockLight.getData());
                    hasher.putBytes(skyLight == null ? null : skyLight.getData());
                }
            }
        }

        return new SessionMeshCache.Key(org.embeddedt.embeddium.impl.util.PositionUtil.packSection(sectionX, sectionY, sectionZ),
                hasher.low(), hasher.high(), SessionMeshCache.generation());
        *///?}
    }
}
