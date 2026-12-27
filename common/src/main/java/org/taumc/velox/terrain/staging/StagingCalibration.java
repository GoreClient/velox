package org.taumc.velox.terrain.staging;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the pure part of the staging self-calibration ({@code -Dvelox.calibrateStaging},
 * off by default): how a candidate is scored, how the winner is chosen, and how
 * the answer is stored per driver. The GL part is {@link StagingCalibrator}.
 */
public final class StagingCalibration {
    /** Bump when the benchmark changes, so stored answers from an older benchmark are measured again. */
    public static final int FORMAT = 1;

    /** A single call slower than this is a stall, the pathology the calibration hunts. */
    public static final long STALL_NANOS = 2_000_000L;

    /** Added to a candidate's score for each stalled round. */
    public static final long STALL_PENALTY_NANOS = 5_000_000L;

    /** The fallback must beat the mapped ring (upstream's choice) by this fraction to be chosen. */
    public static final double MARGIN = 0.10;

    public enum Choice {
        /** The mapped ring (upstream's choice where it is supported). */
        MAPPED,
        /** The orphaning fallback. */
        FALLBACK,
        /** Calibration failed (GL error, timeout, exception): keep upstream's choice. */
        UPSTREAM;

        public static Choice parse(String value) {
            if (value == null) {
                return null;
            }

            try {
                return Choice.valueOf(value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** One round of one candidate: CPU time of its calls, GPU time of its copies, the slowest call, any GL error. */
    public record Sample(long cpuNanos, long gpuNanos, long worstCallNanos, boolean glError) {
    }

    private StagingCalibration() {
    }

    /**
     * {@return a candidate's score in nanoseconds, lower is better} The median over rounds of CPU plus GPU time, plus
     * {@link #STALL_PENALTY_NANOS} for each round with a call over {@link #STALL_NANOS}; infinite with any GL error or
     * no rounds.
     */
    public static double score(List<Sample> samples) {
        if (samples.isEmpty()) {
            return Double.POSITIVE_INFINITY;
        }

        List<Long> totals = new ArrayList<>();
        int stalls = 0;

        for (Sample sample : samples) {
            if (sample.glError()) {
                return Double.POSITIVE_INFINITY;
            }

            totals.add(sample.cpuNanos() + sample.gpuNanos());

            if (sample.worstCallNanos() > STALL_NANOS) {
                stalls++;
            }
        }

        Collections.sort(totals);
        int n = totals.size();
        double median = (n & 1) == 1 ? totals.get(n / 2) : (totals.get(n / 2 - 1) + totals.get(n / 2)) / 2.0;
        return median + (double) stalls * STALL_PENALTY_NANOS;
    }

    /** {@return the path to use, given both scores} The fallback only when it beats the mapped ring by {@link #MARGIN}. */
    public static Choice decide(double mappedScore, double fallbackScore) {
        if (Double.isInfinite(mappedScore) && Double.isInfinite(fallbackScore)) {
            return Choice.UPSTREAM;
        }

        if (Double.isInfinite(mappedScore)) {
            return Choice.FALLBACK;
        }

        return fallbackScore < mappedScore * (1.0 - MARGIN) ? Choice.FALLBACK : Choice.MAPPED;
    }

    /** {@return the store key of a driver: vendor, renderer and version strings, and the benchmark format} */
    public static String key(String vendor, String renderer, String version) {
        return FORMAT + " | " + vendor + " | " + renderer + " | " + version;
    }

    /** {@return the stored answer for this key, or null} An unreadable file counts as empty. */
    public static Choice load(Path file, String key) {
        Properties properties = read(file);
        String value = properties.getProperty(key);

        if (value == null) {
            return null;
        }

        int end = value.indexOf(';');
        return Choice.parse(end >= 0 ? value.substring(0, end) : value);
    }

    /** Stores an answer with a short note (scores, reason), keeping the answers for other drivers. */
    public static void save(Path file, String key, Choice choice, String note) throws IOException {
        Properties properties = read(file);
        properties.setProperty(key, choice.name().toLowerCase(Locale.ROOT) + (note == null || note.isEmpty() ? "" : ";" + note));

        Path parent = file.toAbsolutePath().getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");

        try (OutputStream out = Files.newOutputStream(temporary)) {
            properties.store(out, "Velox staging calibration (-Dvelox.calibrateStaging); delete or use -Dvelox.recalibrate=true to measure again");
        }

        Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static Properties read(Path file) {
        Properties properties = new Properties();

        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException | IllegalArgumentException e) {
                return new Properties();
            }
        }

        return properties;
    }
}
