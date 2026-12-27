package org.taumc.velox.terrain.meshcache;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * A streaming 128-bit hash of everything a section mesh is built from, for {@link SessionMeshCache}'s keys.
 *
 * <p>Two independent 64-bit lanes, each a multiply-xorshift mix over 64-bit words, so an accidental collision needs
 * both lanes to collide (about 2^-128 per pair, if the mix behaved randomly). Not cryptographic: the inputs are
 * world data, not chosen by an attacker who could profit from a collision beyond a wrong-looking section.
 * Arrays are fed in 64-bit words through four independent lanes for speed, and their length is hashed too, so
 * concatenations can't alias.</p>
 *
 * <p>Velox, 2026-12-17. Not thread-safe: one per worker or per task.</p>
 */
public final class MeshInputHasher {
    private static final long SEED_A = 0x9E3779B97F4A7C15L;
    private static final long SEED_B = 0xC2B2AE3D27D4EB4FL;
    private static final long MUL_A = 0xBF58476D1CE4E5B9L;
    private static final long MUL_B = 0x94D049BB133111EBL;

    private long a = SEED_A;
    private long b = SEED_B;

    public MeshInputHasher reset() {
        this.a = SEED_A;
        this.b = SEED_B;
        return this;
    }

    private void mix(long word) {
        long x = this.a ^ word;
        x *= MUL_A;
        x ^= x >>> 31;
        this.a = Long.rotateLeft(x, 27) * 5 + 0x52DCE729L;

        long y = this.b + (word ^ 0xD6E8FEB86659FD93L);
        y *= MUL_B;
        y ^= y >>> 29;
        this.b = Long.rotateLeft(y, 31) * 9 + 0x38495AB5L;
    }

    public MeshInputHasher putLong(long value) {
        this.mix(value);
        return this;
    }

    public MeshInputHasher putInt(int value) {
        this.mix(value & 0xFFFFFFFFL | 0x1_0000_0000L);
        return this;
    }

    public MeshInputHasher putBoolean(boolean value) {
        return this.putInt(value ? 1 : 0);
    }

    /** A marker for "no array here" (an empty section or a missing light array), distinct from any real array. */
    public MeshInputHasher putAbsent() {
        this.mix(0xA5A5A5A5_00000000L);
        return this;
    }

    // Bulk arrays: four independent multiply-rotate lanes (one 64-bit word each per step), so the CPU can overlap
    // them, then the lanes and the array's length go through the two-lane mix above. Measured on the cloud VM at
    // ~150 us per 1.8.9 section key with one serial chain, the reason for this.
    private static final long P1 = 0x9E3779B185EBCA87L;
    private static final long P2 = 0xC2B2AE3D27D4EB4FL;

    private static final VarHandle LONGS_LE = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private static long round(long lane, long word) {
        return Long.rotateLeft(lane + word * P2, 31) * P1;
    }

    private void finishBulk(long tag, long l0, long l1, long l2, long l3) {
        this.mix(tag);
        this.mix(l0);
        this.mix(l1);
        this.mix(l2);
        this.mix(l3);
    }

    private static long chars4(char[] data, int i) {
        return (long) data[i] | ((long) data[i + 1] << 16) | ((long) data[i + 2] << 32) | ((long) data[i + 3] << 48);
    }

    public MeshInputHasher putChars(char[] data) {
        if (data == null) {
            return this.putAbsent();
        }

        int n = data.length;
        long l0 = 1, l1 = 2, l2 = 3, l3 = 4;
        int i = 0;

        for (; i + 16 <= n; i += 16) {
            l0 = round(l0, chars4(data, i));
            l1 = round(l1, chars4(data, i + 4));
            l2 = round(l2, chars4(data, i + 8));
            l3 = round(l3, chars4(data, i + 12));
        }

        for (; i + 4 <= n; i += 4) {
            l0 = round(l0, chars4(data, i));
        }

        long tail = 0;
        int shift = 0;

        for (; i < n; i++, shift += 16) {
            tail |= (long) data[i] << shift;
        }

        if (shift != 0) {
            l1 = round(l1, tail);
        }

        this.finishBulk(0xC0000000_00000000L | n, l0, l1, l2, l3);
        return this;
    }

    public MeshInputHasher putInts(int[] data) {
        if (data == null) {
            return this.putAbsent();
        }

        int n = data.length;
        long l0 = 1, l1 = 2, l2 = 3, l3 = 4;
        int i = 0;

        for (; i + 8 <= n; i += 8) {
            l0 = round(l0, (data[i] & 0xFFFFFFFFL) | ((long) data[i + 1] << 32));
            l1 = round(l1, (data[i + 2] & 0xFFFFFFFFL) | ((long) data[i + 3] << 32));
            l2 = round(l2, (data[i + 4] & 0xFFFFFFFFL) | ((long) data[i + 5] << 32));
            l3 = round(l3, (data[i + 6] & 0xFFFFFFFFL) | ((long) data[i + 7] << 32));
        }

        for (; i + 2 <= n; i += 2) {
            l0 = round(l0, (data[i] & 0xFFFFFFFFL) | ((long) data[i + 1] << 32));
        }

        if (i < n) {
            l1 = round(l1, data[i] & 0xFFFFFFFFL);
        }

        this.finishBulk(0xD0000000_00000000L | n, l0, l1, l2, l3);
        return this;
    }

    public MeshInputHasher putBytes(byte[] data) {
        if (data == null) {
            return this.putAbsent();
        }

        int n = data.length;
        long l0 = 1, l1 = 2, l2 = 3, l3 = 4;
        int i = 0;

        for (; i + 32 <= n; i += 32) {
            l0 = round(l0, (long) LONGS_LE.get(data, i));
            l1 = round(l1, (long) LONGS_LE.get(data, i + 8));
            l2 = round(l2, (long) LONGS_LE.get(data, i + 16));
            l3 = round(l3, (long) LONGS_LE.get(data, i + 24));
        }

        for (; i + 8 <= n; i += 8) {
            l0 = round(l0, (long) LONGS_LE.get(data, i));
        }

        long tail = 0;
        int shift = 0;

        for (; i < n; i++, shift += 8) {
            tail |= (data[i] & 0xFFL) << shift;
        }

        if (shift != 0) {
            l1 = round(l1, tail);
        }

        this.finishBulk(0xB0000000_00000000L | n, l0, l1, l2, l3);
        return this;
    }

    public long low() {
        return finish(this.a ^ Long.rotateLeft(this.b, 17));
    }

    public long high() {
        return finish(this.b ^ Long.rotateLeft(this.a, 41));
    }

    private static long finish(long x) {
        x ^= x >>> 33;
        x *= 0xFF51AFD7ED558CCDL;
        x ^= x >>> 33;
        x *= 0xC4CEB9FE1A85EC53L;
        x ^= x >>> 33;
        return x;
    }
}
