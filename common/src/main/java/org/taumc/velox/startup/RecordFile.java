package org.taumc.velox.startup;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * One cache file of content-addressed records, appended to as a session finds new ones. Each record carries a kind, a
 * 128-bit key, its payload and a CRC32; a torn or damaged tail is cut off when the file is opened, a damaged record is
 * skipped when read. Payloads are read on demand, so the file is never held in memory. Velox (a fork of Celeritas,
 * LGPL-3.0), 2026-12-17.
 *
 * <p>Not thread-safe.</p>
 */
final class RecordFile implements AutoCloseable {
    static final int FILE_MAGIC = 0x56584143; // "VXAC"
    static final int FILE_VERSION = 1;
    static final int HEADER_BYTES = 16;
    static final int RECORD_MAGIC = 0x52454331; // "REC1"
    /** magic, kind, key (two longs), payload length */
    static final int RECORD_HEADER_BYTES = 4 + 1 + 16 + 4;
    static final int RECORD_TRAILER_BYTES = 4;

    record Slot(byte kind, Hash128 key) {
    }

    private record Location(long offset, int length) {
        long recordBytes() {
            return RECORD_HEADER_BYTES + (long) this.length + RECORD_TRAILER_BYTES;
        }
    }

    private final Path path;
    private final FileChannel channel;
    private final long maxBytes;
    private final Map<Slot, Location> index = new HashMap<>();
    private final Set<Slot> used = new LinkedHashSet<>();
    private long end;
    private long usedBytes;
    private boolean full;
    private int damaged;

    private RecordFile(Path path, FileChannel channel, long maxBytes) {
        this.path = path;
        this.channel = channel;
        this.maxBytes = maxBytes;
    }

    /** Opens (or creates) a record file, keeping only its intact records. */
    static RecordFile open(Path path, long maxBytes) throws IOException {
        Path parent = path.toAbsolutePath().getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }

        FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ,
                StandardOpenOption.WRITE);
        RecordFile file = new RecordFile(path, channel, maxBytes);

        try {
            file.scan();
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }

        return file;
    }

    private void scan() throws IOException {
        long size = this.channel.size();
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        if (size < HEADER_BYTES || readFully(header, 0) < HEADER_BYTES
                || header.getInt(0) != FILE_MAGIC || header.getInt(4) != FILE_VERSION) {
            this.reset();
            return;
        }

        long pos = HEADER_BYTES;
        ByteBuffer rec = ByteBuffer.allocate(RECORD_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);

        while (pos + RECORD_HEADER_BYTES + RECORD_TRAILER_BYTES <= size) {
            rec.clear();

            if (readFully(rec, pos) < RECORD_HEADER_BYTES || rec.getInt(0) != RECORD_MAGIC) {
                break;
            }

            int length = rec.getInt(21);

            if (length < 0 || pos + RECORD_HEADER_BYTES + (long) length + RECORD_TRAILER_BYTES > size) {
                break;
            }

            Slot slot = new Slot(rec.get(4), new Hash128(rec.getLong(5), rec.getLong(13)));
            this.index.putIfAbsent(slot, new Location(pos, length));
            pos += RECORD_HEADER_BYTES + (long) length + RECORD_TRAILER_BYTES;
        }

        if (pos != size) {
            this.channel.truncate(pos); // a torn write at the end, or garbage
        }

        this.end = pos;
    }

    private void reset() throws IOException {
        this.channel.truncate(0);
        ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(FILE_MAGIC).putInt(FILE_VERSION).putInt(0).putInt(0).flip();
        writeFully(this.channel, header, 0);
        this.index.clear();
        this.end = HEADER_BYTES;
    }

    private int readFully(ByteBuffer buffer, long position) throws IOException {
        int total = 0;

        while (buffer.hasRemaining()) {
            int n = this.channel.read(buffer, position + total);

            if (n < 0) {
                break;
            }

            total += n;
        }

        return total;
    }

    private static void writeFully(FileChannel channel, ByteBuffer buffer, long position) throws IOException {
        long at = position;

        while (buffer.hasRemaining()) {
            at += channel.write(buffer, at);
        }
    }

    boolean contains(byte kind, Hash128 key) {
        return this.index.containsKey(new Slot(kind, key));
    }

    /** The payload stored under the key, or null when absent or damaged. Marks the record as used this session. */
    byte @Nullable [] read(byte kind, Hash128 key) throws IOException {
        Slot slot = new Slot(kind, key);
        Location loc = this.index.get(slot);

        if (loc == null) {
            return null;
        }

        ByteBuffer buffer = ByteBuffer.allocate((int) loc.recordBytes()).order(ByteOrder.LITTLE_ENDIAN);

        if (readFully(buffer, loc.offset) != buffer.capacity() || !checkRecord(buffer.array(), loc.length)) {
            this.index.remove(slot);
            this.damaged++;
            return null;
        }

        if (this.used.add(slot)) {
            this.usedBytes += loc.recordBytes();
        }

        byte[] payload = new byte[loc.length];
        System.arraycopy(buffer.array(), RECORD_HEADER_BYTES, payload, 0, loc.length);
        return payload;
    }

    private static boolean checkRecord(byte[] record, int length) {
        ByteBuffer view = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN);

        if (view.getInt(0) != RECORD_MAGIC || view.getInt(21) != length) {
            return false;
        }

        CRC32 crc = new CRC32();
        crc.update(record, 0, RECORD_HEADER_BYTES + length);
        return (int) crc.getValue() == view.getInt(RECORD_HEADER_BYTES + length);
    }

    /**
     * Appends a record unless one with the key exists (which then counts as used) or the file would pass its size cap.
     *
     * @return whether the key is now stored
     */
    boolean append(byte kind, Hash128 key, byte[] payload) throws IOException {
        Slot slot = new Slot(kind, key);
        Location existing = this.index.get(slot);

        if (existing != null) {
            if (this.used.add(slot)) {
                this.usedBytes += existing.recordBytes();
            }

            return true;
        }

        long bytes = RECORD_HEADER_BYTES + (long) payload.length + RECORD_TRAILER_BYTES;

        if (this.end + bytes > this.maxBytes) {
            this.full = true;
            return false;
        }

        ByteBuffer record = ByteBuffer.allocate((int) bytes).order(ByteOrder.LITTLE_ENDIAN);
        record.putInt(RECORD_MAGIC).put(kind).putLong(key.hi()).putLong(key.lo()).putInt(payload.length).put(payload);
        CRC32 crc = new CRC32();
        crc.update(record.array(), 0, RECORD_HEADER_BYTES + payload.length);
        record.putInt((int) crc.getValue()).flip();
        writeFully(this.channel, record, this.end);

        this.index.put(slot, new Location(this.end, payload.length));
        this.used.add(slot);
        this.usedBytes += bytes;
        this.end += bytes;
        return true;
    }

    long sizeBytes() {
        return this.end;
    }

    long usedBytes() {
        return this.usedBytes;
    }

    int records() {
        return this.index.size();
    }

    int damagedRecords() {
        return this.damaged;
    }

    /** Whether an append was refused for the size cap this session. */
    boolean full() {
        return this.full;
    }

    /** More than half the file is records this session didn't touch (another mip level, an old pack version...). */
    boolean worthCompacting() {
        return this.end - HEADER_BYTES > 2 * Math.max(this.usedBytes, 1);
    }

    @Override
    public void close() throws IOException {
        this.channel.close();
    }

    /**
     * Rewrites the file with only the records used this session, then closes it. The new file replaces the old one in
     * one move, so a crash leaves one or the other.
     */
    void compactAndClose() throws IOException {
        Path tmp = Files.createTempFile(this.path.toAbsolutePath().getParent(), this.path.getFileName().toString(),
                ".tmp");

        try {
            try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
                header.putInt(FILE_MAGIC).putInt(FILE_VERSION).putInt(0).putInt(0).flip();
                writeFully(out, header, 0);
                long at = HEADER_BYTES;
                List<Location> keep = new ArrayList<>();

                for (Slot slot : this.used) {
                    Location loc = this.index.get(slot);

                    if (loc != null) {
                        keep.add(loc);
                    }
                }

                for (Location loc : keep) {
                    long copied = 0;
                    long bytes = loc.recordBytes();

                    while (copied < bytes) {
                        long n = this.channel.transferTo(loc.offset + copied, bytes - copied, out.position(at + copied));

                        if (n <= 0) {
                            throw new IOException("short copy from " + this.path);
                        }

                        copied += n;
                    }

                    at += bytes;
                }
            }

            this.channel.close();

            try {
                Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, this.path, StandardCopyOption.REPLACE_EXISTING);
            }

            tmp = null;
        } finally {
            if (this.channel.isOpen()) {
                this.channel.close();
            }

            if (tmp != null) {
                Files.deleteIfExists(tmp);
            }
        }
    }
}
