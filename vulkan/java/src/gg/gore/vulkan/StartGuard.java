package gg.gore.vulkan;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A graphics driver that dies while Vulkan starts takes the whole game with it, and would do so at every start. So a small
 * file says that a start is going on, and goes away when the game runs. Found once at the next start: the saved
 * pipelines may be to blame and are thrown away. Found twice within a day: OpenGL.
 */
final class StartGuard {
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static Path file;

    private StartGuard() {}

    static Path file() { return file; }

    /** False: do not try. */
    static boolean enter(Path pipelines) {
        file = pipelines.resolveSibling("gore-vulkan-start.txt");
        try {
            int failed = 0;
            if (Files.exists(file) && System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < DAY) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8).trim();
                failed = text.matches("[0-9]{1,3}") ? Integer.parseInt(text) : 1;
            }
            if (failed >= 2) return false;
            if (failed == 1) Files.deleteIfExists(pipelines);
            Files.write(file, Integer.toString(failed + 1).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // Without the file there is no guard, but no reason not to start either.
        }
        return true;
    }

    static void done() {
        if (file == null) return;
        try {
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException e) {
            // The next start sees it and is careful for nothing.
        }
    }
}
