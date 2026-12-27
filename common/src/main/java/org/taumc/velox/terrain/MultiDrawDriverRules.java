package org.taumc.velox.terrain;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-16: which drivers must not use indirect multidraw
 * ({@code glMultiDrawElementsIndirect}), decided from the {@code GL_VENDOR}, {@code GL_RENDERER} and
 * {@code GL_VERSION} strings alone, so the rules can be unit-tested without a GL context.
 *
 * <p>Built-in rule, from public Intel and Khronos forum reports of indirect multidraw crashing, flickering or raising
 * {@code GL_INVALID_OPERATION} on older Intel Windows drivers (fixes landed around build 31.0.101.5518):</p>
 * <ul>
 *   <li>Intel's own Windows/Linux-proprietary driver (not Mesa) older than build {@code x.x.101.5518}, or whose build
 *   can't be read, is denied.</li>
 * </ul>
 *
 * <p>Users can add their own rule with {@code -Dvelox.indirectDeny=<regex>} and turn the built-in rule off with
 * {@code -Dvelox.ignoreDriverRules=true}. A denied driver uses the direct multidraw path, which every driver supports.
 * Upstream's automatic choice only picks indirect on Mesa radeonsi, so today the built-in rule only changes what
 * {@code -Dvelox.multidraw=indirect} does on old Intel drivers.</p>
 */
public final class MultiDrawDriverRules {
    /** Same test as {@code GlDriverInfo}: Mesa appends "Mesa &lt;release&gt;" to every version string. */
    private static final Pattern MESA_VERSION = Pattern.compile("\\bMesa \\d");

    /** Intel's Windows driver reports e.g. {@code "4.6.0 - Build 31.0.101.5518"}. */
    private static final Pattern INTEL_BUILD = Pattern.compile("Build (\\d+)\\.(\\d+)\\.(\\d+)\\.(\\d+)");

    /**
     * Oldest Intel build allowed indirect multidraw: the last two fields of the four-part version, which Intel
     * documents as the build number ({@code 101.5518}). Older numbering schemes ({@code 10.18.10.5161},
     * {@code 27.20.100.8681}) have a smaller third field, so they compare as older.
     */
    static final int INTEL_MIN_BUILD_MAJOR = 101;
    static final int INTEL_MIN_BUILD_MINOR = 5518;

    private MultiDrawDriverRules() {
    }

    /**
     * The outcome for one driver.
     *
     * @param allowed whether indirect multidraw may be used
     * @param reason  a short description of the rule that denied it, or {@code null} when allowed
     */
    public record Decision(boolean allowed, @Nullable String reason) {
        static final Decision ALLOW = new Decision(true, null);

        static Decision deny(String reason) {
            return new Decision(false, reason);
        }
    }

    /**
     * Decide whether indirect multidraw may be used on this driver.
     *
     * @param ignoreBuiltIn skip the built-in rules (user rules still apply)
     * @param userDeny      a user rule matched against {@code "<vendor> | <renderer> | <version>"}, or {@code null}
     */
    public static Decision evaluate(String vendor, String renderer, String version,
                                    boolean ignoreBuiltIn, @Nullable Pattern userDeny) {
        vendor = vendor == null ? "" : vendor;
        renderer = renderer == null ? "" : renderer;
        version = version == null ? "" : version;

        if (userDeny != null && userDeny.matcher(vendor + " | " + renderer + " | " + version).find()) {
            return Decision.deny("matches -Dvelox.indirectDeny");
        }

        if (ignoreBuiltIn) {
            return Decision.ALLOW;
        }

        if (isIntelProprietary(vendor, version)) {
            int[] build = parseIntelBuild(version);

            if (build == null) {
                return Decision.deny("Intel driver with an unreadable build number");
            }

            if (compareBuild(build[2], build[3], INTEL_MIN_BUILD_MAJOR, INTEL_MIN_BUILD_MINOR) < 0) {
                return Decision.deny("Intel driver build " + build[2] + "." + build[3] + " is older than "
                        + INTEL_MIN_BUILD_MAJOR + "." + INTEL_MIN_BUILD_MINOR);
            }
        }

        return Decision.ALLOW;
    }

    /** Intel's own driver: an Intel vendor string and no Mesa version. Mesa's iris and crocus are not affected. */
    static boolean isIntelProprietary(String vendor, String version) {
        return vendor.toLowerCase(Locale.ROOT).contains("intel") && !MESA_VERSION.matcher(version).find();
    }

    /** {@return the four fields of Intel's {@code Build a.b.c.d}, or {@code null} if the version has none} */
    @Nullable
    static int[] parseIntelBuild(String version) {
        Matcher matcher = INTEL_BUILD.matcher(version);

        if (!matcher.find()) {
            return null;
        }

        try {
            return new int[] {
                    Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)), Integer.parseInt(matcher.group(4))
            };
        } catch (NumberFormatException e) {
            // A field too long for an int; treat the build as unreadable.
            return null;
        }
    }

    private static int compareBuild(int major, int minor, int otherMajor, int otherMinor) {
        if (major != otherMajor) {
            return Integer.compare(major, otherMajor);
        }

        return Integer.compare(minor, otherMinor);
    }
}
