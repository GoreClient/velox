package org.taumc.velox.text;

import org.apache.logging.log4j.LogManager;

import java.util.function.Consumer;

/**
 * Counters for {@code -Dvelox.textCache}: hits and misses, and in {@code verify} mode the number of cached strings
 * compared with vanilla's freshly built ones and how many differed (the first {@link #MAX_LOGGED} differences are logged
 * with both values). Render thread only.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class TextCacheStats {
    public static final int MAX_LOGGED = 8;

    private final String label;
    private final Consumer<String> log;
    private long hits;
    private long misses;
    private long checks;
    private long mismatches;

    public TextCacheStats(String label, Consumer<String> log) {
        this.label = label;
        this.log = log;
    }

    /** Stats that log to the "Velox" logger. */
    public static TextCacheStats create(String label) {
        var logger = LogManager.getLogger("Velox");
        return new TextCacheStats(label, message -> logger.warn(message));
    }

    public void hit() {
        this.hits++;
    }

    public void miss() {
        this.misses++;
    }

    /**
     * Compares a cached value with vanilla's (verify mode). Returns whether they are equal; a difference is counted and,
     * for the first few, logged with {@code what} naming the kind of text.
     */
    public boolean check(String what, Object cached, Object vanilla) {
        this.checks++;

        if (cached == null ? vanilla == null : cached.equals(vanilla)) {
            return true;
        }

        if (++this.mismatches <= MAX_LOGGED) {
            this.log.accept("Velox " + this.label + "=verify: " + what + " differs: cached \"" + cached + "\", vanilla \""
                    + vanilla + "\"" + (this.mismatches == MAX_LOGGED ? " (further differences are counted, not logged)" : ""));
        }

        return false;
    }

    public long hits() {
        return this.hits;
    }

    public long misses() {
        return this.misses;
    }

    public long checks() {
        return this.checks;
    }

    public long mismatches() {
        return this.mismatches;
    }

    /** One F3 line: hits and misses, plus checks and mismatches when any check ran. */
    public String debugLine() {
        String line = "Velox " + this.label + ": " + this.hits + " hits, " + this.misses + " misses";
        return this.checks == 0 ? line : line + ", verify " + this.checks + " checks, " + this.mismatches + " mismatches";
    }
}
