package gg.gore.vulkan;

/** What the client tells the engine about the order of the world pass; see native/src/world.rs. Render thread only. */
public final class World {
    /** 0: the sky follows; 1: the clouds follow; 2: the clouds are finished and the sky moves between depth and colour. */
    public static native void order(int step);

    /** Whether terrain above the clouds' height was in view this frame. If not, depth alone tells where the sky can be seen. */
    public static native boolean marks();

    private World() {}
}
