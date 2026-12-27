package org.taumc.velox.platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Known driver problems, from the public
 * reports (Sodium's driver wiki, Intel KB 000102993, AMD's 22.7.1 release). Pure: it only reads the parsed
 * strings, the tier and the OS, so every rule is unit-tested. The checks only warn; none changes behaviour.
 * Velox, 2026-12-17.
 */
public final class DriverHealth {
    private DriverHealth() {
    }

    public enum Severity {
        INFO,
        WARN,
        SEVERE
    }

    /**
     * @param key   stable id, for tests and bug reports
     * @param title a few words for the F3 screen
     * @param detail one or two sentences for the log
     */
    public record Issue(Severity severity, String key, String title, String detail) {
    }

    /** Sodium's driver wiki: NVIDIA drivers before 536.23 can't have threaded optimisation turned off by the game. */
    static final DriverVersion NVIDIA_MIN = DriverVersion.of(536, 23);
    /** Sodium's driver wiki: Gen7 Intel on Windows Update drivers freezes or crashes; 10.18.10.5161 fixes it. */
    static final DriverVersion INTEL_GEN7_MIN = DriverVersion.of(10, 18, 10, 5161);
    /** Sodium's driver wiki: Mesa broke Vega from 23.1.1 and fixed it in 24.0.4. */
    static final DriverVersion MESA_VEGA_BROKEN_FROM = DriverVersion.of(23, 1, 1);
    static final DriverVersion MESA_VEGA_FIXED_IN = DriverVersion.of(24, 0, 4);

    // GFX9 parts: discrete Vega and the Vega-based APUs, by marketing name or Mesa's chip name.
    private static final Pattern VEGA = Pattern.compile("vega|\\b(vega10|vega12|vega20|raven2?|picasso|renoir)\\b");

    public static List<Issue> check(DriverProfile p, GpuTier tier, HostOs os) {
        List<Issue> issues = new ArrayList<>();
        String renderer = p.renderer().toLowerCase(Locale.ROOT);

        if (p.vendor() == GpuVendor.SOFTWARE) {
            issues.add(new Issue(Severity.SEVERE, "software-renderer", "software OpenGL renderer",
                    "OpenGL is running on a software renderer (" + p.renderer() + "), so the GPU isn't used at all. "
                            + "Install the GPU vendor's driver."));
        }

        if (p.vendor() == GpuVendor.D3D12_LAYER) {
            issues.add(new Issue(Severity.WARN, "d3d12-layer", "GL translated to Direct3D 12",
                    "OpenGL is being translated to Direct3D 12 by Microsoft's mapping layer (" + p.renderer() + "). "
                            + "Expect lower performance; install a native OpenGL driver if the GPU has one."));
        }

        if (tier == GpuTier.BELOW_FLOOR) {
            String extra = p.vendor() == GpuVendor.INTEL && os == HostOs.WINDOWS && p.glMajor() == 3 && p.glMinor() <= 1
                    ? " This looks like a Sandy Bridge-era Intel GPU, which Velox doesn't support." : "";
            issues.add(new Issue(Severity.SEVERE, "below-floor", "GPU below Velox's minimum",
                    "GL " + p.glMajor() + "." + p.glMinor() + " without base-vertex draws or gpu_shader4: terrain "
                            + "rendering will fail or be wrong." + extra));
        }

        if (!p.mesa() && os == HostOs.WINDOWS) {
            checkWindowsDriver(p, renderer, issues);
        }

        if (p.mesa() && p.vendor() == GpuVendor.AMD && p.driverVersion() != null && VEGA.matcher(renderer).find()
                && !p.driverVersion().isOlderThan(MESA_VEGA_BROKEN_FROM) && p.driverVersion().isOlderThan(MESA_VEGA_FIXED_IN)) {
            issues.add(new Issue(Severity.WARN, "mesa-vega", "Mesa " + p.driverVersion() + " Vega bug",
                    "Mesa " + p.driverVersion() + " has a rendering bug on Vega (GFX9) GPUs, fixed in 24.0.4. Update Mesa."));
        }

        if (os == HostOs.MACOS) {
            issues.add(new Issue(Severity.INFO, "macos-legacy-context", "macOS legacy GL context",
                    "macOS only offers a GL 2.1 context to a game that uses the fixed-function pipeline, so Velox runs "
                            + "at its lowest tier. macOS support is best effort."));
        }

        return issues;
    }

    private static void checkWindowsDriver(DriverProfile p, String renderer, List<Issue> issues) {
        DriverVersion v = p.driverVersion();

        switch (p.vendor()) {
            case NVIDIA -> {
                if (v != null && v.isOlderThan(NVIDIA_MIN)) {
                    issues.add(new Issue(Severity.WARN, "nvidia-old-driver", "NVIDIA driver " + v + " is old",
                            "NVIDIA driver " + v + " is older than 536.23. Older drivers can't have threaded "
                                    + "optimisation turned off by the game, which causes stutter and crashes with "
                                    + "Sodium-lineage renderers. Update the driver."));
                }
            }
            case AMD -> {
                if (p.isAmdLegacyGlDriver()) {
                    issues.add(new Issue(Severity.WARN, "amd-legacy-gl", "old AMD OpenGL driver",
                            "This AMD driver predates the OpenGL rewrite in Adrenalin 22.7.1, which AMD says is up to "
                                    + "92% faster. Update the driver, and compare 1% lows as well as average FPS "
                                    + "afterwards (one test saw lows drop)."));
                }
            }
            case INTEL -> {
                if (v != null && v.major() == 10 && v.minor() == 18 && v.patch() == 10 && v.isOlderThan(INTEL_GEN7_MIN)) {
                    issues.add(new Issue(Severity.WARN, "intel-gen7-old-driver", "old Intel Gen7 driver",
                            "Intel driver " + v + " (Gen7) is known to freeze or crash Sodium-lineage renderers. "
                                    + "Install 10.18.10.5161 or newer from Intel instead of the Windows Update driver."));
                }

                if (p.isIntelArc()) {
                    issues.add(new Issue(Severity.INFO, "intel-arc-frames-in-flight", "Intel Arc: keep 4 frames in flight",
                            "Intel Arc presents frames erratically when the CPU may run fewer than 4 frames ahead "
                                    + "(Intel KB 000102993). Don't lower frames in flight below 4 on this GPU."));
                }
            }
            default -> {
            }
        }
    }

    /** The highest severity in the list, or null if it is empty. */
    public static Severity worst(List<Issue> issues) {
        Severity worst = null;

        for (Issue issue : issues) {
            if (worst == null || issue.severity().ordinal() > worst.ordinal()) {
                worst = issue.severity();
            }
        }

        return worst;
    }
}
