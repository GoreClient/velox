package org.taumc.velox.platform;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What {@code GL_VENDOR}, {@code GL_RENDERER} and {@code GL_VERSION} say about the driver: who made the GPU, the
 * driver's own version where the string carries one, and the GL version. Pure parsing, so it is unit-tested with
 * strings from real drivers. Velox, 2026-12-17.
 *
 * @param driverVersion the vendor's driver version: NVIDIA's release (546.33), Mesa's release (24.0.4), Intel's Windows
 *                      build (31.0.101.5186) or AMD's Adrenalin release (23.11.1); null when the string carries none
 * @param amdLegacyBuild for AMD's Windows driver: the GL build number in versions like {@code 4.6.14830}, which only
 *                       drivers before the Adrenalin 22.7.1 OpenGL rewrite report (the rewrite reports {@code 4.6.0});
 *                       0 otherwise
 */
public record DriverProfile(GpuVendor vendor, String vendorString, String renderer, String version, int glMajor,
                            int glMinor, boolean mesa, @Nullable DriverVersion driverVersion, int amdLegacyBuild) {
    private static final Pattern GL_VERSION = Pattern.compile("^\\s*(\\d+)\\.(\\d+)");
    private static final Pattern MESA = Pattern.compile("\\bMesa (\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private static final Pattern NVIDIA = Pattern.compile("\\bNVIDIA (\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private static final Pattern INTEL_BUILD = Pattern.compile("\\bBuild (\\d+)\\.(\\d+)\\.(\\d+)\\.(\\d+)");
    private static final Pattern AMD_CONTEXT = Pattern.compile("\\bContext (\\d+)\\.(\\d+)\\.(\\d+)");
    private static final Pattern AMD_LEGACY_BUILD = Pattern.compile("^\\s*\\d+\\.\\d+\\.(\\d{4,})\\b");
    private static final Pattern SOFTWARE = Pattern.compile(
            "gdi generic|microsoft basic render|llvmpipe|softpipe|swiftshader|software rasterizer|softwarerenderer");
    private static final Pattern ARC = Pattern.compile("\\barc\\b");

    public static DriverProfile parse(String vendorString, String renderer, String version) {
        vendorString = nullToEmpty(vendorString);
        renderer = nullToEmpty(renderer);
        version = nullToEmpty(version);

        int glMajor = 0, glMinor = 0;
        Matcher gl = GL_VERSION.matcher(version);

        if (gl.find()) {
            try {
                glMajor = Integer.parseInt(gl.group(1));
                glMinor = Integer.parseInt(gl.group(2));
            } catch (NumberFormatException ignored) {
                // leave 0.0
            }
        }

        boolean mesa = MESA.matcher(version).find();
        GpuVendor vendor = classifyVendor(vendorString, renderer);
        DriverVersion driverVersion = null;
        int amdLegacyBuild = 0;

        if (mesa) {
            driverVersion = find(MESA, version);
        } else {
            switch (vendor) {
                case NVIDIA -> driverVersion = find(NVIDIA, version);
                case INTEL -> driverVersion = find(INTEL_BUILD, version);
                case AMD -> {
                    driverVersion = find(AMD_CONTEXT, version);
                    Matcher legacy = AMD_LEGACY_BUILD.matcher(version);

                    if (legacy.find()) {
                        try {
                            amdLegacyBuild = Integer.parseInt(legacy.group(1));
                        } catch (NumberFormatException ignored) {
                            // leave 0
                        }
                    }
                }
                default -> {
                }
            }
        }

        return new DriverProfile(vendor, vendorString, renderer, version, glMajor, glMinor, mesa, driverVersion, amdLegacyBuild);
    }

    static GpuVendor classifyVendor(String vendorString, String renderer) {
        String v = vendorString.toLowerCase(Locale.ROOT);
        String r = renderer.toLowerCase(Locale.ROOT);

        if (SOFTWARE.matcher(r).find()) {
            return GpuVendor.SOFTWARE;
        }

        if (r.startsWith("d3d12 (")) {
            return GpuVendor.D3D12_LAYER;
        }

        if (v.contains("nvidia") || v.contains("nouveau")) {
            return GpuVendor.NVIDIA;
        }

        if (v.contains("ati technologies") || v.contains("advanced micro devices") || v.equals("amd")
                || v.startsWith("amd ")) {
            return GpuVendor.AMD;
        }

        if (v.contains("intel")) {
            return GpuVendor.INTEL;
        }

        if (v.contains("apple")) {
            return GpuVendor.APPLE;
        }

        // Mesa drivers often report "Mesa", "Mesa/X.org" or "X.Org" as the vendor; the renderer names the GPU.
        if (r.contains("radeon") || r.startsWith("amd ")) {
            return GpuVendor.AMD;
        }

        if (r.contains("intel")) {
            return GpuVendor.INTEL;
        }

        if (r.contains("nvidia") || r.contains("geforce") || r.startsWith("nv")) {
            return GpuVendor.NVIDIA;
        }

        return GpuVendor.OTHER;
    }

    private static @Nullable DriverVersion find(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? DriverVersion.fromGroups(m) : null;
    }

    private static String nullToEmpty(@Nullable String s) {
        return s == null ? "" : s;
    }

    /** True for AMD's Windows OpenGL driver from before the Adrenalin 22.7.1 rewrite. */
    public boolean isAmdLegacyGlDriver() {
        return this.vendor == GpuVendor.AMD && !this.mesa && this.amdLegacyBuild > 0;
    }

    public boolean isIntelArc() {
        return this.vendor == GpuVendor.INTEL && ARC.matcher(this.renderer.toLowerCase(Locale.ROOT)).find();
    }

    /** One short line for F3 and the log: vendor, driver version and GL version. */
    public String summary() {
        StringBuilder sb = new StringBuilder(this.vendor.displayName());

        if (this.mesa) {
            sb.append(" (Mesa");

            if (this.driverVersion != null) {
                sb.append(' ').append(this.driverVersion);
            }

            sb.append(')');
        } else if (this.driverVersion != null) {
            sb.append(' ').append(this.driverVersion);
        } else if (this.isAmdLegacyGlDriver()) {
            sb.append(" (pre-22.7.1 GL driver)");
        }

        return sb.append(", GL ").append(this.glMajor).append('.').append(this.glMinor).toString();
    }
}
