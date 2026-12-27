package org.taumc.velox.platform;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;

/**
 * A dotted driver version with up to four numeric parts; missing parts are 0 when comparing. Velox, 2026-12-17.
 *
 * @param text the version as it appears in the driver string, for display
 */
public record DriverVersion(int major, int minor, int patch, int build, String text) implements Comparable<DriverVersion> {
    public static DriverVersion of(int major, int minor) {
        return new DriverVersion(major, minor, 0, 0, major + "." + minor);
    }

    public static DriverVersion of(int major, int minor, int patch) {
        return new DriverVersion(major, minor, patch, 0, major + "." + minor + "." + patch);
    }

    public static DriverVersion of(int major, int minor, int patch, int build) {
        return new DriverVersion(major, minor, patch, build, major + "." + minor + "." + patch + "." + build);
    }

    /** Builds a version from a match whose groups 1 to 4 are the parts; absent groups count as 0. */
    static @Nullable DriverVersion fromGroups(Matcher matcher) {
        int[] parts = new int[4];
        int groups = Math.min(4, matcher.groupCount());

        try {
            for (int i = 0; i < groups; i++) {
                String group = matcher.group(i + 1);
                parts[i] = group == null ? 0 : Integer.parseInt(group);
            }
        } catch (NumberFormatException e) {
            // A part too large for an int: not a version we can reason about.
            return null;
        }

        // The text runs from the first part to the end of the last part that matched.
        int start = matcher.start(1);
        int end = start;

        for (int i = 1; i <= groups; i++) {
            if (matcher.group(i) != null) {
                end = Math.max(end, matcher.end(i));
            }
        }

        String text = matcher.group().substring(start - matcher.start(), end - matcher.start());

        return new DriverVersion(parts[0], parts[1], parts[2], parts[3], text);
    }

    @Override
    public int compareTo(DriverVersion o) {
        int c = Integer.compare(this.major, o.major);

        if (c == 0) {
            c = Integer.compare(this.minor, o.minor);
        }

        if (c == 0) {
            c = Integer.compare(this.patch, o.patch);
        }

        if (c == 0) {
            c = Integer.compare(this.build, o.build);
        }

        return c;
    }

    public boolean isOlderThan(DriverVersion other) {
        return this.compareTo(other) < 0;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DriverVersion v && this.compareTo(v) == 0;
    }

    @Override
    public int hashCode() {
        return ((this.major * 31 + this.minor) * 31 + this.patch) * 31 + this.build;
    }

    @Override
    public String toString() {
        return this.text;
    }
}
