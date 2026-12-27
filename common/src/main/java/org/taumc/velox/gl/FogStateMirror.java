package org.taumc.velox.gl;

/**
 * Fixed-function fog state as the game last set it, fed by the front end from 1.8.9's {@code GlStateManager} fog
 * calls (captured at their start, before {@code GlStateManager}'s own cache can skip a call). It starts at GL's
 * defaults, which is also where {@code GlStateManager}'s cache starts.
 *
 * <p>{@link #read(int)} answers as the front end's GL reads would: start and end rounded to integers (upstream reads
 * them with {@code glGetInteger}), the mode as its GL enum and the enabled flag as 1 or 0. {@code glPushAttrib}'s
 * enable bit is mirrored for the fog flag, since {@code glPopAttrib} restores it behind {@code GlStateManager}'s back.
 * Anything that changes fog with direct {@code GL11} calls makes this wrong; {@code -Dvelox.noGlGet=verify} finds out.</p>
 *
 * <p>Render thread only. Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17.</p>
 */
public final class FogStateMirror implements FogReadbackCache.Reader {
    public static final int GL_EXP = 0x0800;
    public static final int GL_ENABLE_BIT = 0x00002000;

    private boolean enabled;
    private int mode = GL_EXP;
    private float density = 1.0F;
    private float start = 0.0F;
    private float end = 1.0F;

    private final boolean[] enabledStack = new boolean[16];
    private final boolean[] pushedEnableBit = new boolean[16];
    private int attribDepth;

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setMode(int mode) {
        this.mode = mode;
    }

    public void setDensity(float density) {
        this.density = density;
    }

    public void setStart(float start) {
        this.start = start;
    }

    public void setEnd(float end) {
        this.end = end;
    }

    /** {@code glPushAttrib(mask)}. */
    public void pushAttrib(int mask) {
        if (this.attribDepth < this.enabledStack.length) {
            this.enabledStack[this.attribDepth] = this.enabled;
            this.pushedEnableBit[this.attribDepth] = (mask & GL_ENABLE_BIT) != 0;
        }

        this.attribDepth++;
    }

    /** {@code glPopAttrib()}. */
    public void popAttrib() {
        if (this.attribDepth == 0) {
            return;
        }

        this.attribDepth--;

        if (this.attribDepth < this.enabledStack.length && this.pushedEnableBit[this.attribDepth]) {
            this.enabled = this.enabledStack[this.attribDepth];
        }
    }

    @Override
    public float read(int field) {
        switch (field) {
            case FogReadbackCache.ENABLED:
                return this.enabled ? 1.0F : 0.0F;
            case FogReadbackCache.MODE:
                return this.mode;
            case FogReadbackCache.START:
                return Math.round(this.start);
            case FogReadbackCache.END:
                return Math.round(this.end);
            case FogReadbackCache.DENSITY:
                return this.density;
            default:
                throw new IllegalArgumentException("Unknown fog field " + field);
        }
    }
}
