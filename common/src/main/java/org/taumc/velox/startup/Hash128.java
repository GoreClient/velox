package org.taumc.velox.startup;

/**
 * A 128-bit content hash for cache keys: Murmur3-style mixing over 64-bit words, written for Velox (a fork of
 * Celeritas, LGPL-3.0), 2026-12-17. Fast and well spread, not cryptographic; a deliberate collision only shows a wrong
 * texture from the user's own cache.
 *
 * <p>Use {@link Builder} to hash several values in sequence; every value is length-prefixed so different splits of the
 * same bytes give different hashes.</p>
 */
public record Hash128(long hi, long lo) {
    private static final long C1 = 0x87c37b91114253d5L;
    private static final long C2 = 0x4cf5ad432745937fL;

    public static Hash128 of(byte[] data) {
        return new Builder(0).bytes(data, 0, data.length).build();
    }

    /** 32 lower-case hex digits, usable as a file name. */
    public String hex() {
        return String.format("%016x%016x", this.hi, this.lo);
    }

    private static long fmix(long k) {
        k ^= k >>> 33;
        k *= 0xff51afd7ed558ccdL;
        k ^= k >>> 33;
        k *= 0xc4ceb9fe1a85ec53L;
        k ^= k >>> 33;
        return k;
    }

    public static final class Builder {
        private long h1;
        private long h2;
        private long length;

        /** @param domain separates unrelated uses of the hash (different kinds of key) */
        public Builder(long domain) {
            this.h1 = 0x9368e53c2f6af274L ^ domain;
            this.h2 = 0x586dcd208f7cd3fdL ^ Long.rotateLeft(domain, 32);
        }

        private void word(long w) {
            long k1 = w * C1;
            k1 = Long.rotateLeft(k1, 31);
            k1 *= C2;
            this.h1 ^= k1;
            this.h1 = Long.rotateLeft(this.h1, 27) + this.h2;
            this.h1 = this.h1 * 5 + 0x52dce729;

            long k2 = w * C2;
            k2 = Long.rotateLeft(k2, 33);
            k2 *= C1;
            this.h2 ^= k2;
            this.h2 = Long.rotateLeft(this.h2, 31) + this.h1;
            this.h2 = this.h2 * 5 + 0x38495ab5;

            this.length += 8;
        }

        public Builder longValue(long value) {
            this.word(value);
            return this;
        }

        public Builder intValue(int value) {
            this.word(value & 0xFFFFFFFFL);
            return this;
        }

        public Builder bytes(byte[] data, int offset, int count) {
            this.word(count);
            int end = offset + count;
            int i = offset;

            for (; i + 8 <= end; i += 8) {
                this.word((data[i] & 0xFFL)
                        | (data[i + 1] & 0xFFL) << 8
                        | (data[i + 2] & 0xFFL) << 16
                        | (data[i + 3] & 0xFFL) << 24
                        | (data[i + 4] & 0xFFL) << 32
                        | (data[i + 5] & 0xFFL) << 40
                        | (data[i + 6] & 0xFFL) << 48
                        | (data[i + 7] & 0xFFL) << 56);
            }

            if (i < end) {
                long tail = 0;

                for (int shift = 0; i < end; i++, shift += 8) {
                    tail |= (data[i] & 0xFFL) << shift;
                }

                this.word(tail);
            }

            return this;
        }

        /** An int array, or null (hashed differently from an empty array). */
        public Builder ints(int[] data) {
            if (data == null) {
                this.word(-1L);
                return this;
            }

            this.word(data.length);
            int i = 0;

            for (; i + 2 <= data.length; i += 2) {
                this.word((data[i] & 0xFFFFFFFFL) | ((long) data[i + 1] << 32));
            }

            if (i < data.length) {
                this.word(data[i] & 0xFFFFFFFFL);
            }

            return this;
        }

        public Hash128 build() {
            long a = this.h1 ^ this.length;
            long b = this.h2 ^ this.length;
            a += b;
            b += a;
            a = fmix(a);
            b = fmix(b);
            a += b;
            b += a;
            return new Hash128(a, b);
        }
    }
}
