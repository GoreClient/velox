package org.taumc.velox.entity;

/**
 * Implemented on entities by a Velox mixin ({@code -Dvelox.parallelEntities}): the frame for which a worker computed
 * the entity's record, and the record (its render brightness). The frame is written last and read first, as a
 * volatile, so a reader that sees the current frame also sees the record.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public interface EntityRecordHolder {
    int velox$recordFrame();

    int velox$recordBrightness();

    /** Stores the record, then publishes the frame. */
    void velox$setRecord(int frame, int brightness);
}
