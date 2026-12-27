package org.taumc.velox;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Extra F3 lines from Velox's optional front-end features. A feature registers a supplier when it first runs; the
 * supplier answers null when it has nothing to show. The front end's debug-string code asks for the lines once per F3
 * frame, so features don't each have to touch it.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3).</p>
 */
public final class VeloxDebugLines {
    private static final List<Supplier<String>> SOURCES = new CopyOnWriteArrayList<>();

    private VeloxDebugLines() {
    }

    /** Adds a source of one line; registering the same supplier twice adds it once. */
    public static void register(Supplier<String> source) {
        if (!SOURCES.contains(source)) {
            SOURCES.add(source);
        }
    }

    /** Hands each non-null line to {@code sink}, in registration order. */
    public static void forEach(Consumer<String> sink) {
        for (Supplier<String> source : SOURCES) {
            String line = source.get();

            if (line != null) {
                sink.accept(line);
            }
        }
    }
}
