package org.embeddedt.embeddium.impl.render.chunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

/**
 * Velox (fork of Celeritas, LGPL-3.0), added 2026-12-16: splits one frame's finished chunk builds into the ones to
 * upload now and the ones to hold for a later frame, so a burst of first-time meshes (joining, teleporting, flying
 * into new terrain) is spread over several frames instead of landing in one long frame.
 *
 * <p>Rules, in order:</p>
 * <ul>
 *     <li>Mandatory results always upload: rebuilds of sections already on screen (a held-back edit would show stale
 *     terrain or a hole), sorts, empty results and anything near the camera.</li>
 *     <li>The rest upload nearest first while the frame's byte budget lasts. Mandatory bytes count against it.</li>
 *     <li>At least one non-mandatory result uploads every frame, so a budget smaller than one mesh still makes
 *     progress.</li>
 * </ul>
 */
public final class UploadBudget {
    private UploadBudget() {
    }

    /**
     * @param results    the frame's results, at most one per section
     * @param bytes      upload size of a result
     * @param mandatory  whether a result must upload this frame
     * @param distance   any monotonic distance from the camera (squared is fine)
     * @param budget     byte budget for this frame; {@code <= 0} uploads everything
     * @param upload     receives the results to upload now, mandatory ones first, then candidates nearest first
     * @param deferred   receives the results held for a later frame
     */
    public static <T> void partition(List<T> results, ToLongFunction<T> bytes, Predicate<T> mandatory,
                                     ToDoubleFunction<T> distance, long budget, List<T> upload, List<T> deferred) {
        if (budget <= 0) {
            upload.addAll(results);
            return;
        }

        long spent = 0;
        List<T> candidates = new ArrayList<>();

        for (T result : results) {
            if (mandatory.test(result)) {
                upload.add(result);
                spent += bytes.applyAsLong(result);
            } else {
                candidates.add(result);
            }
        }

        if (candidates.isEmpty()) {
            return;
        }

        candidates.sort(Comparator.comparingDouble(distance));

        boolean tookAny = false;

        for (T candidate : candidates) {
            long size = bytes.applyAsLong(candidate);

            if (!tookAny || spent + size <= budget) {
                upload.add(candidate);
                spent += size;
                tookAny = true;
            } else {
                deferred.add(candidate);
            }
        }
    }
}
