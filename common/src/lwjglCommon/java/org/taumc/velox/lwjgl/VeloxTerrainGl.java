package org.taumc.velox.lwjgl;

/**
 * GL calls Velox's terrain code needs that Celeritas' {@code LWJGLService} doesn't cover (compute dispatch, read-back),
 * behind the same LWJGL 2/3 split. Kept apart from {@code LWJGLService} and from {@link VeloxNatives} so the terrain,
 * platform and upstream code don't edit the same files. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Every method needs a current context. Callers check the {@code has*} methods first.</p>
 */
public interface VeloxTerrainGl {
    VeloxTerrainGl INSTANCE = Provider.create();

    /** GL 4.3: compute shaders, shader storage buffers and indirect multidraw, for GPU-driven culling. */
    boolean hasComputeCulling();

    /** GL 3.2: framebuffer blits, float color targets, GLSL 1.30 {@code texelFetch} (unchanged by Celeritas' GLSL downgrade, which stops at 3.2), for the depth pyramid. */
    boolean hasDepthPyramid();

    /** GL 3.2 or {@code ARB_sync}: fences, so a read-back can be collected without stalling. */
    boolean hasFences();

    void dispatchCompute(int x, int y, int z);

    void memoryBarrier(int barriers);

    void readBuffer(int mode);

    /** {@code glReadPixels} into the bound {@code GL_PIXEL_PACK_BUFFER} at {@code offset}. */
    void readPixelsToPackBuffer(int x, int y, int width, int height, int format, int type, long offset);

    /** {@code glGetBufferSubData} into native memory at {@code address}. */
    void getBufferSubData(int target, long offset, long size, long address);

    /** {@code glBufferSubData} from native memory at {@code address}. */
    void bufferSubData(int target, long offset, long size, long address);

    /** {@code glUniform1ui}. */
    void uniform1ui(int location, int value);

    final class Provider {
        private Provider() {
        }

        static VeloxTerrainGl create() {
            String impl;

            try {
                Class.forName("org.lwjgl.opengl.GL11C");
                impl = "org.taumc.velox.lwjgl.lwjgl3.Lwjgl3VeloxTerrainGl";
            } catch (ClassNotFoundException e) {
                impl = "org.taumc.velox.lwjgl.lwjgl2.Lwjgl2VeloxTerrainGl";
            }

            try {
                return (VeloxTerrainGl) Class.forName(impl).getDeclaredMethod("create").invoke(null);
            } catch (ReflectiveOperationException | LinkageError e) {
                return new Unsupported();
            }
        }
    }

    /** Used when neither implementation loads (no LWJGL on the classpath, e.g. in unit tests). */
    final class Unsupported implements VeloxTerrainGl {
        @Override public boolean hasComputeCulling() { return false; }
        @Override public boolean hasDepthPyramid() { return false; }
        @Override public boolean hasFences() { return false; }
        @Override public void dispatchCompute(int x, int y, int z) { throw new UnsupportedOperationException(); }
        @Override public void memoryBarrier(int barriers) { throw new UnsupportedOperationException(); }
        @Override public void readBuffer(int mode) { throw new UnsupportedOperationException(); }
        @Override public void readPixelsToPackBuffer(int x, int y, int width, int height, int format, int type, long offset) { throw new UnsupportedOperationException(); }
        @Override public void getBufferSubData(int target, long offset, long size, long address) { throw new UnsupportedOperationException(); }
        @Override public void bufferSubData(int target, long offset, long size, long address) { throw new UnsupportedOperationException(); }
        @Override public void uniform1ui(int location, int value) { throw new UnsupportedOperationException(); }
    }
}
