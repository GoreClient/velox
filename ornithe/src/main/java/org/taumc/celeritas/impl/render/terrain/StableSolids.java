package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.joml.Matrix4f;

import org.lwjgl.opengl.GL15;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Render-thread-owned visibility for ordinary opaque draws. Query the real geometry
 * in order, only after an unchanged view. Never read unfinished results. Reuse a
 * negative result only while the whole preceding draw sequence remains identical.
 */
final class StableSolids {
    private static final int LIMIT = 64;
    private static final int GROUP = 8 * 6; // indices for eight quads
    private static final int TARGET = 0x8C2F; // GL_ANY_SAMPLES_PASSED, OpenGL 3.3
    private final Slot[] slots = new Slot[LIMIT];
    private final Matrix4f proj = new Matrix4f(), view = new Matrix4f();
    private CameraTransform eye;
    private int width, height, frames, pos, count, allowance;
    private boolean sampling, announced;
    private DirectMultiDrawBatch scratch;

    void begin(ChunkRenderMatrices matrices, CameraTransform camera, int w, int h, boolean eligible) {
        sampling = false;
        if (!eligible || !camera.equals(eye) || width != w || height != h ||
                !proj.equals(matrices.projection()) || !view.equals(matrices.modelView())) {
            frames = 0;
            clearFrom(0);
            eye = eligible ? camera : null;
            width = w;
            height = h;
            proj.set(matrices.projection());
            view.set(matrices.modelView());
            return;
        }
        if (frames < 80) { frames++; return; }
        // Guard the default-world depth and raster state. Incompatible passes use
        // the ordinary path and cannot contribute negative visibility evidence.
        if (frames == 80) {
            if (!org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST) || !org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK)
                    || org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC) != org.lwjgl.opengl.GL11.GL_LEQUAL
                    || org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST)
                    || org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_STENCIL_TEST)) {
                frames = 0;
                return;
            }
            frames++;
        }
        pos = 0;
        allowance = 3;
        sampling = true;
    }
    private void clearFrom(int first) {
        while (count > first) {
            Slot item = slots[--count];
            item.source = null;
            item.vao = null;
            item.probed = item.offset = item.skipped = 0;
            item.previousVisible = false;
            item.done = false;
            item.waiting = false;
        }
    }
    void release(CommandList list) {
        if (scratch != null) scratch.delete(list);
        for (Slot slot : slots) if (slot != null) {
            if (slot.query != 0) GL15.glDeleteQueries(slot.query);
            slot.kept.delete(list);
        }
    }

    // Unsorted vanilla-like solid batches have a shared sequential element buffer
    // with byte offset zero for every command. Never use this for sorted indices.
    private static void append(DirectMultiDrawBatch out, DirectMultiDrawBatch in, int i) {
        long offset = (long)i << 2;
        out.appendDrawCommand(LWJGL.memGetInt(in.pBaseVertex + offset),
                LWJGL.memGetInt(in.pElementCount + offset), 0L);
    }
    private static int length(DirectMultiDrawBatch batch, int command) {
        return LWJGL.memGetInt(batch.pElementCount + 4L * command);
    }

    private static void part(DirectMultiDrawBatch out, DirectMultiDrawBatch src, int i, int offset, int count) {
        if (count == 0) return;
        int base = LWJGL.memGetInt(src.pBaseVertex + 4L * i);
        out.appendDrawCommand(base + (offset / 6) * 4, count, 0L);
    }

    private static final class Slot {
        DirectMultiDrawBatch source;
        GlTessellation vao;
        final DirectMultiDrawBatch kept;
        final int query = GL15.glGenQueries();
        int probed, offset, length, skipped;
        boolean previousVisible;
        boolean waiting, done;
        Slot(int size) { kept = new DirectMultiDrawBatch(size); }
    }
    boolean draw(CommandList list, MultiDrawBatch batch, GlTessellation vao, GlPrimitiveType primitive) {
        if (!sampling || pos == LIMIT) return false;
        if (!(batch instanceof DirectMultiDrawBatch direct) || direct.veloxShortIndices()
                || primitive.getId() != 4 || direct.size() > 2048 || direct.size() == 0) {
            clearFrom(pos);
            sampling = false;
            return false;
        }

        int at = pos++;
        Slot slot = slots[at];
        if (at == count || slot.source != direct || slot.vao != vao) {
            clearFrom(at);
            if (slot == null) slots[at] = slot = new Slot(4096);
            slot.kept.clear();
            slot.source = direct;
            slot.vao = vao;
            count++;
        }
        if (slot.query == 0 || slot.kept.size() >= 4096) return false;
        if (slot.done) {
            if (!slot.kept.isEmpty()) slot.kept.execute(list, vao, primitive);
            return true;
        }
        if (slot.waiting) {
            if (GL15.glGetQueryObjecti(slot.query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return false;
            if (GL15.glGetQueryObjecti(slot.query, GL15.GL_QUERY_RESULT) != 0) {
                // Coalesce adjacent survivors within the same source command only.
                if (slot.previousVisible && slot.offset > 0) {
                    slot.kept.mergeIntoLastCommand(slot.length);
                } else {
                    part(slot.kept, direct, slot.probed, slot.offset, slot.length);
                }
                slot.previousVisible = true;
            } else {
                slot.previousVisible = false;
                slot.skipped += slot.length / 6;
            }
            slot.waiting = false;
            slot.offset += slot.length;
            if (slot.offset == length(direct, slot.probed)) {
                slot.probed++;
                slot.offset = 0;
            }
            if (slot.probed == direct.size()) {
                slot.done = true;
                if (!announced && slot.skipped > 0) {
                    announced = true;
                    System.out.println("Velox stable solids: first reduced batch, hidden quads=" + slot.skipped);
                }
                return false;
            }
        }

        if (slot.kept.size() >= 4096 || allowance == 0 || GL15.glGetQueryi(TARGET, GL15.GL_CURRENT_QUERY) != 0) return false;
        allowance--;
        if (scratch == null) scratch = new DirectMultiDrawBatch(2048);
        int i = slot.probed;
        int count = length(direct, i);
        if (count <= 0 || count % 6 != 0) { clearFrom(at); sampling = false; return false; }
        slot.length = Math.min(count - slot.offset, GROUP);
        scratch.clear();
        for (int j=0; j<i; j++) append(scratch, direct, j);
        part(scratch, direct, i, 0, slot.offset);
        if (!scratch.isEmpty()) scratch.execute(list, vao, primitive);
        scratch.clear();
        part(scratch, direct, i, slot.offset, slot.length);
        GL15.glBeginQuery(TARGET, slot.query);
        try {
            scratch.execute(list, vao, primitive);
        } finally {
            GL15.glEndQuery(TARGET);
        }
        slot.waiting = true;
        scratch.clear();
        int end = slot.offset + slot.length;
        part(scratch, direct, i, end, count - end);
        for (int j=i+1; j<direct.size(); j++) append(scratch, direct, j);
        if (!scratch.isEmpty()) scratch.execute(list, vao, primitive);
        return true;
    }
}
