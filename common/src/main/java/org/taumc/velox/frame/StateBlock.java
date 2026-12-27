package org.taumc.velox.frame;

/**
 * The fixed-function state a draw packet needs (plan cpu-frame #4, "state blocks"), interned to a small id by
 * {@link StateBlocks} so packet keys can sort on it. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 *
 * @param depthTest     GL_DEPTH_TEST
 * @param depthFunc     glDepthFunc (e.g. GL_LEQUAL 0x0203)
 * @param depthMask     glDepthMask
 * @param cull          GL_CULL_FACE (back faces)
 * @param blend         blend mode
 * @param colorMask     glColorMask as 4 bits, red = 8, green = 4, blue = 2, alpha = 1
 * @param offsetFactor  glPolygonOffset factor (polygon offset is on when factor or units is not 0)
 * @param offsetUnits   glPolygonOffset units
 * @param alphaRef      alpha test reference for GL_GREATER, or a negative value for no alpha test
 */
public record StateBlock(boolean depthTest, int depthFunc, boolean depthMask, boolean cull, Blend blend, int colorMask,
                         float offsetFactor, float offsetUnits, float alphaRef) {
    public static final int GL_LEQUAL = 0x0203;

    /** Opaque entity defaults: depth test and write, back faces culled, no blending, alpha test at 0.1. */
    public static final StateBlock OPAQUE = new StateBlock(true, GL_LEQUAL, true, true, Blend.NONE, 0xF, 0, 0, 0.1f);

    /** Translucent: depth test without depth writes, alpha blending. */
    public static final StateBlock TRANSLUCENT = new StateBlock(true, GL_LEQUAL, false, true, Blend.ALPHA, 0xF, 0, 0,
            0.003921569f);

    public enum Blend {
        NONE,
        /** SRC_ALPHA, ONE_MINUS_SRC_ALPHA */
        ALPHA,
        /** SRC_ALPHA, ONE */
        ADDITIVE,
        /** ONE, ONE_MINUS_SRC_ALPHA */
        PREMULTIPLIED,
        /** SRC_COLOR, ONE (vanilla's enchantment glint) */
        GLINT
    }

    public StateBlock {
        if (blend == null) {
            throw new IllegalArgumentException("blend");
        }

        colorMask &= 0xF;
    }

    public boolean polygonOffset() {
        return this.offsetFactor != 0 || this.offsetUnits != 0;
    }

    public boolean alphaTest() {
        return this.alphaRef >= 0;
    }
}
