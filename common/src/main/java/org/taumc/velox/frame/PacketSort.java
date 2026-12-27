package org.taumc.velox.frame;

/**
 * Stable sort of packet keys carrying their packet indices, without allocating once the scratch arrays are big enough:
 * insertion sort for runs of 32, then bottom-up merges. Stable, so packets with equal keys keep submission order (the
 * plan's "packet index" key bits, without spending key bits on it). Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public final class PacketSort {
    private static final int RUN = 32;

    private long[] scratchKeys = new long[0];
    private int[] scratchIndices = new int[0];

    /** Sorts {@code keys[0..n)} ascending, moving {@code indices} with them. */
    public void sort(long[] keys, int[] indices, int n) {
        if (n < 2) {
            return;
        }

        for (int lo = 0; lo < n; lo += RUN) {
            insertionSort(keys, indices, lo, Math.min(n, lo + RUN));
        }

        if (n <= RUN) {
            return;
        }

        if (this.scratchKeys.length < n) {
            int capacity = Math.max(n, this.scratchKeys.length * 2);
            this.scratchKeys = new long[capacity];
            this.scratchIndices = new int[capacity];
        }

        long[] srcK = keys;
        int[] srcI = indices;
        long[] dstK = this.scratchKeys;
        int[] dstI = this.scratchIndices;

        for (int width = RUN; width < n; width *= 2) {
            for (int lo = 0; lo < n; lo += 2 * width) {
                int mid = Math.min(n, lo + width);
                int hi = Math.min(n, lo + 2 * width);
                merge(srcK, srcI, dstK, dstI, lo, mid, hi);
            }

            long[] tk = srcK;
            srcK = dstK;
            dstK = tk;
            int[] ti = srcI;
            srcI = dstI;
            dstI = ti;
        }

        if (srcK != keys) {
            System.arraycopy(srcK, 0, keys, 0, n);
            System.arraycopy(srcI, 0, indices, 0, n);
        }
    }

    private static void insertionSort(long[] keys, int[] indices, int lo, int hi) {
        for (int i = lo + 1; i < hi; i++) {
            long k = keys[i];
            int v = indices[i];
            int j = i - 1;

            while (j >= lo && keys[j] > k) { // strictly greater: equal keys stay in order
                keys[j + 1] = keys[j];
                indices[j + 1] = indices[j];
                j--;
            }

            keys[j + 1] = k;
            indices[j + 1] = v;
        }
    }

    private static void merge(long[] sk, int[] si, long[] dk, int[] di, int lo, int mid, int hi) {
        int a = lo;
        int b = mid;

        for (int o = lo; o < hi; o++) {
            if (a < mid && (b >= hi || sk[a] <= sk[b])) { // left first on ties
                dk[o] = sk[a];
                di[o] = si[a++];
            } else {
                dk[o] = sk[b];
                di[o] = si[b++];
            }
        }
    }
}
