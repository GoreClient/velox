package org.taumc.velox.lwjgl.lwjgl3;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GLCapabilities;
import org.taumc.velox.lwjgl.VeloxTerrainGl;

/** LWJGL 3 implementation of {@link VeloxTerrainGl}. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. */
public final class Lwjgl3VeloxTerrainGl implements VeloxTerrainGl {
    private Lwjgl3VeloxTerrainGl() {
    }

    public static VeloxTerrainGl create() {
        return new Lwjgl3VeloxTerrainGl();
    }

    @Override
    public boolean hasComputeCulling() {
        return GL.getCapabilities().OpenGL43;
    }

    @Override
    public boolean hasDepthPyramid() {
        return GL.getCapabilities().OpenGL32;
    }

    @Override
    public boolean hasFences() {
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL32 || caps.GL_ARB_sync;
    }

    @Override
    public void dispatchCompute(int x, int y, int z) {
        GL43C.glDispatchCompute(x, y, z);
    }

    @Override
    public void memoryBarrier(int barriers) {
        GL42C.glMemoryBarrier(barriers);
    }

    @Override
    public void readBuffer(int mode) {
        GL11C.glReadBuffer(mode);
    }

    @Override
    public void readPixelsToPackBuffer(int x, int y, int width, int height, int format, int type, long offset) {
        GL11C.glReadPixels(x, y, width, height, format, type, offset);
    }

    @Override
    public void getBufferSubData(int target, long offset, long size, long address) {
        GL15C.nglGetBufferSubData(target, offset, size, address);
    }

    @Override
    public void bufferSubData(int target, long offset, long size, long address) {
        GL15C.nglBufferSubData(target, offset, size, address);
    }

    @Override
    public void uniform1ui(int location, int value) {
        GL30C.glUniform1ui(location, value);
    }
}
