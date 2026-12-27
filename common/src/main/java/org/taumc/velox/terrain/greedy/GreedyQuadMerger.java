package org.taumc.velox.terrain.greedy;

import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/**
 * Velox (a fork of Celeritas), 2026-12-17: greedy merging of one section's coplanar unit faces.
 *
 * <p>A quad is a candidate when it is an axis-aligned 1 x 1 square on integer block edges whose four corners share one
 * color and one light value, and whose texture coordinates are a power-of-two sized rectangle mapped onto the square
 * by a rotation or mirror. Candidates that agree in everything but their position are merged into rectangles; a
 * merged quad keeps the rectangle's texture origin in its texture coordinates and, per corner, its tiling coordinate
 * (in repeats of the texture rectangle) and the rectangle's size. The fragment shader wraps the coordinate with
 * {@code fract}, so each block still shows exactly the texels it showed before. Quads that merge with nothing are
 * written back unchanged.</p>
 *
 * <p>Not thread-safe; one per mesh buffer.</p>
 */
public final class GreedyQuadMerger {
    private static final float EPSILON = 1.0e-4f;
    private static final int MAX_GRID_CELLS = 64 * 64;

    /** Writes a quad, returning the address it was written at. */
    @FunctionalInterface
    public interface QuadSink {
        long write(ChunkVertexEncoder.Vertex[] vertices, Material material);
    }

    /** Called for each merged quad written, with its corners' tiling data. */
    @FunctionalInterface
    public interface TilePatcher {
        void patch(long address, int[] tileWords);
    }

    private record Key(int axis, int plane, Material material, int color, int light, int u0, int v0, int du, int dv,
                       int cornerPattern, int uvPattern, int vanillaNormal, int trueNormal) {
    }

    private static final class Group {
        final ChunkVertexEncoder.Vertex[] template = ChunkVertexEncoder.Vertex.uninitializedQuad();
        final int[] cornerA = new int[4], cornerB = new int[4];
        final Material material;
        int[] cells = new int[16];
        int count;

        Group(Material material) {
            this.material = material;
        }
    }

    private final HashMap<Key, Group> groups = new HashMap<>();
    private final ArrayList<Group> order = new ArrayList<>();
    private final ChunkVertexEncoder.Vertex[] scratch = ChunkVertexEncoder.Vertex.uninitializedQuad();
    private final int[] tileWords = new int[4];
    private final float[] a = new float[4], b = new float[4];

    private int merged, written;

    public boolean hasPending() {
        return !this.order.isEmpty();
    }

    public void clear() {
        this.groups.clear();
        this.order.clear();
    }

    /** {@return how many quads went in and how many came out, over this merger's life, as {in, out}} */
    public int[] counts() {
        return new int[] { this.merged, this.written };
    }

    /**
     * Takes the quad if it can be merged later.
     *
     * @return false if the quad is not a candidate and must be written by the caller now
     */
    public boolean offer(ChunkVertexEncoder.Vertex[] vertices, Material material) {
        if (vertices.length != 4) {
            return false;
        }

        ChunkVertexEncoder.Vertex v0 = vertices[0];

        for (int i = 1; i < 4; i++) {
            ChunkVertexEncoder.Vertex v = vertices[i];

            if (v.color != v0.color || v.light != v0.light || v.vanillaNormal != v0.vanillaNormal || v.trueNormal != v0.trueNormal) {
                return false;
            }
        }

        int axis = planeAxis(vertices);

        if (axis < 0) {
            return false;
        }

        for (int i = 0; i < 4; i++) {
            this.a[i] = coordinate(vertices[i], axis == 0 ? 1 : 0);
            this.b[i] = coordinate(vertices[i], axis == 2 ? 1 : 2);
        }

        float aMin = min(this.a), bMin = min(this.b);
        int cellA = Math.round(aMin), cellB = Math.round(bMin);

        if (Math.abs(aMin - cellA) > EPSILON || Math.abs(bMin - cellB) > EPSILON) {
            return false;
        }

        int cornerPattern = 0, seen = 0;

        for (int i = 0; i < 4; i++) {
            int ca = cornerBit(this.a[i], cellA), cb = cornerBit(this.b[i], cellB);

            if (ca < 0 || cb < 0) {
                return false;
            }

            int corner = ca | (cb << 1);
            seen |= 1 << corner;
            cornerPattern |= corner << (i * 2);
        }

        if (seen != 0b1111) {
            return false;
        }

        // Texture rectangle: exactly two u and two v values, a power-of-two size, mapped by a rotation or mirror.
        float u0 = Math.min(Math.min(vertices[0].u, vertices[1].u), Math.min(vertices[2].u, vertices[3].u));
        float u1 = Math.max(Math.max(vertices[0].u, vertices[1].u), Math.max(vertices[2].u, vertices[3].u));
        float v0f = Math.min(Math.min(vertices[0].v, vertices[1].v), Math.min(vertices[2].v, vertices[3].v));
        float v1f = Math.max(Math.max(vertices[0].v, vertices[1].v), Math.max(vertices[2].v, vertices[3].v));
        float du = u1 - u0, dv = v1f - v0f;

        if (!isPowerOfTwo(du) || !isPowerOfTwo(dv)) {
            return false;
        }

        int uvPattern = 0;

        for (int i = 0; i < 4; i++) {
            float u = vertices[i].u, v = vertices[i].v;

            if ((u != u0 && u != u1) || (v != v0f && v != v1f)) {
                return false;
            }

            uvPattern |= ((u == u1 ? 1 : 0) | (v == v1f ? 2 : 0)) << (i * 2);
        }

        if (mapping(cornerPattern, uvPattern, 0) < 0 || mapping(cornerPattern, uvPattern, 1) < 0) {
            return false;
        }

        Key key = new Key(axis, Float.floatToIntBits(coordinate(v0, axis)), material, v0.color, v0.light,
                Float.floatToIntBits(u0), Float.floatToIntBits(v0f), Float.floatToIntBits(du), Float.floatToIntBits(dv),
                cornerPattern, uvPattern, v0.vanillaNormal, v0.trueNormal);

        Group group = this.groups.get(key);

        if (group == null) {
            group = new Group(material);

            for (int i = 0; i < 4; i++) {
                copy(vertices[i], group.template[i]);
                group.cornerA[i] = (cornerPattern >> (i * 2)) & 1;
                group.cornerB[i] = (cornerPattern >> (i * 2 + 1)) & 1;
            }

            this.groups.put(key, group);
            this.order.add(group);
        }

        if (group.count * 2 == group.cells.length) {
            group.cells = Arrays.copyOf(group.cells, group.cells.length * 2);
        }

        group.cells[group.count * 2] = cellA;
        group.cells[group.count * 2 + 1] = cellB;
        group.count++;
        this.merged++;

        return true;
    }

    /** Merges and writes every pending quad, then forgets them. */
    public void flush(QuadSink sink, TilePatcher patcher) {
        for (Group group : this.order) {
            this.flushGroup(group, sink, patcher);
        }

        this.clear();
    }

    private void flushGroup(Group group, QuadSink sink, TilePatcher patcher) {
        int minA = Integer.MAX_VALUE, minB = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE, maxB = Integer.MIN_VALUE;

        for (int i = 0; i < group.count; i++) {
            minA = Math.min(minA, group.cells[i * 2]);
            maxA = Math.max(maxA, group.cells[i * 2]);
            minB = Math.min(minB, group.cells[i * 2 + 1]);
            maxB = Math.max(maxB, group.cells[i * 2 + 1]);
        }

        int width = maxA - minA + 1, height = maxB - minB + 1;

        if ((long) width * height > MAX_GRID_CELLS) {
            for (int i = 0; i < group.count; i++) {
                this.emit(group, group.cells[i * 2], group.cells[i * 2 + 1], 1, 1, sink, patcher);
            }

            return;
        }

        boolean[] grid = new boolean[width * height];

        for (int i = 0; i < group.count; i++) {
            grid[(group.cells[i * 2 + 1] - minB) * width + (group.cells[i * 2] - minA)] = true;
        }

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!grid[y * width + x]) {
                    continue;
                }

                int w = 1;

                while (x + w < width && grid[y * width + x + w]) {
                    w++;
                }

                int h = 1;

                grow:
                while (y + h < height) {
                    for (int i = 0; i < w; i++) {
                        if (!grid[(y + h) * width + x + i]) {
                            break grow;
                        }
                    }

                    h++;
                }

                for (int j = 0; j < h; j++) {
                    Arrays.fill(grid, (y + j) * width + x, (y + j) * width + x + w, false);
                }

                this.emit(group, minA + x, minB + y, w, h, sink, patcher);
            }
        }
    }

    private void emit(Group group, int cellA, int cellB, int w, int h, QuadSink sink, TilePatcher patcher) {
        ChunkVertexEncoder.Vertex[] out = this.scratch;
        boolean tiled = w > 1 || h > 1;
        int axis = planeAxisOfTemplate(group);
        int axisA = axis == 0 ? 1 : 0, axisB = axis == 2 ? 1 : 2;

        float u0 = Float.POSITIVE_INFINITY, v0 = Float.POSITIVE_INFINITY, u1 = Float.NEGATIVE_INFINITY, v1 = Float.NEGATIVE_INFINITY;

        for (ChunkVertexEncoder.Vertex t : group.template) {
            u0 = Math.min(u0, t.u);
            u1 = Math.max(u1, t.u);
            v0 = Math.min(v0, t.v);
            v1 = Math.max(v1, t.v);
        }

        int cornerPattern = 0, uvPattern = 0;

        for (int i = 0; i < 4; i++) {
            cornerPattern |= (group.cornerA[i] | (group.cornerB[i] << 1)) << (i * 2);
            uvPattern |= ((group.template[i].u == u1 ? 1 : 0) | (group.template[i].v == v1 ? 2 : 0)) << (i * 2);
        }

        int mapU = mapping(cornerPattern, uvPattern, 0), mapV = mapping(cornerPattern, uvPattern, 1);
        int expU = -Math.getExponent(u1 - u0), expV = -Math.getExponent(v1 - v0);

        for (int i = 0; i < 4; i++) {
            ChunkVertexEncoder.Vertex t = group.template[i];
            copy(t, out[i]);
            setCoordinate(out[i], axisA, cellA + group.cornerA[i] * w);
            setCoordinate(out[i], axisB, cellB + group.cornerB[i] * h);

            if (tiled) {
                out[i].u = u0;
                out[i].v = v0;
                int s = tileCoordinate(mapU, group.cornerA[i] * w, group.cornerB[i] * h);
                int tc = tileCoordinate(mapV, group.cornerA[i] * w, group.cornerB[i] * h);
                this.tileWords[i] = (s & 0xFF) | ((tc & 0xFF) << 8) | ((expU & 0xFF) << 16) | ((expV & 0xFF) << 24);
            }
        }

        long address = sink.write(out, group.material);
        this.written++;

        if (tiled) {
            patcher.patch(address, this.tileWords);
        }
    }

    // --- helpers --------------------------------------------------------------------------------------------------

    /**
     * {@return how the u (component 0) or v (component 1) corner bit follows the position corner bits: 0 = a, 1 = not
     * a, 2 = b, 3 = not b, or -1 if it follows neither}
     */
    static int mapping(int cornerPattern, int uvPattern, int component) {
        for (int map = 0; map < 4; map++) {
            boolean ok = true;

            for (int i = 0; i < 4 && ok; i++) {
                int corner = (cornerPattern >> (i * 2)) & 3;
                int bit = (uvPattern >> (i * 2 + component)) & 1;
                int source = (map < 2 ? corner : corner >> 1) & 1;
                ok = bit == ((map & 1) == 0 ? source : 1 - source);
            }

            if (ok) {
                return map;
            }
        }

        return -1;
    }

    /** {@return the tiling coordinate of a corner at (alpha, beta) blocks into the rectangle, for a mapping} */
    static int tileCoordinate(int map, int alpha, int beta) {
        return switch (map) {
            case 0 -> alpha;
            case 1 -> 1 - alpha;
            case 2 -> beta;
            default -> 1 - beta;
        };
    }

    private int planeAxisOfTemplate(Group group) {
        return planeAxis(group.template);
    }

    private static int planeAxis(ChunkVertexEncoder.Vertex[] vertices) {
        int found = -1;

        for (int axis = 0; axis < 3; axis++) {
            float c = coordinate(vertices[0], axis);
            boolean flat = true;

            for (int i = 1; i < 4 && flat; i++) {
                flat = coordinate(vertices[i], axis) == c;
            }

            if (flat) {
                if (found >= 0) {
                    return -1;
                }

                found = axis;
            }
        }

        return found;
    }

    private static int cornerBit(float value, int cell) {
        if (Math.abs(value - cell) <= EPSILON) {
            return 0;
        }

        if (Math.abs(value - (cell + 1)) <= EPSILON) {
            return 1;
        }

        return -1;
    }

    private static boolean isPowerOfTwo(float value) {
        return value > 0.0f && value == Math.scalb(1.0f, Math.getExponent(value)) && Math.getExponent(value) >= -100;
    }

    private static float min(float[] values) {
        return Math.min(Math.min(values[0], values[1]), Math.min(values[2], values[3]));
    }

    static float coordinate(ChunkVertexEncoder.Vertex v, int axis) {
        return axis == 0 ? v.x : axis == 1 ? v.y : v.z;
    }

    private static void setCoordinate(ChunkVertexEncoder.Vertex v, int axis, float value) {
        if (axis == 0) {
            v.x = value;
        } else if (axis == 1) {
            v.y = value;
        } else {
            v.z = value;
        }
    }

    private static void copy(ChunkVertexEncoder.Vertex from, ChunkVertexEncoder.Vertex to) {
        to.x = from.x;
        to.y = from.y;
        to.z = from.z;
        to.color = from.color;
        to.u = from.u;
        to.v = from.v;
        to.light = from.light;
        to.vanillaNormal = from.vanillaNormal;
        to.trueNormal = from.trueNormal;
    }
}
