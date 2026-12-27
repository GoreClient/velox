package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.device.GlDriverInfo;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.lwjgl.GLExtension;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.diag.GcTelemetry;

import java.util.ArrayList;
import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * The driver profile, tier and driver warnings of the current GL context, worked out once and logged once.
 * Velox, 2026-12-17.
 */
public final class VeloxPlatform {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static final int[][] GL_VERSIONS = {
            {4, 6}, {4, 5}, {4, 4}, {4, 3}, {4, 2}, {4, 1}, {4, 0}, {3, 3}, {3, 2}, {3, 1}, {3, 0}, {2, 1}, {2, 0}, {1, 5}
    };

    public record Snapshot(DriverProfile profile, GlFeatures features, GpuTier tier, List<DriverHealth.Issue> issues) {
    }

    private static volatile @Nullable Snapshot snapshot;

    private VeloxPlatform() {
    }

    /** The context's profile, or null before the first GL context was inspected. */
    public static @Nullable Snapshot snapshot() {
        return snapshot;
    }

    /**
     * Inspects the current context once (later calls return the first result). Must be called with a GL context
     * current. Never throws: a failure is logged and leaves the snapshot empty.
     */
    public static synchronized @Nullable Snapshot inspect(GlDriverInfo driverInfo) {
        if (snapshot != null) {
            return snapshot;
        }

        try {
            DriverProfile profile = DriverProfile.parse(driverInfo.getVendor(), driverInfo.getRenderer(), driverInfo.getVersion());
            GlFeatures features = queryFeatures();
            GpuTier tier = GpuTier.classify(features);
            List<DriverHealth.Issue> issues = new ArrayList<>(DriverHealth.check(profile, tier, HostOs.current()));

            WindowsTuning.applyOnce();
            GcTelemetry.ensureStarted();
            DriverHealth.Issue wrongGpu = WindowsTuning.checkGpu(profile);

            if (wrongGpu != null) {
                issues.add(wrongGpu);
            }

            snapshot = new Snapshot(profile, features, tier, List.copyOf(issues));

            if (VeloxPlatformTuning.DRIVER_HEALTH) {
                log(snapshot);
            }

            NvidiaThreadedOptimisation.apply(profile, features);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox: couldn't inspect the GL driver", e);
        }

        return snapshot;
    }

    private static GlFeatures queryFeatures() {
        int major = 1, minor = 1;

        for (int[] v : GL_VERSIONS) {
            if (LWJGL.isOpenGLVersionSupported(v[0], v[1])) {
                major = v[0];
                minor = v[1];
                break;
            }
        }

        return new GlFeatures(major, minor,
                LWJGL.isExtensionSupported(GLExtension.ARB_draw_elements_base_vertex),
                LWJGL.isExtensionSupported(GLExtension.EXT_gpu_shader4),
                LWJGL.isExtensionSupported(GLExtension.ARB_timer_query),
                LWJGL.isExtensionSupported(GLExtension.ARB_buffer_storage),
                LWJGL.isExtensionSupported(GLExtension.ARB_multi_draw_indirect),
                LWJGL.isExtensionSupported(GLExtension.ARB_base_instance),
                LWJGL.isExtensionSupported(GLExtension.ARB_sync));
    }

    private static void log(Snapshot s) {
        LOGGER.info("Velox driver: {} | tier {} | os {}", s.profile().summary(), s.tier().displayName(), HostOs.current());

        for (DriverHealth.Issue issue : s.issues()) {
            String line = "Velox driver check [" + issue.key() + "]: " + issue.detail();

            switch (issue.severity()) {
                case SEVERE -> LOGGER.error(line);
                case WARN -> LOGGER.warn(line);
                default -> LOGGER.info(line);
            }
        }
    }

    /** F3 lines: the profile, then one line per warning (info items stay in the log). */
    public static void appendDebugLines(List<String> lines) {
        Snapshot s = snapshot;

        if (s == null || !VeloxPlatformTuning.DRIVER_HEALTH) {
            return;
        }

        lines.add("Driver: " + s.profile().summary() + ", " + s.tier().displayName());

        if (NvidiaThreadedOptimisation.state() != NvidiaThreadedOptimisation.State.NOT_APPLICABLE) {
            lines.add("NVIDIA threaded optimisation workaround: " + NvidiaThreadedOptimisation.state().name().toLowerCase(java.util.Locale.ROOT));
        }

        for (DriverHealth.Issue issue : s.issues()) {
            if (issue.severity() != DriverHealth.Severity.INFO) {
                lines.add("Driver " + (issue.severity() == DriverHealth.Severity.SEVERE ? "problem" : "warning") + ": " + issue.title());
            }
        }
    }
}
