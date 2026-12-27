package org.taumc.velox.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.zip.CRC32;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Linked terrain programs kept on disk as driver binaries ({@code glGetProgramBinary}/{@code glProgramBinary}, GL 4.1
 * or ARB_get_program_binary), so a restart skips compiling and linking them (plan B9, {@code velox.programCache}).
 *
 * <p>The key is a SHA-256 of the GL vendor, renderer and version strings (the version carries the driver build), the
 * final source of every stage, and the attribute and fragment-output bindings, so a driver update or any change to the
 * shaders misses. A binary the driver rejects (it may, even for the same key, after an update it doesn't report) is
 * deleted and the program compiled from source. Files are checked with a CRC before use.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Untested on a GPU: off by default.</p>
 */
public final class ProgramBinaryCache {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    static final int MAGIC = 0x56585042; // "VXPB"
    static final int VERSION = 1;
    static final int HEADER_BYTES = 20; // magic, version, format, length, crc

    private static final int GL_LINK_STATUS = 0x8B82;

    private static @Nullable ProgramBinaryCache instance;
    private static boolean initTried;

    private final DiskCache disk;
    private final String driverIdentity;
    private int hits;
    private int misses;
    private int rejected;
    private int stored;

    ProgramBinaryCache(DiskCache disk, String driverIdentity) {
        this.disk = disk;
        this.driverIdentity = driverIdentity;
    }

    /** The cache, or null when it is off or the driver can't return program binaries. Render thread only. */
    public static @Nullable ProgramBinaryCache get() {
        if (!initTried) {
            initTried = true;

            if (VeloxPlatformTuning.PROGRAM_CACHE) {
                try {
                    if (VeloxNatives.INSTANCE.hasProgramBinaries()) {
                        String identity = LWJGL.glGetString(0x1F00) + "\n" + LWJGL.glGetString(0x1F01) + "\n"
                                + LWJGL.glGetString(0x1F02); // GL_VENDOR, GL_RENDERER, GL_VERSION
                        instance = new ProgramBinaryCache(new DiskCache(cacheDir().resolve("programs"), ".bin",
                                VeloxPlatformTuning.PROGRAM_CACHE_MIB * 1024L * 1024L), identity);
                        LOGGER.info("Velox: program binary cache on, in {}", instance.disk.dir().toAbsolutePath());
                    } else {
                        LOGGER.info("Velox: program binary cache unavailable (needs GL 4.1 or ARB_get_program_binary with a binary format)");
                    }
                } catch (RuntimeException | LinkageError e) {
                    LOGGER.warn("Velox: program binary cache setup failed; it stays off", e);
                    instance = null;
                }
            }
        }

        return instance;
    }

    static Path cacheDir() {
        return Path.of(VeloxPlatformTuning.CACHE_DIR);
    }

    // ===================== KEYS (pure) =====================

    /**
     * The cache key for one program.
     *
     * @param driverIdentity GL vendor, renderer and version
     * @param stageSources   final source text per stage, in a fixed stage order
     * @param attributes     attribute name to index bindings made before linking
     * @param fragmentData   fragment output name to index bindings made before linking
     */
    static String key(String driverIdentity, String[] stageSources, Map<String, Integer> attributes,
                      Map<String, Integer> fragmentData) {
        MessageDigest digest;

        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }

        update(digest, "velox-program-cache-v" + VERSION);
        update(digest, driverIdentity);

        for (String source : stageSources) {
            update(digest, source);
        }

        attributes.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> update(digest, "attrib " + e.getKey() + "=" + e.getValue()));
        fragmentData.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> update(digest, "frag " + e.getKey() + "=" + e.getValue()));

        StringBuilder hex = new StringBuilder(64);

        for (byte b : digest.digest()) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }

        return hex.toString();
    }

    private static void update(MessageDigest digest, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }

    // ===================== FILE FORMAT (pure) =====================

    /** Header (magic, version, binary format, length, CRC32 of the binary), then the binary. Little-endian. */
    static byte[] encode(int format, byte[] binary) {
        CRC32 crc = new CRC32();
        crc.update(binary);

        ByteBuffer out = ByteBuffer.allocate(HEADER_BYTES + binary.length).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(MAGIC).putInt(VERSION).putInt(format).putInt(binary.length).putInt((int) crc.getValue());
        out.put(binary);
        return out.array();
    }

    /** The binary in a cache file, or null if the file is damaged or from another version. */
    static VeloxNatives.@Nullable ProgramBinary decode(byte @Nullable [] file) {
        if (file == null || file.length < HEADER_BYTES) {
            return null;
        }

        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);

        if (in.getInt() != MAGIC || in.getInt() != VERSION) {
            return null;
        }

        int format = in.getInt();
        int length = in.getInt();
        int expectedCrc = in.getInt();

        if (length <= 0 || length != file.length - HEADER_BYTES) {
            return null;
        }

        byte[] binary = new byte[length];
        in.get(binary);

        CRC32 crc = new CRC32();
        crc.update(binary);

        if ((int) crc.getValue() != expectedCrc) {
            return null;
        }

        return new VeloxNatives.ProgramBinary(format, binary);
    }

    // ===================== GL GLUE (render thread) =====================

    public String keyFor(String[] stageSources, Map<String, Integer> attributes, Map<String, Integer> fragmentData) {
        return key(this.driverIdentity, stageSources, attributes, fragmentData);
    }

    /**
     * Creates a program from the cached binary for {@code key}.
     *
     * @return the linked program's handle, or 0 on a miss or a binary the driver rejected
     */
    public int tryLoad(String key) {
        VeloxNatives.ProgramBinary binary = decode(this.disk.read(key));

        if (binary == null) {
            this.misses++;
            return 0;
        }

        int program = LWJGL.glCreateProgram();

        try {
            VeloxNatives.INSTANCE.loadProgramBinary(program, binary.format(), binary.data());

            if (LWJGL.glGetProgrami(program, GL_LINK_STATUS) == 1) {
                this.hits++;
                return program;
            }
        } catch (RuntimeException e) {
            LOGGER.debug("Velox: cached program binary failed to load", e);
        }

        LWJGL.glDeleteProgram(program);
        this.disk.delete(key);
        this.rejected++;
        this.misses++;
        return 0;
    }

    /** Asks the driver to keep the binary retrievable; call before linking a program that {@link #store} will save. */
    public void prepare(int program) {
        try {
            VeloxNatives.INSTANCE.setProgramBinaryRetrievable(program);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.debug("Velox: GL_PROGRAM_BINARY_RETRIEVABLE_HINT failed", e);
        }
    }

    /** Saves a linked program's binary under {@code key}. */
    public void store(String key, int program) {
        try {
            VeloxNatives.ProgramBinary binary = VeloxNatives.INSTANCE.getProgramBinary(program);

            if (binary != null && this.disk.write(key, encode(binary.format(), binary.data()))) {
                this.stored++;
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.debug("Velox: could not read back a program binary", e);
        }
    }

    public String describe() {
        return "programs: " + this.hits + " from cache, " + this.misses + " compiled"
                + (this.rejected > 0 ? " (" + this.rejected + " rejected by the driver)" : "") + ", " + this.stored + " saved";
    }

    int hits() {
        return this.hits;
    }

    int misses() {
        return this.misses;
    }
}
