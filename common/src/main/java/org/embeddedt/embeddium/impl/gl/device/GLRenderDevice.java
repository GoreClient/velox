// Velox hybrid, 2026-12-20. Adapted from the Gore 1.8.9 Celeritas Gen 2 patch (LGPL-3.0).
// Modified by Velox (a fork of Celeritas), 2026-12-16: indirect draws can start at a byte offset in the command buffer;
// a vertex array can stay bound between consecutive draws.
// Modified by Velox (a fork of Celeritas), 2026-12-17: inspects the driver once (profile, tier, warnings).
package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.buffer.*;
import org.embeddedt.embeddium.impl.gl.functions.DeviceFunctions;
import org.embeddedt.embeddium.impl.gl.state.GlStateTracker;
import org.embeddedt.embeddium.impl.gl.sync.GlFence;
import org.embeddedt.embeddium.impl.gl.tessellation.*;
import org.embeddedt.embeddium.impl.gl.util.EnumBitField;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.lwjgl.GL32;
import org.taumc.celeritas.lwjgl.GLExtension;
import org.taumc.velox.platform.VeloxPlatform;

import java.nio.ByteBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public class GLRenderDevice implements RenderDevice {
    private final GlStateTracker stateTracker = new GlStateTracker();
    private final CommandList commandList = new ImmediateCommandList(this.stateTracker);
    private final DrawCommandList drawCommandList = new ImmediateDrawCommandList();

    private final DeviceFunctions functions = new DeviceFunctions(this);
    private final GlDriverInfo driverInfo = GlDriverInfo.query();

    {
        // Velox: log the driver profile, tier and known-driver warnings once per game.
        VeloxPlatform.inspect(this.driverInfo);
    }

    private boolean isActive;
    private GlTessellation activeTessellation;

    // Velox: see CommandList.setKeepVertexArrayBound.
    private boolean keepVertexArrayBound;
    private boolean changedIndirectBinding;
    private int previousIndirectBinding;

    @Override
    public CommandList createCommandList() {
        GLRenderDevice.this.checkDeviceActive();

        return this.commandList;
    }

    @Override
    public void makeActive() {
        if (this.isActive) {
            return;
        }

        this.stateTracker.clear();
        LWJGL.glBindBuffer(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), 0);
        this.stateTracker.makeBufferActive(GlBufferTarget.ARRAY_BUFFER, null);
        this.isActive = true;
    }

    @Override
    public void makeInactive() {
        if (!this.isActive) {
            return;
        }

        // Velox: never hand a bound terrain vertex array back to unmanaged code, even if a caller forgot to clear it.
        if (this.keepVertexArrayBound) {
            this.commandList.setKeepVertexArrayBound(false);
        }

        if (this.stateTracker.needsArrayUnbind()) {
            LWJGL.glBindBuffer(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), 0);
        }
        if (this.changedIndirectBinding) {
            LWJGL.glBindBuffer(GlBufferTarget.DRAW_INDIRECT_BUFFER.getTargetParameter(), this.previousIndirectBinding);
            this.changedIndirectBinding = false;
        }
        this.stateTracker.clear();
        this.isActive = false;
    }

    @Override
    public DeviceFunctions getDeviceFunctions() {
        return this.functions;
    }

    @Override
    public GlDriverInfo getDriverInfo() {
        return this.driverInfo;
    }

    private void checkDeviceActive() {
        if (!this.isActive) {
            throw new IllegalStateException("Tried to access device from unmanaged context");
        }
    }

    private class ImmediateCommandList implements CommandList {
        private final GlStateTracker stateTracker;

        private ImmediateCommandList(GlStateTracker stateTracker) {
            this.stateTracker = stateTracker;
        }

        @Override
        public void bindVertexArray(GlVertexArray array) {
            if (this.stateTracker.makeVertexArrayActive(array)) {
                LWJGL.glBindVertexArray(array.handle());
            }
        }

        @Override
        public void uploadData(GlMutableBuffer glBuffer, ByteBuffer byteBuffer, GlBufferUsage usage) {
            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, glBuffer);

            LWJGL.glBufferData(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), byteBuffer, usage.getId());
            glBuffer.setSize(byteBuffer.remaining());
        }

        @Override
        public void uploadData(GlMutableBuffer glBuffer, long ptr, long bytes, GlBufferUsage usage) {
            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, glBuffer);

            LWJGL.glBufferData(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), bytes, ptr, usage.getId());
            glBuffer.setSize(bytes);
        }

        @Override
        public void copyBufferSubData(GlBuffer src, GlBuffer dst, long readOffset, long writeOffset, long bytes) {
            GLRenderDevice.this.functions.bufferCopyFunctions().copyBufferSubData(this, src, dst, readOffset, writeOffset, bytes);
        }

        @Override
        public void bindBuffer(GlBufferTarget target, @Nullable GlBuffer buffer) {
            // Velox binds the indirect command buffer before executing its variable-offset draw.
            if (target == GlBufferTarget.DRAW_INDIRECT_BUFFER && !GLRenderDevice.this.changedIndirectBinding) {
                GLRenderDevice.this.previousIndirectBinding = LWJGL.glGetInteger(target.getBindingParameter());
                GLRenderDevice.this.changedIndirectBinding = true;
            }
            if (this.stateTracker.makeBufferActive(target, buffer)) {
                LWJGL.glBindBuffer(target.getTargetParameter(), buffer != null ? buffer.handle() : 0);
            }
        }

        @Override
        public void unbindVertexArray() {
            if (this.stateTracker.makeVertexArrayActive(null)) {
                LWJGL.glBindVertexArray(GlVertexArray.NULL_ARRAY_ID);
            }
        }

        @Override
        public void allocateStorage(GlMutableBuffer buffer, long bufferSize, GlBufferUsage usage) {
            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, buffer);

            LWJGL.glBufferData(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), bufferSize, usage.getId());
            buffer.setSize(bufferSize);
        }

        @Override
        public void deleteBuffer(GlBuffer buffer) {
            if (buffer.getActiveMapping() != null) {
                this.unmap(buffer.getActiveMapping());
            }

            this.stateTracker.notifyBufferDeleted(buffer);

            buffer.delete();
        }

        @Override
        public void deleteVertexArray(GlVertexArray vertexArray) {
            this.stateTracker.notifyVertexArrayDeleted(vertexArray);

            vertexArray.delete();
        }

        @Override
        public void flush() {
            // NO-OP
        }

        @Override
        public DrawCommandList beginTessellating(GlTessellation tessellation) {
            GLRenderDevice.this.activeTessellation = tessellation;
            GLRenderDevice.this.activeTessellation.bind(GLRenderDevice.this.commandList);

            return GLRenderDevice.this.drawCommandList;
        }

        @Override
        public void setKeepVertexArrayBound(boolean keep) {
            if (GLRenderDevice.this.keepVertexArrayBound == keep) {
                return;
            }

            GLRenderDevice.this.keepVertexArrayBound = keep;

            if (!keep) {
                GLRenderDevice.this.drawCommandList.flush();
                this.unbindVertexArray();
            }
        }

        @Override
        public void deleteTessellation(GlTessellation tessellation) {
            tessellation.delete(this);
        }

        @Override
        public GlBufferMapping mapBuffer(GlBuffer buffer, long offset, long length, EnumBitField<GlBufferMapFlags> flags) {
            if (buffer.getActiveMapping() != null) {
                throw new IllegalStateException("Buffer is already mapped");
            }

            if (flags.contains(GlBufferMapFlags.PERSISTENT) && !(buffer instanceof GlImmutableBuffer)) {
                throw new IllegalStateException("Tried to map mutable buffer as persistent");
            }

            // TODO: speed this up?
            if (buffer instanceof GlImmutableBuffer) {
                EnumBitField<GlBufferStorageFlags> bufferFlags = ((GlImmutableBuffer) buffer).getFlags();

                if (flags.contains(GlBufferMapFlags.PERSISTENT) && !bufferFlags.contains(GlBufferStorageFlags.PERSISTENT)) {
                    throw new IllegalArgumentException("Tried to map non-persistent buffer as persistent");
                }

                if (flags.contains(GlBufferMapFlags.WRITE) && !bufferFlags.contains(GlBufferStorageFlags.MAP_WRITE)) {
                    throw new IllegalStateException("Tried to map non-writable buffer as writable");
                }

                if (flags.contains(GlBufferMapFlags.READ) && !bufferFlags.contains(GlBufferStorageFlags.MAP_READ)) {
                    throw new IllegalStateException("Tried to map non-readable buffer as readable");
                }
            }

            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, buffer);

            ByteBuffer buf = GLRenderDevice.this.functions.bufferMapRangeFunctions()
                    .mapBufferRange(buffer, offset, length, flags);

            if (buf == null) {
                throw new RuntimeException("Failed to map buffer");
            }

            GlBufferMapping mapping = new GlBufferMapping(buffer, buf);

            buffer.setActiveMapping(mapping);

            return mapping;
        }

        @Override
        public void unmap(GlBufferMapping map) {
            checkMapDisposed(map);

            GlBuffer buffer = map.getBufferObject();

            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, buffer);
            LWJGL.glUnmapBuffer(GlBufferTarget.ARRAY_BUFFER.getTargetParameter());

            buffer.setActiveMapping(null);
            map.dispose();
        }

        @Override
        public void flushMappedRange(GlBufferMapping map, int offset, int length) {
            checkMapDisposed(map);

            GlBuffer buffer = map.getBufferObject();

            this.bindBuffer(GlBufferTarget.COPY_READ_BUFFER, buffer);
            LWJGL.glFlushMappedBufferRange(GlBufferTarget.COPY_READ_BUFFER.getTargetParameter(), offset, length);
        }

        @Override
        public GlFence createFence() {
            return new GlFence(LWJGL.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0));
        }

        private void checkMapDisposed(GlBufferMapping map) {
            if (map.isDisposed()) {
                throw new IllegalStateException("Buffer mapping is already disposed");
            }
        }

        @Override
        public GlMutableBuffer createMutableBuffer() {
            return new GlMutableBuffer();
        }

        @Override
        public GlImmutableBuffer createImmutableBuffer(long bufferSize, EnumBitField<GlBufferStorageFlags> flags) {
            GlImmutableBuffer buffer = new GlImmutableBuffer(flags);

            this.bindBuffer(GlBufferTarget.ARRAY_BUFFER, buffer);
            LWJGL.glBufferStorage(GlBufferTarget.ARRAY_BUFFER.getTargetParameter(), bufferSize, flags.getBitField());

            return buffer;
        }
    }

    private class ImmediateDrawCommandList implements DrawCommandList {
        public ImmediateDrawCommandList() {

        }

        @Override
        public void multiDrawElementsBaseVertex(DirectMultiDrawBatch batch, GlPrimitiveType primitiveType, GlIndexType indexType) {
            LWJGL.glMultiDrawElementsBaseVertex(primitiveType.getId(),
                    batch.pElementCount,
                    indexType.getFormatId(),
                    batch.pElementPointer,
                    batch.size(),
                    batch.pBaseVertex);
        }

        @Override
        public void multiDrawElementsIndirect(GlBuffer indirectBuffer, long offset, int count, GlPrimitiveType primitiveType, GlIndexType indexType) {
            GLRenderDevice.this.functions.multiDrawIndirectFunctions()
                    .multiDrawElementsIndirect(primitiveType.getId(), indexType.getFormatId(), offset, count, 0);
        }

        @Override
        public void endTessellating() {
            // Velox: the next draw binds its own vertex array, so unbinding here would only be undone.
            if (!GLRenderDevice.this.keepVertexArrayBound) {
                GLRenderDevice.this.activeTessellation.unbind(GLRenderDevice.this.commandList);
            }

            GLRenderDevice.this.activeTessellation = null;
        }

        @Override
        public void flush() {
            if (GLRenderDevice.this.activeTessellation != null) {
                this.endTessellating();
            }
        }
    }
}
