package org.taumc.velox;

import java.util.Locale;

/**
 * Velox's tuning switches, read once from JVM system properties ({@code -Dvelox.<name>=<value>}).
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-16. Every switch here exists so a change can be
 * turned off or compared against upstream's behaviour on real hardware without rebuilding.</p>
 */
public final class VeloxTuning {
    static { VeloxExperimentalProfile.initialize(); }

    private VeloxTuning() {
    }

    /**
     * Most bytes of first-time section meshes uploaded in one frame, in KiB. Rebuilds of already drawn sections, sorts,
     * empty results and sections near the camera are never held back. 0 turns the budget off (upstream behaviour).
     */
    public static final int UPLOAD_BUDGET_KIB = Math.max(0, Integer.getInteger("velox.uploadBudgetKiB", 4096));

    /** Sections whose centre is within this many blocks of the camera always upload in the frame they finish. */
    public static final int UPLOAD_EXEMPT_RADIUS_BLOCKS = Math.max(0, Integer.getInteger("velox.uploadExemptRadius", 32));

    /** How terrain multidraws are issued. AUTO keeps upstream's per-driver choice. */
    public static final MultiDrawMode MULTIDRAW_MODE = MultiDrawMode.parse(System.getProperty("velox.multidraw", "auto"));

    /** Logs the GL capability line at startup (on by default; it is one line). */
    public static final boolean LOG_CAPABILITIES = !"false".equalsIgnoreCase(System.getProperty("velox.logCapabilities", "true"));

    public static long uploadBudgetBytes() {
        return (long) UPLOAD_BUDGET_KIB * 1024L;
    }

    public enum MultiDrawMode {
        /** Upstream's choice: indirect only where the driver is known to benefit (Mesa radeonsi). */
        AUTO,
        /** Always {@code glMultiDrawElementsBaseVertex}. */
        DIRECT,
        /** {@code glMultiDrawElementsIndirect} wherever the context supports it (GL 4.3 or ARB_multi_draw_indirect). */
        INDIRECT;

        static MultiDrawMode parse(String value) {
            try {
                return valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return AUTO;
            }
        }
    }
}
