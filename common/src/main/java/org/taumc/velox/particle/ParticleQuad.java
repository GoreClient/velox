package org.taumc.velox.particle;

/**
 * The camera-facing particle quad of 1.8.9's base particle render ({@code Particle.render}, MCP
 * {@code EntityFX.renderParticle}), as plain math: the four corners vanilla writes, in vanilla's order and with vanilla's
 * float evaluation order, and the same corners as the instanced vertex shader ({@link ParticleShaders}) derives them from
 * one instance record. Also the packing of colour and light exactly as vanilla's buffer stores them.
 *
 * <p>Vanilla's base render, as assumed here from well-known 1.8.9 behaviour (checked in game by
 * {@code -Dvelox.gpuParticles=verify}, which compares these corners with what vanilla wrote): with the interpolated,
 * camera-relative centre {@code P}, half-size {@code s = 0.1 * scale} and the five rotation arguments {@code p1..p5} in
 * the order the render method receives them, the corners are, in order:</p>
 * <pre>
 *   c0 = (P.x - p1*s - p4*s, P.y - p2*s, P.z - p3*s - p5*s)   uv (maxU, maxV)
 *   c1 = (P.x - p1*s + p4*s, P.y + p2*s, P.z - p3*s + p5*s)   uv (maxU, minV)
 *   c2 = (P.x + p1*s + p4*s, P.y + p2*s, P.z + p3*s + p5*s)   uv (minU, minV)
 *   c3 = (P.x + p1*s - p4*s, P.y - p2*s, P.z + p3*s - p5*s)   uv (minU, maxV)
 * </pre>
 * <p>so corner {@code (a, b)} with {@code a, b = ±1} is {@code P + a*s*(p1, 0, p3) + b*s*(p4, p2, p5)}, {@code u = a < 0 ?
 * maxU : minU}, {@code v = b < 0 ? maxV : minV}. The shader draws a 4-vertex triangle strip c0, c1, c3, c2, i.e. vertex
 * {@code i} has {@code a = (i & 2) != 0 ? 1 : -1}, {@code b = (i & 1) != 0 ? 1 : -1}; a planar quad split along either
 * diagonal covers the same pixels with the same (affine) attributes.</p>
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.gpuParticles}).</p>
 */
public final class ParticleQuad {
    /** Vanilla's uv inset for the 16x16 particle sheet: a cell spans 0.0624375, not 0.0625. */
    public static final float CELL_SPAN = 0.0624375F;

    private ParticleQuad() {
    }

    /** {@code a} of vanilla corner {@code k} (0..3). */
    public static int cornerA(int k) {
        return k < 2 ? -1 : 1;
    }

    /** {@code b} of vanilla corner {@code k} (0..3). */
    public static int cornerB(int k) {
        return k == 0 || k == 3 ? -1 : 1;
    }

    /** The vanilla corner drawn as triangle-strip vertex {@code i} (0..3). */
    public static int stripCorner(int i) {
        return (i & 2) == 0 ? ((i & 1) == 0 ? 0 : 1) : ((i & 1) == 0 ? 3 : 2);
    }

    /**
     * Vanilla's corner {@code k}: writes x, y, z to {@code out[0..2]} with vanilla's evaluation order
     * ({@code (P - p*s) - q*s} etc.).
     */
    public static void vanillaCorner(int k, float px, float py, float pz, float s, float p1, float p2, float p3, float p4,
                                     float p5, float[] out) {
        float x1 = p1 * s, x4 = p4 * s, y2 = p2 * s, z3 = p3 * s, z5 = p5 * s;

        switch (k) {
            case 0:
                out[0] = px - x1 - x4;
                out[1] = py - y2;
                out[2] = pz - z3 - z5;
                break;
            case 1:
                out[0] = px - x1 + x4;
                out[1] = py + y2;
                out[2] = pz - z3 + z5;
                break;
            case 2:
                out[0] = px + x1 + x4;
                out[1] = py + y2;
                out[2] = pz + z3 + z5;
                break;
            default:
                out[0] = px + x1 - x4;
                out[1] = py - y2;
                out[2] = pz + z3 - z5;
                break;
        }
    }

    /** The shader's form of strip vertex {@code i}: {@code P + a*s*axisA + b*s*axisB}, axisA = (p1, 0, p3), axisB = (p4, p2, p5). */
    public static void shaderCorner(int i, float px, float py, float pz, float s, float p1, float p2, float p3, float p4,
                                    float p5, float[] out) {
        float as = ((i & 2) != 0 ? 1.0F : -1.0F) * s;
        float bs = ((i & 1) != 0 ? 1.0F : -1.0F) * s;
        out[0] = px + as * p1 + bs * p4;
        out[1] = py + as * 0.0F + bs * p2;
        out[2] = pz + as * p3 + bs * p5;
    }

    /** The u vanilla writes at corner {@code k}. */
    public static float u(int k, float minU, float maxU) {
        return cornerA(k) < 0 ? maxU : minU;
    }

    /** The v vanilla writes at corner {@code k}. */
    public static float v(int k, float minV, float maxV) {
        return cornerB(k) < 0 ? maxV : minV;
    }

    /**
     * The colour as vanilla's buffer stores it on a little-endian machine ({@code color(float...)} → {@code (int)(c * 255)}
     * per channel, packed {@code a << 24 | b << 16 | g << 8 | r} without masking, so out-of-range values spill into the
     * neighbouring channel exactly as they do in vanilla).
     */
    public static int packColor(float r, float g, float b, float a) {
        int ri = (int) (r * 255.0F), gi = (int) (g * 255.0F), bi = (int) (b * 255.0F), ai = (int) (a * 255.0F);
        return ai << 24 | bi << 16 | gi << 8 | ri;
    }

    /**
     * The two lightmap shorts as vanilla's buffer stores them, as one little-endian int: vanilla passes
     * {@code (light >> 16 & 0xFFFF, light & 0xFFFF)} to the builder's lightmap call, which stores its second argument
     * first (assumed), so the first short is {@code light & 0xFFFF} (block) and the second {@code light >> 16} (sky).
     */
    public static int packLight(int light) {
        int sky = light >> 16 & 0xFFFF;
        int block = light & 0xFFFF;
        return sky << 16 | block;
    }
}
