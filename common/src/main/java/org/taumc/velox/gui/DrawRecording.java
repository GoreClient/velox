package org.taumc.velox.gui;

import java.util.Arrays;

/**
 * A recorded list of 2D draw calls: filled rectangles ({@code GuiElement.fill} in 1.8.9), text
 * ({@code TextRenderer.draw}) and textured rectangles from the bound texture ({@code GuiElement.drawTexture(IIIIII)},
 * MCP {@code drawTexturedModalRect}). Recorded while vanilla draws a panel, replayed with the same arguments on later frames
 * while nothing it depends on changed. Arrays grow on demand and are reused, so recording and replaying allocate
 * nothing once the arrays are big enough.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3; textured rectangles and batched
 * replay for {@code -Dvelox.retainedHud}).</p>
 */
public final class DrawRecording {
    public static final byte FILL = 0;
    public static final byte TEXT = 1;
    public static final byte TEXTURE = 2;
    private static final int INTS = 6;

    /** Receives replayed calls. */
    public interface Sink {
        void fill(int x1, int y1, int x2, int y2, int color);

        void text(String text, int x, int y, int color);

        /** One textured rectangle, as vanilla draws it (one draw call each). */
        default void texture(int x, int y, int u, int v, int width, int height) {
            throw new UnsupportedOperationException("texture");
        }

        /** Batched replay: a run of consecutive textured rectangles starts; they all go into one draw. */
        default void beginTextures() {
            throw new UnsupportedOperationException("beginTextures");
        }

        default void batchTexture(int x, int y, int u, int v, int width, int height) {
            throw new UnsupportedOperationException("batchTexture");
        }

        default void endTextures() {
            throw new UnsupportedOperationException("endTextures");
        }
    }

    private byte[] ops = new byte[32];
    private int[] ints = new int[32 * INTS];
    private String[] strings = new String[32];
    private int count;

    public void clear() {
        Arrays.fill(this.strings, 0, this.count, null);
        this.count = 0;
    }

    public int size() {
        return this.count;
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        int i = this.next(FILL, null);
        int[] a = this.ints;
        a[i] = x1;
        a[i + 1] = y1;
        a[i + 2] = x2;
        a[i + 3] = y2;
        a[i + 4] = color;
        a[i + 5] = 0;
    }

    public void text(String text, int x, int y, int color) {
        int i = this.next(TEXT, text);
        int[] a = this.ints;
        a[i] = x;
        a[i + 1] = y;
        a[i + 2] = color;
        a[i + 3] = 0;
        a[i + 4] = 0;
        a[i + 5] = 0;
    }

    public void texture(int x, int y, int u, int v, int width, int height) {
        int i = this.next(TEXTURE, null);
        int[] a = this.ints;
        a[i] = x;
        a[i + 1] = y;
        a[i + 2] = u;
        a[i + 3] = v;
        a[i + 4] = width;
        a[i + 5] = height;
    }

    private int next(byte op, String text) {
        if (this.count == this.ops.length) {
            int n = this.count * 2;
            this.ops = Arrays.copyOf(this.ops, n);
            this.ints = Arrays.copyOf(this.ints, n * INTS);
            this.strings = Arrays.copyOf(this.strings, n);
        }

        int index = this.count++;
        this.ops[index] = op;
        this.strings[index] = text;
        return index * INTS;
    }

    public byte op(int index) {
        return this.ops[index];
    }

    public int arg(int index, int arg) {
        return this.ints[index * INTS + arg];
    }

    public String string(int index) {
        return this.strings[index];
    }

    /** Replays every call, in order. */
    public void replay(Sink sink) {
        this.replay(sink, false);
    }

    /**
     * Replays every call, in order. With {@code batchTextures}, each run of consecutive textured rectangles goes to the
     * sink's batch calls (one draw for the run) instead of one {@link Sink#texture} call each.
     */
    public void replay(Sink sink, boolean batchTextures) {
        int[] a = this.ints;
        boolean inBatch = false;

        for (int index = 0; index < this.count; index++) {
            int i = index * INTS;
            byte op = this.ops[index];

            if (op == TEXTURE && batchTextures) {
                if (!inBatch) {
                    sink.beginTextures();
                    inBatch = true;
                }

                sink.batchTexture(a[i], a[i + 1], a[i + 2], a[i + 3], a[i + 4], a[i + 5]);
                continue;
            }

            if (inBatch) {
                sink.endTextures();
                inBatch = false;
            }

            if (op == FILL) {
                sink.fill(a[i], a[i + 1], a[i + 2], a[i + 3], a[i + 4]);
            } else if (op == TEXT) {
                sink.text(this.strings[index], a[i], a[i + 1], a[i + 2]);
            } else {
                sink.texture(a[i], a[i + 1], a[i + 2], a[i + 3], a[i + 4], a[i + 5]);
            }
        }

        if (inBatch) {
            sink.endTextures();
        }
    }

    /** Whether both hold the same calls with equal arguments and equal strings. */
    public boolean sameAs(DrawRecording other) {
        if (this.count != other.count) {
            return false;
        }

        for (int index = 0; index < this.count; index++) {
            if (this.ops[index] != other.ops[index] || !java.util.Objects.equals(this.strings[index], other.strings[index])) {
                return false;
            }
        }

        return Arrays.equals(this.ints, 0, this.count * INTS, other.ints, 0, other.count * INTS);
    }

    /** A short description of the first difference from {@code other}, for logs. */
    public String describeDifference(DrawRecording other) {
        int n = Math.min(this.count, other.count);

        for (int index = 0; index < n; index++) {
            if (this.ops[index] != other.ops[index] || !java.util.Objects.equals(this.strings[index], other.strings[index])
                    || !Arrays.equals(this.ints, index * INTS, index * INTS + INTS, other.ints, index * INTS, index * INTS + INTS)) {
                return "call " + index + ": " + this.describe(index) + " vs " + other.describe(index);
            }
        }

        return this.count + " calls vs " + other.count;
    }

    private String describe(int index) {
        int i = index * INTS;

        switch (this.ops[index]) {
            case FILL:
                return "fill(" + this.ints[i] + "," + this.ints[i + 1] + "," + this.ints[i + 2] + "," + this.ints[i + 3] + "," + Integer.toHexString(this.ints[i + 4]) + ")";
            case TEXT:
                return "text(\"" + this.strings[index] + "\"," + this.ints[i] + "," + this.ints[i + 1] + "," + Integer.toHexString(this.ints[i + 2]) + ")";
            default:
                return "texture(" + this.ints[i] + "," + this.ints[i + 1] + "," + this.ints[i + 2] + "," + this.ints[i + 3] + "," + this.ints[i + 4] + "," + this.ints[i + 5] + ")";
        }
    }
}
