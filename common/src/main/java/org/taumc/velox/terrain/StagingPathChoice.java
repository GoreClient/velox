package org.taumc.velox.terrain;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.VeloxTerrainTuning;

import java.util.Locale;

/**
 * Chooses how chunk mesh uploads are staged: through upstream's persistently mapped ring
 * ({@code MappedStagingBuffer}), or through its fallback, which re-specifies a scratch buffer with
 * {@code glBufferData} on every flush ("orphaning") and copies from it.
 *
 * <p>Added by Velox (a fork of Celeritas), 2026-12-16. This is the manual override that the self-calibration plan
 * (hardware-and-benchmarks.md, B8) keeps beside any automatic choice: it lets one machine compare both paths
 * without a rebuild. The parsing and the decision are pure, so they are unit-tested without a GPU.</p>
 */
public final class StagingPathChoice {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public enum Mode {
        /** Upstream's choice: the mapped ring wherever it is supported. */
        AUTO,
        /** The orphaning fallback, even where the mapped ring is supported. */
        FALLBACK
    }

    private StagingPathChoice() {
    }

    /**
     * Reads a {@code velox.stagingPath} value. {@code auto} and {@code mapped} (the mapped ring is only ever used
     * where it is supported) mean {@link Mode#AUTO}; {@code fallback} means {@link Mode#FALLBACK}. A missing, blank
     * or unknown value means {@link Mode#AUTO}, so a typo never changes behaviour.
     */
    public static Mode parse(String value) {
        if (value == null) {
            return Mode.AUTO;
        }

        return "fallback".equals(value.trim().toLowerCase(Locale.ROOT)) ? Mode.FALLBACK : Mode.AUTO;
    }

    /**
     * Whether the mapped ring should be used.
     *
     * @param mappedSupported what {@code MappedStagingBuffer.isSupported} reports for this device
     */
    public static boolean useMapped(boolean mappedSupported, Mode mode) {
        return mappedSupported && mode != Mode.FALLBACK;
    }

    /**
     * {@link #useMapped(boolean, Mode)} with the configured mode, logging a line when the override changes the
     * outcome (the capability line still reports what the device supports).
     */
    public static boolean useMapped(boolean mappedSupported) {
        boolean useMapped = useMapped(mappedSupported, VeloxTerrainTuning.STAGING_PATH);

        if (mappedSupported && !useMapped) {
            LOGGER.info("Velox: staging chunk uploads through the fallback buffer (-Dvelox.stagingPath=fallback); "
                    + "the mapped ring is supported but not used.");
        }

        return useMapped;
    }
}
