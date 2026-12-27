package org.taumc.velox.ornithe;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-27: leaves out glass while chunks are built. The client sets it from the player's
// settings; everything is drawn unless they ask for this. 1 glass blocks, 2 panes, 4 the stained kinds of those too.
public final class ClearGlass {
    private static volatile int kinds;

    private ClearGlass() {
    }

    // Counts for chunks built after this: the caller has them built again.
    public static void hide(int which) {
        kinds = which;
    }

    public static int kinds() {
        return kinds;
    }

    public static boolean leavesOut(int kinds, boolean block, boolean pane, boolean stainedBlock, boolean stainedPane) {
        return block && (kinds & 1) != 0 || pane && (kinds & 2) != 0 || stainedBlock && (kinds & 5) == 5 || stainedPane && (kinds & 6) == 6;
    }
}
