package org.taumc.velox.entity;

/**
 * Implemented (through a mixin) by entities, to carry their {@link PoseSlots} for {@code -Dvelox.poseLod}.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public interface PoseSlotsHolder {
    /** This entity's pose slots, created on first use. */
    PoseSlots velox$poseSlots();
}
