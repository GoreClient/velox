package org.taumc.velox.terrain;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.device.GlDriverInfo;
import org.taumc.velox.VeloxTerrainTuning;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-16: applies {@link MultiDrawDriverRules} to the current driver,
 * with the {@code velox.*} switches, and logs once when it turns indirect multidraw off.
 */
public final class MultiDrawDriverGate {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static GlDriverInfo lastLogged;

    private MultiDrawDriverGate() {
    }

    public static boolean allowsIndirect(GlDriverInfo info) {
        var decision = MultiDrawDriverRules.evaluate(info.getVendor(), info.getRenderer(), info.getVersion(),
                VeloxTerrainTuning.IGNORE_DRIVER_RULES, VeloxTerrainTuning.INDIRECT_DENY);

        if (!decision.allowed()) {
            logOnce(info, decision.reason());
        }

        return decision.allowed();
    }

    private static synchronized void logOnce(GlDriverInfo info, String reason) {
        if (info == lastLogged) {
            return;
        }

        lastLogged = info;
        LOGGER.warn("Velox: indirect multidraw is off for this driver ({}); using direct multidraw. "
                + "-Dvelox.ignoreDriverRules=true overrides the built-in rules.", reason);
    }
}
