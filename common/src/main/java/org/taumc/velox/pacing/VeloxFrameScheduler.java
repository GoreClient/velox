package org.taumc.velox.pacing;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.render.frame.RenderAheadManager;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.diag.GcTelemetry;
import org.taumc.velox.platform.HostOs;
import org.taumc.velox.platform.VeloxPlatform;
import org.taumc.velox.platform.WindowTuning;
import org.taumc.velox.platform.WindowsTuning;
import org.taumc.velox.timing.VeloxTimings;

import java.util.List;
import java.util.Locale;

/**
 * The game loop's frame pacing: the FPS cap from {@link PowerPolicy}, waited out by a {@link FrameLimiter}, then the
 * frames-in-flight fence, then (in the front end) an input poll, so the wait never makes input older (plan B3/B4/B6,
 * cpu-frame #3 and #7). Render thread only. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Front-end contract, once per game-loop iteration:</p>
 * <ol>
 *     <li>{@link #beginFrame()} at the top of the loop;</li>
 *     <li>skip the world and HUD render when {@link #skipRender()} says so (ticking goes on);</li>
 *     <li>{@link #beforeSwap()} and {@link #afterSwap()} around the buffer swap;</li>
 *     <li>where vanilla calls {@code Display.sync(fps)}: if {@link #replacesVanillaSync()}, call
 *     {@link #vanillaCap(int)} instead;</li>
 *     <li>{@link #endFrame} at the bottom of the loop, then poll input if it returns true.</li>
 * </ol>
 */
public final class VeloxFrameScheduler {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** Whether to poll the window again after a wait, so input is sampled after the wait (plan B3). */
    public static final boolean POLL_AFTER_WAIT = VeloxPlatformTuning.POLL_AFTER_WAIT;

    private static final long POWER_POLL_INTERVAL_NANOS = 5_000_000_000L;

    /** Reads whether the machine runs on battery; filled in by platform code where the OS can tell. */
    public interface PowerSource {
        /** @return true on battery, false on mains or when unknown */
        boolean onBattery();
    }

    private static final PowerPolicy.Settings SETTINGS = new PowerPolicy.Settings(
            VeloxPlatformTuning.MENU_FPS, VeloxPlatformTuning.UNFOCUSED_FPS, VeloxPlatformTuning.MINIMISED_FPS,
            VeloxPlatformTuning.SKIP_RENDER_WHEN_MINIMISED, VeloxPlatformTuning.BATTERY_REFRESH_MULTIPLE,
            VeloxPlatformTuning.BATTERY_FPS, VeloxPlatformTuning.REFRESH_MULTIPLE_CAP);

    private static final int FRAMES_IN_FLIGHT_SETTING = FramesInFlightPolicy.parse(VeloxPlatformTuning.FRAMES_IN_FLIGHT);

    private static final @Nullable WaitableTimerWaiter TIMER_WAITER = VeloxPlatformTuning.WAITABLE_TIMER
            && HostOs.current() == HostOs.WINDOWS ? WaitableTimerWaiter.create() : null;

    private static final FrameLimiter LIMITER = new FrameLimiter(FrameLimiter.SYSTEM_CLOCK,
            TIMER_WAITER != null ? TIMER_WAITER : FrameLimiter.SYSTEM_WAITER,
            VeloxPlatformTuning.LIMITER_MAX_SPIN_MICROS * 1_000L);

    private static @Nullable PowerSource powerSource;
    private static boolean onBattery;
    private static long lastPowerPoll;

    private static int vanillaCap;
    private static PowerPolicy.Decision decision = new PowerPolicy.Decision(0, false, PowerPolicy.Reason.NONE);

    private static @Nullable RenderAheadManager renderAhead;
    private static int framesInFlight = -2; // not chosen yet
    private static boolean framesInFlightFailed;

    private static boolean chosenForVsync;
    private static long lastWaitNanos;
    private static boolean hooked;

    private VeloxFrameScheduler() {
    }

    public static void setPowerSource(@Nullable PowerSource source) {
        powerSource = source;
        lastPowerPoll = 0;
    }

    /** True when Velox's limiter replaces vanilla's {@code Display.sync}. */
    public static boolean replacesVanillaSync() {
        return VeloxPlatformTuning.LIMITER;
    }

    /** The cap vanilla would have applied this iteration (it only syncs when its limit is below "unlimited"). */
    public static void vanillaCap(int fps) {
        vanillaCap = Math.max(0, fps);
    }

    public static boolean skipRender() {
        return decision.skipRender();
    }

    public static void beginFrame() {
        VeloxTimings.beginFrame();
        org.taumc.velox.frame.FrameArenas.beginFrame(); // Velox 2026-12-18: does nothing until a renderer uses the arena
    }

    /** The frames-in-flight limit in force, 0 when the driver decides (Velox 2026-12-18, for the frame arena). */
    public static int framesInFlightLimit() {
        return Math.max(0, framesInFlight);
    }

    public static void beforeSwap() {
        RenderAheadManager manager = renderAhead;

        if (manager != null) {
            try {
                manager.endFrame();
            } catch (RuntimeException e) {
                disableFramesInFlight(e);
            }
        }

        org.taumc.velox.frame.FrameArenas.endFrame(); // commit + fence before the swap; nothing until used
        VeloxTimings.beginSwap();
    }

    public static void afterSwap() {
        VeloxTimings.endSwap();
    }

    /**
     * The bottom of the game loop: applies the FPS cap and the frames-in-flight fence.
     *
     * @param focused      the window has keyboard focus
     * @param minimised    the window is minimised (or has a zero-size framebuffer)
     * @param menuOrPaused no world is loaded, or the pause menu is open
     * @param refreshRate  the monitor's refresh rate in Hz, 0 when unknown
     * @param vsync        vsync is on
     * @return whether the front end should poll input now (it waited, and polling after waits is on)
     */
    public static boolean endFrame(boolean focused, boolean minimised, boolean menuOrPaused, int refreshRate, boolean vsync) {
        if (!hooked) {
            hooked = true;
            WindowsTuning.applyOnce();
            org.taumc.velox.platform.NoErrorContext.checkGranted();
            GcTelemetry.ensureStarted();
        }

        WindowTuning.endFrame(vsync);

        long now = System.nanoTime();
        pollPower(now);

        decision = PowerPolicy.decide(SETTINGS, new PowerPolicy.State(focused, minimised, menuOrPaused, onBattery,
                refreshRate, vanillaCap));
        vanillaCap = 0;

        long waited = 0;

        if (VeloxPlatformTuning.LIMITER) {
            waited = LIMITER.await(decision.fpsCap());
            VeloxTimings.recordLimiterWait(waited);
        }

        lastWaitNanos = waited;

        // Plan order: sleep, then the fence wait, then input.
        waited += waitForFramesInFlight(vsync);

        return POLL_AFTER_WAIT && waited > 0;
    }

    private static long waitForFramesInFlight(boolean vsync) {
        if (framesInFlight > 0 && vsync != chosenForVsync && FRAMES_IN_FLIGHT_SETTING == FramesInFlightPolicy.AUTO) {
            framesInFlight = -2; // vsync was toggled: choose again
        }

        if (framesInFlight == -2) {
            VeloxPlatform.Snapshot s = VeloxPlatform.snapshot();

            if (s == null && FRAMES_IN_FLIGHT_SETTING != FramesInFlightPolicy.OFF) {
                return 0; // no GL info until the first world loads
            }

            framesInFlight = s == null ? FramesInFlightPolicy.OFF
                    : FramesInFlightPolicy.choose(FRAMES_IN_FLIGHT_SETTING, s.profile(), s.features().hasSync(), vsync);

            chosenForVsync = vsync;

            if (framesInFlight > 0) {
                if (renderAhead == null) {
                    renderAhead = new RenderAheadManager();
                }

                LOGGER.info("Velox: limiting frames in flight to {}", framesInFlight);
            }
        }

        RenderAheadManager manager = renderAhead;

        if (manager == null) {
            return 0;
        }

        long start = System.nanoTime();

        try {
            manager.startFrame(framesInFlight);
        } catch (RuntimeException e) {
            disableFramesInFlight(e);
            return 0;
        }

        long waited = System.nanoTime() - start;
        VeloxTimings.recordFenceWait(waited);
        return waited;
    }

    private static void disableFramesInFlight(RuntimeException e) {
        renderAhead = null;
        framesInFlight = FramesInFlightPolicy.OFF;

        if (!framesInFlightFailed) {
            framesInFlightFailed = true;
            LOGGER.warn("Velox: frames-in-flight limiting failed and is now off", e);
        }
    }

    private static void pollPower(long now) {
        PowerSource source = powerSource;

        if (source == null || (lastPowerPoll != 0 && now - lastPowerPoll < POWER_POLL_INTERVAL_NANOS)) {
            return;
        }

        lastPowerPoll = now;

        try {
            onBattery = source.onBattery();
        } catch (RuntimeException | LinkageError e) {
            powerSource = null;
            onBattery = false;
            LOGGER.warn("Velox: battery status unavailable", e);
        }
    }

    public static void appendDebugLines(List<String> lines) {
        PowerPolicy.Decision d = decision;

        if (!hooked || (!VeloxPlatformTuning.LIMITER && framesInFlight <= 0)) {
            return;
        }

        StringBuilder sb = new StringBuilder("Pacing: ");
        sb.append(d.fpsCap() > 0 ? d.fpsCap() + " FPS cap (" + d.reason().displayName() + ")" : "uncapped");

        if (VeloxPlatformTuning.LIMITER) {
            sb.append(String.format(Locale.ROOT, ", spin %.1f ms, late %d", LIMITER.spinWindowNanos() / 1e6,
                    LIMITER.lateWakes()));
        }

        if (framesInFlight > 0) {
            sb.append(", in flight ").append(framesInFlight);
        }

        if (TIMER_WAITER != null && VeloxPlatformTuning.LIMITER) {
            sb.append(", waitable timer ").append(TIMER_WAITER.state());
        }

        if (onBattery) {
            sb.append(", battery");
        }

        lines.add(sb.toString());
    }

    /** Nanoseconds the limiter waited at the end of the last frame (for a benchmark mod). */
    public static long lastWaitNanos() {
        return lastWaitNanos;
    }
}
