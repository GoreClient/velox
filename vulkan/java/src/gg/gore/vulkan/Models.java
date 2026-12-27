package gg.gore.vulkan;

import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Body parts drawn by the card: their corners are kept there, a frame says only where each part is. See
 * native/src/models.rs. Render thread only; the buffers are direct, in the processor's byte order, and read from the start.
 */
public final class Models {
    /** Four corners per quad, 24 bytes each: position, picture position (floats), direction (3 signed bytes, 1 unused). 0: no room. */
    public static int mesh(ByteBuffer corners, int quads) {
        if (corners.capacity() < quads * 96L) throw new IllegalArgumentException();
        return mesh(MemoryUtil.memAddress0(corners), quads);
    }

    /** 64 bytes each: three rows of four floats, colour, light, time of the glow, unused. For the draws until the next call. */
    public static void parts(ByteBuffer parts, int count) {
        if (parts.capacity() < count * 64L) throw new IllegalArgumentException();
        parts(MemoryUtil.memAddress0(parts), count);
    }

    /** Entries from..from + count of the list, two ints each: the number of the part and its mesh. mode 1 as it is, 2 and 3 the glow, 4 with the colour and light the game has set. */
    public static void draw(ByteBuffer list, int from, int count, int mode) {
        if (from < 0 || count < 0 || list.capacity() < (from + (long) count) * 8) throw new IllegalArgumentException();
        draw(MemoryUtil.memAddress0(list) + from * 8L, count, mode);
    }

    /** Draws one part now, with the colour, light and matrix the game has set, turned and moved by the three rows. False: not drawn. */
    public static native boolean part(int mesh, float m00, float m01, float m02, float x, float m10, float m11, float m12, float y, float m20, float m21, float m22, float z);

    /**
     * Draws text now, with the state the game has set: 24 bytes per corner, four corners per quad, position and picture
     * position (floats) and colour (4 bytes); a negative picture position means the plain colour. False: not drawn.
     */
    public static boolean text(ByteBuffer from, int first, int quads, float m00, float m01, float m02, float x, float m10, float m11, float m12, float y, float m20, float m21, float m22, float z) {
        if (first < 0 || quads < 0 || from.capacity() < (first + (long) quads) * 96) throw new IllegalArgumentException();
        return text(MemoryUtil.memAddress0(from) + first * 96L, quads, m00, m01, m02, x, m10, m11, m12, y, m20, m21, m22, z);
    }

    private static native boolean text(long from, int quads, float m00, float m01, float m02, float x, float m10, float m11, float m12, float y, float m20, float m21, float m22, float z);

    /**
     * Draws vertices of the game's own buffer class with the state it has set. mode as in glDrawArrays; what: 12 bits for
     * each of position, colour, picture position, light and direction, kind (1 to 5, see draw.rs) and offset. False: not drawn.
     */
    public static boolean stream(int mode, ByteBuffer from, int count, int stride, long what) {
        if (count < 0 || stride <= 0 || from.capacity() < count * (long) stride) throw new IllegalArgumentException();
        return stream(mode, MemoryUtil.memAddress0(from), count, stride, what);
    }

    /** Empties the store of meshes: all numbers from before are void. */
    public static native void forget();

    private static native boolean stream(int mode, long from, int count, int stride, long what);

    private static native int mesh(long corners, int quads);
    private static native void parts(long parts, int count);
    private static native void draw(long list, int count, int mode);

    private Models() {}
}
