package org.taumc.velox.lwjgl.lwjgl2;

import org.taumc.celeritas.lwjgl.lwjgl2.memory.MemoryUtilities;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLContext;
import org.taumc.velox.lwjgl.VeloxTerrainGl;

import java.nio.ByteBuffer;

/** LWJGL 2 implementation of {@link VeloxTerrainGl}. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. */
public final class Lwjgl2VeloxTerrainGl implements VeloxTerrainGl {
    private Lwjgl2VeloxTerrainGl() {
    }

    public static VeloxTerrainGl create() {
        return new Lwjgl2VeloxTerrainGl();
    }

    @Override
    public boolean hasComputeCulling() {
        return GLContext.getCapabilities().OpenGL43;
    }

    @Override
    public boolean hasDepthPyramid() {
        return GLContext.getCapabilities().OpenGL32;
    }

    @Override
    public boolean hasFences() {
        ContextCapabilities caps = GLContext.getCapabilities();
        return caps.OpenGL32 || caps.GL_ARB_sync;
    }

    @Override
    public void dispatchCompute(int x, int y, int z) {
        GL43.glDispatchCompute(x, y, z);
    }

    @Override
    public void memoryBarrier(int barriers) {
        GL42.glMemoryBarrier(barriers);
    }

    @Override
    public void readBuffer(int mode) {
        GL11.glReadBuffer(mode);
    }

    @Override
    public void readPixelsToPackBuffer(int x, int y, int width, int height, int format, int type, long offset) {
        GL11.glReadPixels(x, y, width, height, format, type, offset);
    }

    @Override
    public void getBufferSubData(int target, long offset, long size, long address) {
        ByteBuffer view = MemoryUtilities.memByteBuffer(address, (int) size);
        GL15.glGetBufferSubData(target, offset, view);
    }

    @Override
    public void bufferSubData(int target, long offset, long size, long address) {
        ByteBuffer view = MemoryUtilities.memByteBuffer(address, (int) size);
        GL15.glBufferSubData(target, offset, view);
    }

    @Override
    public void uniform1ui(int location, int value) {
        GL30.glUniform1ui(location, value);
    }
}
