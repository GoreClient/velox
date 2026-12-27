package org.taumc.velox.terrain;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-16: how an indirect command list is split into calls of at most
 * {@code -Dvelox.maxIndirectDraws} draws each.
 */
public final class IndirectDrawSplit {
    private IndirectDrawSplit() {
    }

    /**
     * {@return how many draws each call issues (the last call may issue fewer)}
     *
     * @param totalDraws draws in the command list
     * @param cap        most draws per call; 0 or less means no cap
     */
    public static int drawsPerCall(int totalDraws, int cap) {
        return cap <= 0 ? Math.max(totalDraws, 1) : cap;
    }

    /** {@return how many calls a command list of {@code totalDraws} draws takes} */
    public static int callCount(int totalDraws, int cap) {
        if (totalDraws <= 0) {
            return 0;
        }

        int perCall = drawsPerCall(totalDraws, cap);

        return (int) (((long) totalDraws + perCall - 1) / perCall);
    }
}
