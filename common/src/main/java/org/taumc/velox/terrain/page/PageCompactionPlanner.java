package org.taumc.velox.terrain.page;

/**
 * Velox (a fork of Celeritas), 2026-12-17: decides which terrain page to empty ({@code -Dvelox.pageArena}). Pages
 * are fixed-size, so a world that loaded and then unloaded a lot of terrain can be left with several pages each a
 * fraction full; their regions are moved out a few per frame (budgeted) and the empty page is freed.
 */
public final class PageCompactionPlanner {
    private PageCompactionPlanner() {
    }

    /** A page is a candidate for emptying when less than this share of it is in use. */
    public static final double EVACUATE_BELOW = 0.40;

    /**
     * {@return the index of the page to empty, or -1} The emptiest page under {@link #EVACUATE_BELOW}, if there is
     * more than one page and the other pages' free space could take everything in it.
     *
     * @param used     units in use per page (region spans)
     * @param capacity units per page
     * @param count    number of pages (entries of the arrays that are valid)
     */
    public static int pickPageToEmpty(long[] used, long[] capacity, int count) {
        if (count < 2) {
            return -1;
        }

        int best = -1;
        double bestShare = EVACUATE_BELOW;
        long totalFree = 0;

        for (int i = 0; i < count; i++) {
            totalFree += capacity[i] - used[i];
        }

        for (int i = 0; i < count; i++) {
            if (capacity[i] <= 0 || used[i] == 0) {
                continue;
            }

            double share = (double) used[i] / capacity[i];

            if (share < bestShare) {
                long freeElsewhere = totalFree - (capacity[i] - used[i]);

                // Leave a margin: spans need contiguous room, not just free units in total
                if (freeElsewhere >= used[i] * 2) {
                    best = i;
                    bestShare = share;
                }
            }
        }

        return best;
    }

    /**
     * {@return the span length to move a region arena into} Its used units plus a quarter for growth, at least
     * {@code minimum}, never more than the span it has now (moving is also the chance to give back slack).
     */
    public static int relocatedLength(int usedUnits, int currentLength, int minimum) {
        long target = Math.max((long) minimum, usedUnits + (long) usedUnits / 4);
        return (int) Math.min(Math.max(target, usedUnits), Math.max(currentLength, usedUnits));
    }
}
