package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;
import org.taumc.velox.pacing.VeloxFrameScheduler;

import java.util.ArrayList;
import java.util.List;

/**
 * Windows-only process settings and checks (plan B1, B3, B4): EcoQoS opt-out, 1 ms timer resolution for the frame
 * limiter, the battery probe for the power policy, and the wrong-GPU check. All go through LWJGL 3's generic native
 * entry points; anything missing is skipped with one log line. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class WindowsTuning {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static boolean applied;
    private static @Nullable String ecoQosState;
    private static boolean timerRaised;

    private WindowsTuning() {
    }

    /** Process-wide settings; idempotent. Called from the first frame and again when the render device starts. */
    public static synchronized void applyOnce() {
        if (applied) {
            return;
        }

        applied = true;

        if (HostOs.current() != HostOs.WINDOWS) {
            return;
        }

        VeloxNatives natives = VeloxNatives.INSTANCE;

        if (VeloxPlatformTuning.ECO_QOS_OPT_OUT) {
            try {
                int r = natives.optOutOfEcoQos();
                ecoQosState = r == 1 ? "opted out" : r == 0 ? "refused by Windows" : "unavailable";
                LOGGER.info("Velox: Windows EcoQoS (efficiency mode) {}", ecoQosState);
            } catch (RuntimeException | LinkageError e) {
                ecoQosState = "failed";
                LOGGER.warn("Velox: EcoQoS opt-out failed", e);
            }
        }

        if (VeloxPlatformTuning.LIMITER && VeloxPlatformTuning.HIGH_RES_TIMER) {
            try {
                timerRaised = natives.raiseTimerResolution();
                LOGGER.info("Velox: 1 ms timer resolution {}", timerRaised ? "on" : "unavailable");
            } catch (RuntimeException | LinkageError e) {
                LOGGER.warn("Velox: couldn't raise the timer resolution", e);
            }
        }

        NvidiaProfile.startIfRequested();

        if (VeloxPlatformTuning.BATTERY_REFRESH_MULTIPLE > 0 || VeloxPlatformTuning.BATTERY_FPS > 0) {
            try {
                if (natives.powerSource() >= 0) {
                    VeloxFrameScheduler.setPowerSource(() -> natives.powerSource() == 1);
                }
            } catch (RuntimeException | LinkageError e) {
                LOGGER.warn("Velox: battery status unavailable", e);
            }
        }
    }

    /** The wrong-GPU finding as a driver-health issue, or null. Needs the GL profile, so runs at device creation. */
    static @Nullable DriverHealth.Issue checkGpu(DriverProfile profile) {
        if (!(VeloxPlatformTuning.WRONG_GPU_CHECK || VeloxPlatformTuning.GPU_PREFERENCE_WRITER)
                || HostOs.current() != HostOs.WINDOWS) {
            return null;
        }

        try {
            List<VeloxNatives.GpuAdapter> listed = VeloxNatives.INSTANCE.listGpuAdapters();

            if (listed == null) {
                LOGGER.info("Velox: GPU list unavailable, wrong-GPU check skipped");
                return null;
            }

            List<WrongGpuCheck.Adapter> adapters = new ArrayList<>();

            for (VeloxNatives.GpuAdapter a : listed) {
                adapters.add(new WrongGpuCheck.Adapter(a.name(), a.vendorId(), a.dedicatedVideoMemory(), a.software()));
                LOGGER.info("Velox: GPU listed by Windows: {} (vendor {}, {} MiB dedicated{})", a.name(),
                        String.format("0x%04X", a.vendorId()), a.dedicatedVideoMemory() >> 20, a.software() ? ", software" : "");
            }

            WrongGpuCheck.Result result = WrongGpuCheck.check(profile, adapters);
            GpuPreference.noteCheck(result);

            if (result.verdict() == WrongGpuCheck.Verdict.WRONG_GPU) {
                return new DriverHealth.Issue(DriverHealth.Severity.WARN, "wrong-gpu",
                        "running on " + result.current().name() + ", not " + result.better().name(), result.message());
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox: wrong-GPU check failed", e);
        }

        return null;
    }

    public static void appendDebugLines(List<String> lines) {
        if (ecoQosState != null || timerRaised) {
            lines.add("Windows: EcoQoS " + (ecoQosState != null ? ecoQosState : "untouched") + ", 1 ms timer "
                    + (timerRaised ? "on" : "off"));
        }
    }
}
