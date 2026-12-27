package org.taumc.velox.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * The block-atlas cache ({@code -Dvelox.atlasCache=true}): decoded sprite images and generated mipmap chains, kept on
 * disk so a restart or resource reload skips PNG decoding and mipmap generation.
 *
 * <p>One file per resource-pack set (pack names, mipmap level, game version, Java version); inside it every record is
 * keyed by a hash of its <em>input</em> (the PNG's bytes, or the level-0 pixels plus level and width for mipmaps), so a
 * pack edited in place can never be served stale pixels, it only misses. The front end calls {@link #begin} and
 * {@link #end} around the atlas load and routes the two expensive calls through {@link #readImage} and
 * {@link #mipmaps}; outside a load both just call through.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Main thread only (methods are synchronized anyway).</p>
 */
public final class VeloxAtlasCache {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    static final byte KIND_IMAGE = 1;
    static final byte KIND_MIPMAPS = 2;
    static final int FORMAT = 1;
    /** Larger single records aren't stored (a 4096x4096 sprite sheet would be 64 MiB). */
    static final int MAX_RECORD_BYTES = 32 << 20;
    /** Marks a mipmap level that is the caller's own array (level 0, or a level the pack supplied). */
    private static final int SAME_AS_INPUT = -2;
    private static final int NULL_LEVEL = -1;

    @FunctionalInterface
    public interface ImageDecoder {
        @Nullable BufferedImage decode(InputStream in) throws IOException;
    }

    @FunctionalInterface
    public interface MipmapGenerator {
        int[][] generate(int level, int width, int[][] data);
    }

    private static @Nullable RecordFile file;
    private static @Nullable Path filePath;
    private static boolean warned;
    private static long sessionStart;

    private static int imageHits;
    private static int imageMisses;
    private static int mipHits;
    private static int mipMisses;
    private static int notStored;
    private static long lastMillis = -1;
    private static long lastFileBytes;
    private static String lastSummary = "";

    private VeloxAtlasCache() {
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.ATLAS_CACHE;
    }

    /**
     * Start of an atlas load. Ends an earlier load that never reached {@link #end} (it threw).
     *
     * @param packSet everything that names the resource-pack set: enabled pack names in order, mipmap level, game
     *                version
     */
    public static synchronized void begin(String packSet) {
        if (!enabled()) {
            return;
        }

        String described = packSet + "\njava " + Runtime.version().feature() + "\nformat " + FORMAT;
        byte[] utf8 = described.getBytes(StandardCharsets.UTF_8);
        String name = new Hash128.Builder(3).bytes(utf8, 0, utf8.length).build().hex();
        Path dir = ProgramBinaryCache.cacheDir().resolve("atlas");
        beginAt(dir.resolve(name + ".vxa"), VeloxPlatformTuning.ATLAS_CACHE_MIB * 1024L * 1024L);
    }

    /** {@link #begin} with an explicit file; tests use it directly. */
    static synchronized void beginAt(Path path, long cap) {
        end();

        try {
            file = RecordFile.open(path, cap);
            filePath = path;
        } catch (IOException | RuntimeException e) {
            warn("open " + path, e);
            file = null;
            filePath = null;
            return;
        }

        imageHits = imageMisses = mipHits = mipMisses = notStored = 0;
        sessionStart = System.nanoTime();
    }

    /** Whether an atlas load is being served from or stored into the cache right now. */
    public static synchronized boolean active() {
        return file != null;
    }

    /**
     * Replaces the game's PNG read for one sprite. Reads the stream (and closes it, as the game's reader does), then
     * returns the cached pixels or decodes and stores them.
     */
    public static synchronized @Nullable BufferedImage readImage(InputStream in, ImageDecoder decoder) throws IOException {
        RecordFile f = file;

        if (f == null) {
            return decoder.decode(in);
        }

        byte[] bytes;

        try (InputStream stream = in) {
            bytes = stream.readAllBytes();
        }

        Hash128 key = new Hash128.Builder(KIND_IMAGE).bytes(bytes, 0, bytes.length).build();

        try {
            byte[] payload = f.read(KIND_IMAGE, key);

            if (payload != null) {
                BufferedImage cached = decodeImage(payload);

                if (cached != null) {
                    imageHits++;
                    return cached;
                }
            }
        } catch (IOException | RuntimeException e) {
            fail("read", e);
            return decoder.decode(new ByteArrayInputStream(bytes));
        }

        BufferedImage image = decoder.decode(new ByteArrayInputStream(bytes));
        imageMisses++;

        if (image != null) {
            store(KIND_IMAGE, key, encodeImage(image));
        }

        return image;
    }

    /** Replaces the game's mipmap generation for one sprite frame. */
    public static synchronized int[][] mipmaps(int level, int width, int[][] data, MipmapGenerator generator) {
        RecordFile f = file;

        if (f == null || level <= 0 || data == null) {
            return generator.generate(level, width, data);
        }

        Hash128 key = mipmapKey(level, width, data);

        try {
            byte[] payload = f.read(KIND_MIPMAPS, key);

            if (payload != null) {
                int[][] cached = decodeMipmaps(payload, data, level);

                if (cached != null) {
                    mipHits++;
                    return cached;
                }
            }
        } catch (IOException | RuntimeException e) {
            fail("read", e);
            return generator.generate(level, width, data);
        }

        int[][] made = generator.generate(level, width, data);
        mipMisses++;

        if (made != null) {
            store(KIND_MIPMAPS, key, encodeMipmaps(made, data));
        }

        return made;
    }

    /** End of an atlas load: compacts the file if most of it went unused, trims old pack sets, logs a summary. */
    public static synchronized void end() {
        RecordFile f = file;

        if (f == null) {
            return;
        }

        file = null;
        boolean full = f.full();

        try {
            if (f.worthCompacting()) {
                lastFileBytes = f.usedBytes() + RecordFile.HEADER_BYTES;
                f.compactAndClose();
            } else {
                lastFileBytes = f.sizeBytes();
                f.close();
            }
        } catch (IOException | RuntimeException e) {
            warn("close " + filePath, e);
        }

        Path path = filePath;

        if (path != null) {
            new DiskCache(path.toAbsolutePath().getParent(), ".vxa",
                    VeloxPlatformTuning.ATLAS_CACHE_MIB * 1024L * 1024L).trim(path.toAbsolutePath());
        }

        lastMillis = (System.nanoTime() - sessionStart) / 1_000_000L;
        lastSummary = String.format("images %d cached / %d decoded, mipmaps %d cached / %d made%s%s",
                imageHits, imageMisses, mipHits, mipMisses,
                notStored > 0 ? ", " + notStored + " not stored" : "",
                full ? " (size cap reached, raise -Dvelox.atlasCacheMiB)" : "");
        LOGGER.info("Velox atlas cache: {} in {} ms; file {} MiB", lastSummary, lastMillis,
                String.format("%.1f", lastFileBytes / 1048576.0));
    }

    /** imageHits, imageMisses, mipHits, mipMisses, notStored of the current or last load (tests). */
    static synchronized int[] counters() {
        return new int[]{imageHits, imageMisses, mipHits, mipMisses, notStored};
    }

    public static synchronized void appendDebugLines(List<String> lines) {
        if (!enabled()) {
            return;
        }

        if (lastMillis < 0) {
            lines.add("Atlas cache: on, no atlas load seen yet");
        } else {
            lines.add("Atlas cache: last load " + lastMillis + " ms, " + lastSummary);
        }
    }

    // ===================== encoding (pure) =====================

    static Hash128 mipmapKey(int level, int width, int[][] data) {
        Hash128.Builder builder = new Hash128.Builder(KIND_MIPMAPS).intValue(level).intValue(width).intValue(data.length);

        for (int[] levelData : data) {
            builder.ints(levelData);
        }

        return builder.build();
    }

    static byte[] encodeImage(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        long bytes = 8 + 4L * w * h;

        if (bytes > MAX_RECORD_BYTES) {
            return null;
        }

        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        ByteBuffer buffer = ByteBuffer.allocate((int) bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(w).putInt(h);
        buffer.asIntBuffer().put(argb);
        return buffer.array();
    }

    /** A TYPE_INT_ARGB image whose getRGB gives exactly the stored values, or null if the payload is malformed. */
    static @Nullable BufferedImage decodeImage(byte[] payload) {
        if (payload.length < 8) {
            return null;
        }

        ByteBuffer buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        int w = buffer.getInt();
        int h = buffer.getInt();

        if (w <= 0 || h <= 0 || 8 + 4L * w * h != payload.length) {
            return null;
        }

        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        buffer.asIntBuffer().get(pixels);
        return image;
    }

    /** Levels that are the caller's own arrays (by identity) are not stored again. */
    static byte[] encodeMipmaps(int[][] made, int[][] input) {
        long bytes = 4;

        for (int i = 0; i < made.length; i++) {
            bytes += 4;

            if (made[i] != null && !(i < input.length && made[i] == input[i])) {
                bytes += 4L * made[i].length;
            }
        }

        if (bytes > MAX_RECORD_BYTES) {
            return null;
        }

        ByteBuffer buffer = ByteBuffer.allocate((int) bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(made.length);

        for (int i = 0; i < made.length; i++) {
            int[] levelData = made[i];

            if (levelData == null) {
                buffer.putInt(NULL_LEVEL);
            } else if (i < input.length && levelData == input[i]) {
                buffer.putInt(SAME_AS_INPUT);
            } else {
                buffer.putInt(levelData.length);
                buffer.asIntBuffer().put(levelData);
                buffer.position(buffer.position() + 4 * levelData.length);
            }
        }

        return buffer.array();
    }

    /** The cached chain, with the caller's own arrays put back where they were, or null if malformed. */
    static int @Nullable [][] decodeMipmaps(byte[] payload, int[][] input, int level) {
        ByteBuffer buffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);

        if (payload.length < 4) {
            return null;
        }

        int count = buffer.getInt();

        if (count != level + 1) {
            return null;
        }

        int[][] out = new int[count][];

        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 4) {
                return null;
            }

            int length = buffer.getInt();

            if (length == NULL_LEVEL) {
                continue;
            }

            if (length == SAME_AS_INPUT) {
                if (i >= input.length || input[i] == null) {
                    return null;
                }

                out[i] = input[i];
                continue;
            }

            if (length < 0 || buffer.remaining() < 4L * length) {
                return null;
            }

            out[i] = new int[length];
            buffer.asIntBuffer().get(out[i]);
            buffer.position(buffer.position() + 4 * length);
        }

        return buffer.hasRemaining() ? null : out;
    }

    // ===================== failures =====================

    private static void store(byte kind, Hash128 key, byte @Nullable [] payload) {
        RecordFile f = file;

        if (f == null) {
            return;
        }

        if (payload == null) {
            notStored++;
            return;
        }

        try {
            if (!f.append(kind, key, payload)) {
                notStored++;
            }
        } catch (IOException | RuntimeException e) {
            fail("write", e);
        }
    }

    /** Any I/O failure mid-load: stop using the cache for this load, the game carries on with its own code. */
    private static void fail(String what, Exception e) {
        warn(what + " " + filePath, e);
        RecordFile f = file;
        file = null;

        if (f != null) {
            try {
                f.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void warn(String what, Exception e) {
        if (!warned) {
            warned = true;
            LOGGER.warn("Velox atlas cache: could not {} ({}); the game loads textures as usual. Later failures are not logged",
                    what, e.toString());
        }
    }
}
