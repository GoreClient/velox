package org.taumc.velox.frontend;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * The list of Velox's optional front-end mixins, kept in the front end's {@code mixins.velox.json} under the key
 * {@code "veloxMixins"} so a feature can be dropped by deleting its entries there. Each entry is
 * {@code <feature>.<ClassName>} relative to the mixin package; the feature (the first segment) names the switch that
 * turns it on ({@link org.taumc.velox.VeloxFrontendTuning#mixinFeatureEnabled(String)}).
 *
 * <p>A tiny reader rather than a JSON library: the mixin config plugin runs before the game's libraries are set up on
 * every Minecraft version the front end builds, so it depends on nothing. It reads the first array after the key and
 * takes every string in it.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17.</p>
 */
public final class VeloxMixinList {
    public static final String KEY = "\"veloxMixins\"";

    private VeloxMixinList() {
    }

    /** {@return the entries listed under {@link #KEY}, in order, or an empty list when the key is missing} */
    public static List<String> parse(String json) {
        int key = json.indexOf(KEY);

        if (key < 0) {
            return Collections.emptyList();
        }

        int open = json.indexOf('[', key + KEY.length());
        int close = open < 0 ? -1 : json.indexOf(']', open);

        if (open < 0 || close < 0) {
            return Collections.emptyList();
        }

        List<String> entries = new ArrayList<>();
        int i = open + 1;

        while (i < close) {
            int start = json.indexOf('"', i);

            if (start < 0 || start > close) {
                break;
            }

            int end = json.indexOf('"', start + 1);

            if (end < 0 || end > close) {
                break;
            }

            String entry = json.substring(start + 1, end).trim();

            if (!entry.isEmpty()) {
                entries.add(entry);
            }

            i = end + 1;
        }

        return entries;
    }

    /** {@return the feature an entry belongs to: the text before its first dot, or "" when it has none} */
    public static String feature(String entry) {
        int dot = entry.indexOf('.');
        return dot < 0 ? "" : entry.substring(0, dot);
    }

    /** The outcome of {@link #select}: which entries to apply, and why the others aren't applied. */
    public static final class Selection {
        public final List<String> applied = new ArrayList<>();
        public final List<String> switchedOff = new ArrayList<>();
        public final List<String> missing = new ArrayList<>();

        /** One log line, or {@code null} when nothing is listed. */
        public String summary() {
            if (this.applied.isEmpty() && this.switchedOff.isEmpty() && this.missing.isEmpty()) {
                return null;
            }

            return "Velox front-end mixins: " + this.applied.size() + " applied " + this.applied + ", "
                    + this.switchedOff.size() + " switched off, " + this.missing.size() + " not built for this version";
        }
    }

    /**
     * Splits entries into applied, switched off (their feature's switch is off) and missing (no class for this
     * Minecraft version: Velox's front-end features exist only on 1.8.9).
     */
    public static Selection select(List<String> entries, Predicate<String> featureEnabled, Predicate<String> classExists) {
        Selection selection = new Selection();

        for (String entry : entries) {
            if (!classExists.test(entry)) {
                selection.missing.add(entry);
            } else if (!featureEnabled.test(feature(entry))) {
                selection.switchedOff.add(entry);
            } else {
                selection.applied.add(entry);
            }
        }

        return selection;
    }
}
