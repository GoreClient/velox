package org.taumc.velox.vulkan;

/**
 * The native terrain functions of the Gore Vulkan engine ({@code native/src/terrain.rs}). Gore Client loads the
 * library before the renderer starts. Render thread only; no call waits for the graphics card except
 * {@link #destroy}. Addresses are read before a call returns.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkTerrain {
    static final int VERTICES = 0, INDICES = 1;

    /** For {@link #draw}: throw away the holes in leaves and plants. */
    static final int CUTOUT = 1;

    /** For {@link #draw}: also apply the alpha test the game has set, as OpenGL does by itself. */
    static final int TEST_ALPHA = 2;

    /** Terrain above the clouds' height is in view, so clouds may cover it. */
    static final int HIGH = 4;

    private VkTerrain() {
    }

    /** {@return whether the engine has been started} */
    static native boolean ready();

    /** Buffer sizes in bytes; {@code quads} is the length of the fixed quad pattern the index buffer starts with. */
    static native long create(long vertexBytes, long indexBytes, int regions, int quads);

    static native void destroy(long terrain);

    static native void upload(long terrain, int buffer, long to, long from, long bytes);

    static native void grow(long terrain, int buffer, long bytes);

    /** One {@link VkRegionTable} row. */
    static native void region(long terrain, int slot, long from);

    /** Replaces the draw commands of a layer. */
    static native void commands(long terrain, int layer, long from, int count);

    /** Draws a layer with the matrices, fog, textures, blending and tests the game has set. Times: {@link VkRegionTable}. */
    static native void draw(long terrain, int layer, int flags, int cameraX, int cameraY, int cameraZ,
                            float fractionX, float fractionY, float fractionZ, float fogRed, float fogGreen, float fogBlue,
                            int now, int fade);

    /**
     * All opaque terrain of this frame has been drawn. Not called in a frame without visible opaque terrain, because
     * the game skips the layer then.
     */
    public static native void opaqueDone();

    /** From here on everything drawn to the window is darkened by the vignette. */
    static native void shade(int texture, float red, float green, float blue, int width, int height);

    /** {@return whether something was drawn without the vignette since {@link #shade}} */
    static native boolean unshade();

    /** {@return the number of the frame being built} */
    static native long frame();

    /** 0 bytes copied, 1 draws, 2 times a buffer grew, since {@link #create}. */
    static native long stat(long terrain, int which);
}
