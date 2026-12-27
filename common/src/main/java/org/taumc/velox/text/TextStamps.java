package org.taumc.velox.text;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Change counters for cached text that depends on the client scoreboard and the tab list. The front end bumps them at
 * the start of the network handlers that change those (scores, objectives, display slots, teams, player-info and
 * tab-list header/footer packets, joining and respawning), on the network thread and again on the main thread, so a
 * reader on the render thread sees a new value before or with the change. Atomic, because both threads bump.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.textCache}).</p>
 */
public final class TextStamps {
    private static final AtomicInteger SCOREBOARD = new AtomicInteger();
    private static final AtomicInteger PLAYERS = new AtomicInteger();
    // Replaced (never mutated) whenever teams change, so a cache entry can hold it as a by-reference key.
    private static volatile Object teams = new Object();

    private TextStamps() {
    }

    /** Scores, objectives, display slots or teams changed (teams also change tab-list names and order). */
    public static void scoreboardChanged() {
        SCOREBOARD.incrementAndGet();
        PLAYERS.incrementAndGet();
    }

    /** Teams changed (their members, names, prefixes, suffixes): also a scoreboard and tab-list change. */
    public static void teamsChanged() {
        teams = new Object();
        scoreboardChanged();
    }

    /**
     * A token that is a new object after every {@link #teamsChanged()}: a by-reference cache key for text that depends
     * on teams in ways the caller can't cheaply key on directly (a non-player entity's team is looked up by its UUID
     * string, which would allocate).
     */
    public static Object teamsToken() {
        return teams;
    }

    /** Tab-list entries, their names or game modes, or the header and footer changed. */
    public static void playersChanged() {
        PLAYERS.incrementAndGet();
    }

    /** Joined or respawned: everything may be new. */
    public static void worldChanged() {
        teamsChanged();
    }

    public static int scoreboard() {
        return SCOREBOARD.get();
    }

    public static int players() {
        return PLAYERS.get();
    }
}
