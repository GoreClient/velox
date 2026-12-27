package org.taumc.velox.ornithe;

/**
 * Which places of the 1.7.10 block atlas hold sprites without a transparent pixel. That version draws every block of
 * the normal layer with the discard shader; quads with such a sprite can use the solid pass, where hidden pixels are
 * rejected before shading. {@code -Dvelox.solidSprites=false} turns it off.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24. The rule (opaque and not animated) is the one of
 * Celeritas' own 1.7.10 Forge front end.</p>
 */
public final class SolidSprites {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("velox.solidSprites"));

    /** A sprite that knows whether all its pixels are opaque. */
    public interface Source {
        boolean velox$isSolid();
    }

    private static volatile SolidSprites current;

    private final int cell, columns, rows;
    private final boolean[] solid;

    /** @param cell side of a grid cell in pixels: no sprite is smaller, and every sprite starts at a multiple of it */
    public SolidSprites(int width, int height, int cell) {
        this.cell = cell;
        this.columns = Math.max(1, width / cell);
        this.rows = Math.max(1, height / cell);
        this.solid = new boolean[this.columns * this.rows];
    }

    /** Marks a sprite. Cells it covers only in part stay with the discard shader. */
    public void add(int x, int y, int width, int height) {
        for (int row = (y + cell - 1) / cell; row < Math.min(rows, (y + height) / cell); row++) {
            for (int column = (x + cell - 1) / cell; column < Math.min(columns, (x + width) / cell); column++) {
                solid[row * columns + column] = true;
            }
        }
    }

    public boolean at(float u, float v) {
        int column = (int) (u * columns), row = (int) (v * rows);
        return u >= 0 && v >= 0 && column < columns && row < rows && solid[row * columns + column];
    }

    public static void publish(SolidSprites sprites) {
        current = sprites;
    }

    public static boolean isSolid(float u, float v) {
        SolidSprites sprites = current;
        return sprites != null && sprites.at(u, v);
    }

    public static boolean opaque(int[] pixels) {
        for (int pixel : pixels) {
            if (pixel >>> 24 != 255) return false;
        }
        return true;
    }
}
