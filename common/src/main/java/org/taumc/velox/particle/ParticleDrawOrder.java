package org.taumc.velox.particle;

/**
 * Keeps vanilla's draw order within a particle layer when some particles go to the instanced draw and the others
 * (classes with their own vertex code) still write vertices into vanilla's buffer. Vanilla draws a layer as one draw in
 * list order; here, whenever the kind switches, what is pending of the other kind is drawn first, so the sequence of
 * draws reproduces the list order exactly (a particle that writes both kinds is the one exception: its vertices are
 * drawn before its instance).
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.gpuParticles}).</p>
 */
public final class ParticleDrawOrder {
    /** Draws what is pending. */
    public interface Target {
        /** Draws the vertices written into vanilla's buffer so far and restarts it. */
        void drawCaptured();

        /** Draws instance records {@code [from, to)}. */
        void drawInstances(int from, int to);
    }

    private boolean capturedPending;
    private int instancesDrawn;

    /** A layer starts (vanilla's buffer is empty and the instance buffer cleared). */
    public void beginLayer() {
        this.capturedPending = false;
        this.instancesDrawn = 0;
    }

    /**
     * After one particle's render: whether it wrote vertices into vanilla's buffer, and the instance count before and
     * after it.
     */
    public void afterParticle(boolean wroteVertices, int instancesBefore, int instancesAfter, Target target) {
        boolean wroteInstances = instancesAfter > instancesBefore;

        if (wroteInstances && !wroteVertices) {
            if (this.capturedPending) {
                target.drawCaptured(); // only earlier particles' vertices are in vanilla's buffer
                this.capturedPending = false;
            }

            return;
        }

        if (wroteVertices) {
            if (instancesBefore > this.instancesDrawn) {
                // Earlier instances come before this particle; vanilla's buffer holds nothing older than them except
                // what is already drawn, so draw them now and leave this particle's vertices pending.
                target.drawInstances(this.instancesDrawn, instancesBefore);
                this.instancesDrawn = instancesBefore;
            }

            this.capturedPending = true;

            if (wroteInstances) {
                target.drawCaptured(); // the exception: this particle's vertices before its instance
                this.capturedPending = false;
            }
        }
    }

    /**
     * Before vanilla's own draw at the end of the layer: draws pending instances. When instances are pending, nothing
     * older is pending in vanilla's buffer (it was drawn when the first of them arrived), so vanilla's draw that follows
     * only draws an empty buffer, or vertices newer than every drawn instance.
     */
    public void endLayer(int instances, Target target) {
        if (instances > this.instancesDrawn) {
            if (this.capturedPending) {
                target.drawCaptured(); // can't happen with the invariant above; kept for safety
                this.capturedPending = false;
            }

            target.drawInstances(this.instancesDrawn, instances);
            this.instancesDrawn = instances;
        }
    }
}
