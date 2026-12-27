package org.taumc.velox.entity;

import java.util.ArrayList;

/**
 * Hands out display lists to pose slots and takes them back from slots that weren't used for a while (their entity
 * left, or got close), so lists don't leak as entities come and go. At most {@link #capacity} lists exist; when all
 * are in use, new slots get none and the caller draws as vanilla. Render thread only.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.poseLod}).</p>
 */
public final class PoseListPool {
    /** Creates and deletes GL display lists (the front end passes LWJGL's calls; tests pass a fake). */
    public interface Lists {
        int create();

        void delete(int id);
    }

    private final Lists gl;
    private final int capacity;
    private final long idleNanos;
    private final ArrayList<PoseSlot> live = new ArrayList<>();
    private long lastSweep;

    private long captures;
    private long replays;
    private long fullRenders;
    private long refused;

    public PoseListPool(Lists gl, int capacity, long idleNanos) {
        this.gl = gl;
        this.capacity = capacity;
        this.idleNanos = idleNanos;
    }

    /** Gives {@code slot} a list if it has none. False when the pool is full or GL gave none. */
    public boolean ensureList(PoseSlot slot, long nowNanos) {
        if (slot.listId != 0) {
            return true;
        }

        if (this.live.size() >= this.capacity) {
            this.refused++;
            return false;
        }

        int id = this.gl.create();

        if (id == 0) {
            this.refused++;
            return false;
        }

        slot.listId = id;
        slot.lastUsedNanos = nowNanos;
        this.live.add(slot);
        return true;
    }

    /** At most once a second: deletes the lists of slots unused for longer than the idle time. */
    public void maybeSweep(long nowNanos) {
        if (nowNanos - this.lastSweep < 1_000_000_000L) {
            return;
        }

        this.lastSweep = nowNanos;

        for (int i = this.live.size() - 1; i >= 0; i--) {
            PoseSlot slot = this.live.get(i);

            if (nowNanos - slot.lastUsedNanos > this.idleNanos) {
                this.gl.delete(slot.listId);
                slot.listId = 0;
                slot.valid = false;
                int last = this.live.size() - 1;
                this.live.set(i, this.live.get(last));
                this.live.remove(last);
            }
        }
    }

    /** Deletes every list (world unload, or the feature turning itself off). */
    public void clear() {
        for (PoseSlot slot : this.live) {
            this.gl.delete(slot.listId);
            slot.listId = 0;
            slot.valid = false;
        }

        this.live.clear();
    }

    public int liveLists() {
        return this.live.size();
    }

    public void countCapture() {
        this.captures++;
    }

    public void countReplay() {
        this.replays++;
    }

    public void countFull() {
        this.fullRenders++;
    }

    public long captures() {
        return this.captures;
    }

    public long replays() {
        return this.replays;
    }

    public String debugLine() {
        return "Velox poseLod: " + this.replays + " replayed, " + this.captures + " posed, " + this.fullRenders + " full, "
                + this.live.size() + " lists" + (this.refused > 0 ? ", " + this.refused + " refused" : "");
    }
}
