package org.taumc.velox.vulkan;

import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.buffer.*;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.DrawCommandList;
import org.embeddedt.embeddium.impl.gl.device.GlDriverInfo;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.functions.*;
import org.embeddedt.embeddium.impl.gl.sync.GlFence;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.gl.util.EnumBitField;

import java.nio.ByteBuffer;

/**
 * Stands where the OpenGL device stands, so that the shared terrain code can pass its command list around. Anything
 * that would really use OpenGL is a mistake and says so.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkRenderDevice implements RenderDevice {
    private static final DeviceFunctions NOTHING = new DeviceFunctions(BufferCopyFunctions.CORE, BufferMapRangeFunctions.CORE,
            TextureBufferFunctions.NONE, MultiDrawIndirectFunctions.NONE, 0);

    private final CommandList commandList = new NoCommandList();

    @Override
    public CommandList createCommandList() {
        return this.commandList;
    }

    @Override
    public void makeActive() {
    }

    @Override
    public void makeInactive() {
    }

    @Override
    public DeviceFunctions getDeviceFunctions() {
        return NOTHING;
    }

    @Override
    public GlDriverInfo getDriverInfo() {
        return GlDriverInfo.query();
    }

    private static UnsupportedOperationException no() {
        return new UnsupportedOperationException("OpenGL terrain command in the Vulkan renderer");
    }

    private static final class NoCommandList implements CommandList {
        @Override
        public void flush() {
        }

        @Override
        public GlMutableBuffer createMutableBuffer() {
            throw no();
        }

        @Override
        public GlImmutableBuffer createImmutableBuffer(long bufferSize, EnumBitField<GlBufferStorageFlags> flags) {
            throw no();
        }

        @Override
        public void bindVertexArray(GlVertexArray array) {
            throw no();
        }

        @Override
        public void uploadData(GlMutableBuffer glBuffer, ByteBuffer byteBuffer, GlBufferUsage usage) {
            throw no();
        }

        @Override
        public void uploadData(GlMutableBuffer glBuffer, long ptr, long bytes, GlBufferUsage usage) {
            throw no();
        }

        @Override
        public void copyBufferSubData(GlBuffer src, GlBuffer dst, long readOffset, long writeOffset, long bytes) {
            throw no();
        }

        @Override
        public void bindBuffer(GlBufferTarget target, GlBuffer buffer) {
            throw no();
        }

        @Override
        public void unbindVertexArray() {
            throw no();
        }

        @Override
        public void allocateStorage(GlMutableBuffer buffer, long bufferSize, GlBufferUsage usage) {
            throw no();
        }

        @Override
        public void deleteBuffer(GlBuffer buffer) {
            throw no();
        }

        @Override
        public void deleteVertexArray(GlVertexArray vertexArray) {
            throw no();
        }

        @Override
        public DrawCommandList beginTessellating(GlTessellation tessellation) {
            throw no();
        }

        @Override
        public void deleteTessellation(GlTessellation tessellation) {
            throw no();
        }

        @Override
        public GlBufferMapping mapBuffer(GlBuffer buffer, long offset, long length, EnumBitField<GlBufferMapFlags> flags) {
            throw no();
        }

        @Override
        public void unmap(GlBufferMapping map) {
            throw no();
        }

        @Override
        public void flushMappedRange(GlBufferMapping map, int offset, int length) {
            throw no();
        }

        @Override
        public GlFence createFence() {
            throw no();
        }
    }
}
