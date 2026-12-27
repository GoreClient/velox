package org.taumc.velox.pacing;

import java.util.concurrent.locks.LockSupport;

/**
 * A precise FPS cap (plan B3, cpu-frame #3): deadline pacing, a park until shortly before the deadline, then a short
 * spin. The spin window adapts to how late the OS wakes the thread (an average of measured oversleep plus 0.2 ms,
 * clamped), so it stays short where the timer is precise and grows where it isn't.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 *
 * <p>Pure apart from the injected clock and waiter, so it is unit-tested with a fake clock. Not thread-safe; one
 * instance per game loop.</p>
 */
public final class FrameLimiter {
    public interface Clock {
        long nanoTime();
    }

    public interface Waiter {
        /** Sleeps for about this long; may return early or late. */
        void park(long nanos);

        /** One iteration of a busy wait. */
        void spin();
    }

    public static final Clock SYSTEM_CLOCK = System::nanoTime;

    public static final Waiter SYSTEM_WAITER = new Waiter() {
        @Override
        public void park(long nanos) {
            LockSupport.parkNanos(nanos);
        }

        @Override
        public void spin() {
            Thread.onSpinWait();
        }
    };

    /** Plan: spin window = oversleep average + 0.2 ms, clamped to 0.3-2 ms. */
    static final long SPIN_MARGIN_NANOS = 200_000L;
    static final long MIN_SPIN_NANOS = 300_000L;
    /** Assume a 1 ms timer until measured. */
    static final long INITIAL_OVERSLEEP_NANOS = 1_000_000L;

    private final Clock clock;
    private final Waiter waiter;
    private final long maxSpinNanos;

    private long deadline;
    private int cap;
    private double oversleep = INITIAL_OVERSLEEP_NANOS;
    private long lateWakes;
    private long waits;

    /**
     * @param maxSpinNanos the most the limiter may busy-wait per frame; at or below {@link #MIN_SPIN_NANOS} the spin
     *                     window is fixed at this value (0 = never spin, sleep only)
     */
    public FrameLimiter(Clock clock, Waiter waiter, long maxSpinNanos) {
        this.clock = clock;
        this.waiter = waiter;
        this.maxSpinNanos = Math.max(0, maxSpinNanos);
    }

    /**
     * Waits until the next frame is due under the given cap. Call once per frame, at the same point of the loop.
     *
     * @param fpsCap frames per second, or 0 or less for no cap
     * @return nanoseconds spent waiting
     */
    public long await(int fpsCap) {
        long now = this.clock.nanoTime();

        if (fpsCap <= 0) {
            this.cap = 0;
            this.deadline = 0;
            return 0;
        }

        long interval = 1_000_000_000L / fpsCap;

        if (fpsCap != this.cap || this.deadline == 0) {
            // A new cap starts a new schedule from now.
            this.cap = fpsCap;
            this.deadline = now;
        }

        long start = now;

        if (now < this.deadline) {
            now = this.waitUntil(this.deadline, now);
            this.waits++;
        }

        // Deadline pacing without catch-up bursts: a late frame keeps the schedule, but after a long hitch the schedule
        // moves so that at most about one frame runs uncapped.
        this.deadline = Math.max(this.deadline + interval, now - interval);

        return now - start;
    }

    private long waitUntil(long target, long now) {
        long spinWindow = this.spinWindowNanos();

        while (target - now > spinWindow) {
            long sleep = target - now - spinWindow;
            this.waiter.park(sleep);
            long woke = this.clock.nanoTime();
            long over = (woke - now) - sleep;

            // An early return (spurious wake-up) says nothing about the timer.
            if (over >= 0) {
                this.recordOversleep(over);
            }

            now = woke;
        }

        if (now > target) {
            this.lateWakes++;
            return now;
        }

        while (now < target) {
            this.waiter.spin();
            now = this.clock.nanoTime();
        }

        return now;
    }

    private void recordOversleep(long nanos) {
        // Rise fast, fall slowly: one late wake costs a whole frame, an over-long spin only some CPU.
        if (nanos > this.oversleep) {
            this.oversleep += (nanos - this.oversleep) * 0.5;
        } else {
            this.oversleep += (nanos - this.oversleep) * 0.125;
        }
    }

    public long spinWindowNanos() {
        if (this.maxSpinNanos <= MIN_SPIN_NANOS) {
            return this.maxSpinNanos;
        }

        long window = (long) this.oversleep + SPIN_MARGIN_NANOS;
        return Math.max(MIN_SPIN_NANOS, Math.min(this.maxSpinNanos, window));
    }

    /** Waits where the thread woke after the deadline, so the spin window was too short. */
    public long lateWakes() {
        return this.lateWakes;
    }

    public long waits() {
        return this.waits;
    }

    public int currentCap() {
        return this.cap;
    }
}
