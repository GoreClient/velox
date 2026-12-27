package org.taumc.velox.particle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Instance records for {@code -Dvelox.gpuParticles}: one 40-byte record per particle, in a direct buffer in native order
 * that grows on demand and is otherwise reused, so appending allocates nothing.
 *
 * <pre>
 *   0  float x, y, z     centre, interpolated and relative to the camera (vanilla's interpPos)
 *  12  float size        0.1 * scale (vanilla's half-size)
 *  16  float minU, maxU, minV, maxV
 *  32  4 x ubyte         colour, as vanilla stores it ({@link ParticleQuad#packColor})
 *  36  2 x short         lightmap coordinates, as vanilla stores them ({@link ParticleQuad#packLight})
 * </pre>
 *
 * <p>This is where helper P's frame arena would plug in: records would be written into the frame's arena slice instead
 * of this buffer, and the upload would become an offset into the arena's buffer.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class ParticleInstanceBuffer {
    public static final int RECORD_BYTES = 40;
    public static final int OFFSET_CENTER = 0;
    public static final int OFFSET_UV = 16;
    public static final int OFFSET_COLOR = 32;
    public static final int OFFSET_LIGHT = 36;

    private ByteBuffer buffer;
    private ByteBuffer view;
    private int count;

    public ParticleInstanceBuffer(int initialRecords) {
        this.allocate(Math.max(16, initialRecords));
    }

    private void allocate(int records) {
        ByteBuffer next = ByteBuffer.allocateDirect(records * RECORD_BYTES).order(ByteOrder.nativeOrder());

        if (this.buffer != null) {
            ByteBuffer old = this.buffer.duplicate().order(ByteOrder.nativeOrder());
            old.position(0).limit(this.count * RECORD_BYTES);
            next.put(old);
            next.clear();
        }

        this.buffer = next;
        this.view = next.duplicate().order(ByteOrder.nativeOrder());
    }

    public int count() {
        return this.count;
    }

    public int capacity() {
        return this.buffer.capacity() / RECORD_BYTES;
    }

    public void clear() {
        this.count = 0;
    }

    /** Appends one record. */
    public void add(float x, float y, float z, float size, float minU, float maxU, float minV, float maxV, int color, int light) {
        if (this.count == this.capacity()) {
            this.allocate(this.count * 2);
        }

        ByteBuffer b = this.buffer;
        int i = this.count++ * RECORD_BYTES;
        b.putFloat(i, x);
        b.putFloat(i + 4, y);
        b.putFloat(i + 8, z);
        b.putFloat(i + 12, size);
        b.putFloat(i + 16, minU);
        b.putFloat(i + 20, maxU);
        b.putFloat(i + 24, minV);
        b.putFloat(i + 28, maxV);
        b.putInt(i + OFFSET_COLOR, color);
        b.putInt(i + OFFSET_LIGHT, light);
    }

    /** Records {@code [from, to)} as a buffer view (position and limit set; reused, valid until the next call). */
    public ByteBuffer range(int from, int to) {
        if (from < 0 || to > this.count || from > to) {
            throw new IndexOutOfBoundsException(from + ".." + to + " of " + this.count);
        }

        ByteBuffer v = this.view;
        v.clear();
        v.position(from * RECORD_BYTES).limit(to * RECORD_BYTES);
        return v;
    }

    public float getFloat(int record, int offset) {
        return this.buffer.getFloat(record * RECORD_BYTES + offset);
    }

    public int getInt(int record, int offset) {
        return this.buffer.getInt(record * RECORD_BYTES + offset);
    }
}
