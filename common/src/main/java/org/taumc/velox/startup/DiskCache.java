package org.taumc.velox.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A directory of cache files named by key, written atomically (temporary file, then a move) and kept under a size cap
 * by deleting the least recently used files. A failed read or write only loses the cache entry: nothing here throws.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class DiskCache {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final Pattern KEY = Pattern.compile("[0-9a-zA-Z_.-]{1,128}");

    private final Path dir;
    private final String suffix;
    private final long maxBytes;
    private boolean warned;

    public DiskCache(Path dir, String suffix, long maxBytes) {
        this.dir = dir;
        this.suffix = suffix;
        this.maxBytes = maxBytes;
    }

    public Path dir() {
        return this.dir;
    }

    /** Keys are file names: letters, digits, '.', '_' and '-' only (hashes in practice). */
    public static boolean isValidKey(String key) {
        return KEY.matcher(key).matches();
    }

    private Path file(String key) {
        if (!isValidKey(key)) {
            throw new IllegalArgumentException("Bad cache key: " + key);
        }

        return this.dir.resolve(key + this.suffix);
    }

    /** The cached bytes, or null when absent or unreadable. A hit marks the file as recently used. */
    public byte @Nullable [] read(String key) {
        Path file = this.file(key);

        if (!Files.isRegularFile(file)) {
            return null;
        }

        try {
            byte[] data = Files.readAllBytes(file);
            touch(file);
            return data;
        } catch (IOException e) {
            this.warn("read " + file, e);
            return null;
        }
    }

    /** Writes an entry atomically, then trims the directory to the size cap. @return whether it was written */
    public boolean write(String key, byte[] data) {
        if (data.length > this.maxBytes) {
            return false;
        }

        Path file = this.file(key);
        Path tmp = null;

        try {
            Files.createDirectories(this.dir);
            tmp = Files.createTempFile(this.dir, key + ".", ".tmp");
            Files.write(tmp, data);

            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }

            tmp = null;
            this.trim(file);
            return true;
        } catch (IOException | RuntimeException e) {
            this.warn("write " + file, e);
            return false;
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Deletes an entry (a stale or rejected one). */
    public void delete(String key) {
        try {
            Files.deleteIfExists(this.file(key));
        } catch (IOException e) {
            this.warn("delete " + key, e);
        }
    }

    /** Total bytes of this cache's files. */
    public long sizeBytes() {
        long total = 0;

        for (Entry entry : this.entries()) {
            total += entry.size;
        }

        return total;
    }

    /** Deletes least recently used files until the total fits the cap, never the file just written. */
    void trim(@Nullable Path keep) {
        List<Entry> entries = this.entries();
        long total = 0;

        for (Entry entry : entries) {
            total += entry.size;
        }

        if (total <= this.maxBytes) {
            return;
        }

        entries.sort(Comparator.comparing((Entry e) -> e.modified).thenComparing(e -> e.path.getFileName().toString()));

        for (Entry entry : entries) {
            if (total <= this.maxBytes) {
                break;
            }

            if (entry.path.equals(keep)) {
                continue;
            }

            try {
                Files.deleteIfExists(entry.path);
                total -= entry.size;
            } catch (IOException e) {
                this.warn("trim " + entry.path, e);
            }
        }
    }

    private List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();

        if (!Files.isDirectory(this.dir)) {
            return entries;
        }

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.dir, "*" + this.suffix)) {
            for (Path path : stream) {
                try {
                    entries.add(new Entry(path, Files.size(path), Files.getLastModifiedTime(path)));
                } catch (IOException ignored) {
                    // deleted meanwhile
                }
            }
        } catch (IOException e) {
            this.warn("list " + this.dir, e);
        }

        return entries;
    }

    private static void touch(Path file) {
        try {
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // read-only cache directories still work, just without LRU order
        }
    }

    private void warn(String what, Exception e) {
        if (!this.warned) {
            this.warned = true;
            LOGGER.warn("Velox cache: could not {} ({}); later failures in {} are not logged", what, e.toString(), this.dir);
        }
    }

    private record Entry(Path path, long size, FileTime modified) {
    }
}
