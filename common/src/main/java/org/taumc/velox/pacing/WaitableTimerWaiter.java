package org.taumc.velox.pacing;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.velox.lwjgl.VeloxNatives;

/**
 * The frame limiter's sleep on a Windows high-resolution waitable timer ({@code -Dvelox.waitableTimer=true}, round 3
 * item 5). {@code parkNanos} on Windows wakes on the 1 ms (with {@code timeBeginPeriod(1)}) or 15.6 ms system tick, so
 * the limiter spins for up to 2 ms per frame to hit its deadline; this timer wakes within a fraction of a millisecond,
 * and the limiter's adaptive spin window shrinks to match. The timer is made on the first sleep; if Windows refuses it
 * or any call fails, every later sleep falls back to {@code parkNanos}, with one log line.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18. One thread (the render thread).</p>
 */
public final class WaitableTimerWaiter implements FrameLimiter.Waiter {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** The two native calls, so the fallback logic is unit-tested without Windows. */
    interface Timer {
        /** @return a handle, or 0 */
        long create();

        /** @return false if the wait failed */
        boolean sleep(long handle, long nanos);
    }

    static final Timer NATIVE = new Timer() {
        @Override
        public long create() {
            return VeloxNatives.INSTANCE.createHighResolutionTimer();
        }

        @Override
        public boolean sleep(long handle, long nanos) {
            return VeloxNatives.INSTANCE.waitOnTimer(handle, nanos);
        }
    };

    private final Timer timer;
    private final FrameLimiter.Waiter fallback;
    private long handle;
    private boolean created;
    private boolean failed;
    private long sleeps;

    WaitableTimerWaiter(Timer timer, FrameLimiter.Waiter fallback) {
        this.timer = timer;
        this.fallback = fallback;
    }

    public static WaitableTimerWaiter create() {
        return new WaitableTimerWaiter(NATIVE, FrameLimiter.SYSTEM_WAITER);
    }

    @Override
    public void park(long nanos) {
        if (!this.failed && this.sleepOnTimer(nanos)) {
            return;
        }

        this.fallback.park(nanos);
    }

    private boolean sleepOnTimer(long nanos) {
        try {
            if (!this.created) {
                this.created = true;
                this.handle = this.timer.create();

                if (this.handle == 0L) {
                    this.fail("Windows refused a high-resolution timer (needs Windows 10 1803 or later)", null);
                    return false;
                }

                LOGGER.info("Velox: frame limiter sleeps on a high-resolution waitable timer");
            }

            if (this.timer.sleep(this.handle, nanos)) {
                this.sleeps++;
                return true;
            }

            this.fail("a timer wait failed", null);
        } catch (RuntimeException | LinkageError e) {
            this.fail("the timer calls are unavailable", e);
        }

        return false;
    }

    private void fail(String why, Throwable error) {
        this.failed = true;

        if (error != null) {
            LOGGER.warn("Velox: waitable timer off, {}; using parkNanos", why, error);
        } else {
            LOGGER.warn("Velox: waitable timer off, {}; using parkNanos", why);
        }
    }

    @Override
    public void spin() {
        this.fallback.spin();
    }

    /** "on", "off (fell back)" or "not used yet". */
    public String state() {
        return this.failed ? "failed, using parkNanos" : this.created ? "on" : "not used yet";
    }

    long sleeps() {
        return this.sleeps;
    }
}
