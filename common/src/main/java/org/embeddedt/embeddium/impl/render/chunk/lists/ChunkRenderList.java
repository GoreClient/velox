package org.embeddedt.embeddium.impl.render.chunk.lists;

import org.embeddedt.embeddium.impl.render.chunk.LocalSectionIndex;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.util.iterator.ByteIterator;
import org.embeddedt.embeddium.impl.util.iterator.ByteArrayIterator;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.jetbrains.annotations.Nullable;

public class ChunkRenderList {
    private final RenderRegion region;
    private static final byte[] EMPTY = new byte[0];

    private byte[] sectionsWithGeometry = EMPTY;
    private int sectionsWithGeometryCount = 0;

    private byte[] sectionsWithSprites = EMPTY;
    private int sectionsWithSpritesCount = 0;

    private byte[] sectionsWithEntities = EMPTY;
    private int sectionsWithEntitiesCount = 0;

    private byte[] sectionsNeedingDynamicSort = EMPTY;
    private int sectionsNeedingDynamicSortCount = 0;

    private int size;

    public ChunkRenderList(RenderRegion region) {
        this.region = region;
    }

    // A view can be in use by the render thread while a new search builds its own
    // lists. Share only the empty array. Never recycle a published list's storage.
    private static byte[] grow(byte[] data) {
        return data.length == 0 ? new byte[8]
                : java.util.Arrays.copyOf(data, Math.min(RenderRegion.REGION_SIZE, data.length * 2));
    }

    public void add(int index, int flags) {
        if (this.size >= RenderRegion.REGION_SIZE) {
            throw new ArrayIndexOutOfBoundsException("Render list is full");
        }

        this.size++;

        if ((flags & (1 << RenderVisualsService.HAS_BLOCK_GEOMETRY)) != 0) {
            if (this.sectionsWithGeometryCount == this.sectionsWithGeometry.length) {
                this.sectionsWithGeometry = grow(this.sectionsWithGeometry);
            }
            this.sectionsWithGeometry[this.sectionsWithGeometryCount++] = (byte) index;
        }

        if ((flags & (1 << RenderVisualsService.HAS_SPRITES)) != 0) {
            if (this.sectionsWithSpritesCount == this.sectionsWithSprites.length) {
                this.sectionsWithSprites = grow(this.sectionsWithSprites);
            }
            this.sectionsWithSprites[this.sectionsWithSpritesCount++] = (byte) index;
        }

        if ((flags & (1 << RenderVisualsService.HAS_BLOCK_ENTITIES)) != 0) {
            if (this.sectionsWithEntitiesCount == this.sectionsWithEntities.length) {
                this.sectionsWithEntities = grow(this.sectionsWithEntities);
            }
            this.sectionsWithEntities[this.sectionsWithEntitiesCount++] = (byte) index;
        }

        if ((flags & (1 << RenderVisualsService.NEEDS_DYNAMIC_SORT)) != 0) {
            if (this.sectionsNeedingDynamicSortCount == this.sectionsNeedingDynamicSort.length) {
                this.sectionsNeedingDynamicSort = grow(this.sectionsNeedingDynamicSort);
            }
            this.sectionsNeedingDynamicSort[this.sectionsNeedingDynamicSortCount++] = (byte) index;
        }
    }

    public @Nullable ByteIterator sectionsNeedingDynamicSortIterator() {
        if (this.sectionsNeedingDynamicSortCount == 0) {
            return null;
        }

        return new ByteArrayIterator(this.sectionsNeedingDynamicSort, this.sectionsNeedingDynamicSortCount);
    }

    public @Nullable ByteIterator sectionsWithGeometryIterator() {
        if (this.sectionsWithGeometryCount == 0) {
            return null;
        }

        return new ByteArrayIterator(this.sectionsWithGeometry, this.sectionsWithGeometryCount);
    }

    public @Nullable ByteIterator sectionsWithSpritesIterator() {
        if (this.sectionsWithSpritesCount == 0) {
            return null;
        }

        return new ByteArrayIterator(this.sectionsWithSprites, this.sectionsWithSpritesCount);
    }

    public @Nullable ByteIterator sectionsWithEntitiesIterator() {
        if (this.sectionsWithEntitiesCount == 0) {
            return null;
        }

        return new ByteArrayIterator(this.sectionsWithEntities, this.sectionsWithEntitiesCount);
    }

    /**
     * {@return the backing array of local section indices which have block geometry}
     * <p>
     * Only the first {@link #getSectionsWithGeometryCount()} entries are meaningful, and each index is stored narrowed
     * to a byte, so mask with {@code 0xFF} before use. Exposed so that draw-command assembly can walk the list without
     * allocating a {@link ByteIterator} or paying a virtual call per section. Callers must not mutate it.
     */
    public byte[] getSectionsWithGeometry() {
        return this.sectionsWithGeometry;
    }

    public int getSectionsWithGeometryCount() {
        return this.sectionsWithGeometryCount;
    }

    public int getSectionsWithSpritesCount() {
        return this.sectionsWithSpritesCount;
    }

    public int getSectionsWithEntitiesCount() {
        return this.sectionsWithEntitiesCount;
    }

    public RenderRegion getRegion() {
        return this.region;
    }

    public int size() {
        return this.size;
    }

    @Override
    public String toString() {
        var iterator = this.sectionsWithGeometryIterator();
        if (iterator == null) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        int originX = this.region.getChunkX();
        int originY = this.region.getChunkY();
        int originZ = this.region.getChunkZ();
        while (iterator.hasNext()) {
            int sectionIndex = iterator.nextByteAsInt();
            int chunkX = originX + LocalSectionIndex.unpackX(sectionIndex);
            int chunkY = originY + LocalSectionIndex.unpackY(sectionIndex);
            int chunkZ = originZ + LocalSectionIndex.unpackZ(sectionIndex);
            sb.append("(").append(chunkX).append(", ").append(chunkY).append(", ").append(chunkZ).append(")");
            if (iterator.hasNext()) {
                sb.append(", ");
            }
        }
        sb.append("]");
        return sb.toString();
    }
}
