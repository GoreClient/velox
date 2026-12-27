package org.taumc.velox.fullscreen;

import org.taumc.velox.VeloxPlatformTuning;

/**
 * State for the vignette applied while the world is drawn ({@code -Dvelox.shadedVignette}). The game works out the
 * vignette's colour when it draws the HUD, after the world, so a frame uses the colour of the frame before; it moves by
 * at most 1% of its range per frame. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-21. Render thread only.
 */
public final class ShadedVignette {
    public static final boolean ENABLED = VeloxPlatformTuning.SHADED_VIGNETTE;
    /** Texture unit for the vignette. The game uses 0-2, the terrain renderer 14 and 15 besides its low ones. */
    public static final int UNIT = 13;

    private static final float[] VALUE = new float[4];
    private static final float[] SCALE = new float[4];
    private static int texture;
    private static int program;
    private static int serial;
    private static boolean seen;
    private static boolean active;
    private static boolean applied;

    private static boolean allowed;
    private static boolean broken;
    private static Runnable sync = () -> { };
    private static java.util.function.Consumer<Boolean> hold = on -> { };
    private static Fill fill = (r, g, b) -> { };

    /** Draws one colour over the whole window, darkened like the rest of the world. */
    @FunctionalInterface
    public interface Fill {
        void fill(float r, float g, float b);
    }

    /** A renderer that darkens by itself while the world is drawn. Null: the programs of this package do it. */
    public interface Engine {
        void begin(float r, float g, float b, int texture, int width, int height);

        /** @return whether something was drawn without the vignette */
        boolean end();
    }

    /** Set before the first frame, or never. */
    public static Engine engine = org.taumc.velox.vulkan.VkMode.ACTIVE ? new org.taumc.velox.vulkan.VkShade() : null;

    private ShadedVignette() {
    }

    /**
     * Called by the client before each frame. Off until then: a client that draws in the world with raw GL state has
     * to say so ({@link #sync}), and one whose post effects read the finished world must not have the vignette in it.
     */
    public static void allow(boolean value) {
        allowed = value;
    }

    /** The client changed texture, blend or fog state behind GlStateManager's back; read it again before drawing. */
    public static void sync() {
        if (active) {
            sync.run();
        }
    }

    /** Between glNewList and glEndList: nothing may be recorded into the list. */
    public static void hold(boolean on) {
        if (active) {
            hold.accept(on);
        }
    }

    /**
     * For the background: glClear can't darken it. To be called right after the depth was cleared.
     *
     * @return false if the vignette isn't applied in place, then nothing was drawn and the colour has to be cleared
     */
    public static boolean clear(float r, float g, float b) {
        if (active) {
            fill.fill(r, g, b);
        }

        return active;
    }

    public static void hooks(Runnable syncState, java.util.function.Consumer<Boolean> holdState, Fill background) {
        sync = syncState;
        hold = holdState;
        fill = background;
    }

    /** The fragment program could not be built; the vignette is drawn over the image as before. */
    public static void fail() {
        broken = true;
        active = false;
        applied = false;
        VALUE[3] = 0;
    }

    /** The program to bind when none is wanted: the world's fixed-function stand-in, or 0. */
    public static int baseProgram() {
        return active ? program : 0;
    }

    public static void program(int name) {
        program = name;
    }

    /** The HUD drew (or would have drawn) a vignette with this colour and texture. */
    public static void observe(float r, float g, float b, int glTexture) {
        VALUE[0] = r;
        VALUE[1] = g;
        VALUE[2] = b;
        texture = glTexture;
        seen = !VignetteMask.invisible(Math.max(r, Math.max(g, b))) && glTexture > 0;
    }

    /** Starts a world pass. @return whether the vignette goes into it */
    public static boolean begin(boolean wanted, int width, int height) {
        SCALE[0] = 1.0f / Math.max(1, width);
        SCALE[1] = 1.0f / Math.max(1, height);
        // Only the warning at the world border has a colour; an engine leaves that to the layer over the picture.
        boolean grey = engine == null || VALUE[0] == VALUE[1] && VALUE[1] == VALUE[2];
        active = ENABLED && wanted && seen && allowed && !broken && grey;
        applied = active;
        seen = false;
        VALUE[3] = active ? 1 : 0;
        serial++;
        return active;
    }

    public static void end() {
        active = false;
    }

    /** Whether this frame's world already carries the vignette. Asked once, by the HUD. */
    public static boolean consumeApplied() {
        boolean result = applied;
        applied = false;
        return result;
    }

    public static boolean active() {
        return active;
    }

    public static int texture() {
        return texture;
    }

    /** Red, green, blue, on/off. */
    public static float[] value() {
        return VALUE;
    }

    /** 1 / window width, 1 / window height, unused, unused. */
    public static float[] scale() {
        return SCALE;
    }

    /** Changes with every world pass. */
    public static int serial() {
        return serial;
    }
}
