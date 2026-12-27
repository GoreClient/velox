package org.taumc.velox.ornithe;

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.taumc.velox.fullscreen.CloudMesh;
import org.taumc.velox.fullscreen.VeloxVignette;

// Velox hybrid. Extends Gore's retained fast-cloud grid idea to the 1.8.9 fancy path.
// Record one complete pass from the live builder. Keep the original normals, UVs, tint,
// face order and both masks. The fractional camera/wind motion is a rigid translation.
public final class FancyCloudBatch {
    private static final int TILES = 64;
    private static final int WORDS = 7;
    private final int[] scratch = new int[TILES * 34 * 4 * WORDS];
    private final Tessellator replay = new Tessellator(scratch.length + 64);
    private int[] packed;
    private int tiles, used, made;
    private float anchorX, anchorZ, height, u, v, red, green, blue;
    private boolean recording, announced, plain;

    public boolean prepare(int eye, float y, float phaseU, float phaseV, float x, float z,
                           float r, float g, float b) {
        recording = false;
        if (made != VeloxVignette.generation()) packed = null;
        if (eye < 0 || eye > 2 || !Float.isFinite(y) || !Float.isFinite(x) || !Float.isFinite(z) || !Float.isFinite(r + g + b)
                || DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL.getIntSize() != WORDS) return false;
        if (packed != null && u == phaseU && v == phaseV && sameFaces(height, y) && red == r && green == g && blue == b) {
            GlStateManager.pushMatrix();
            try {
                GlStateManager.translatef(anchorX - x, y - height, anchorZ - z);
                GlStateManager.colorMask(false, false, false, false);
                draw();
                GlStateManager.colorMask(eye != 0, eye != 1, eye != 1, true);
                draw();
            } finally {
                GlStateManager.popMatrix();
                GlStateManager.color4f(1, 1, 1, 1);
                GlStateManager.disableBlend();
                GlStateManager.enableCull();
            }
            if (!announced) {
                System.out.println("Velox hybrid: replaying both fancy cloud passes, vertices=" + packed.length / WORDS);
                announced = true;
            }
            return true;
        }
        if (packed != null && plain && u == phaseU && v == phaseV && sameFaces(height, y)) {
            // Dusk and dawn: the same clouds in another colour, every frame.
            packed = CloudMesh.recolour(packed, WORDS, r, g, b);
            red = r;
            green = g;
            blue = b;
            return prepare(eye, y, phaseU, phaseV, x, z, r, g, b);
        }
        packed = null;
        height = y;
        u = phaseU;
        v = phaseV;
        anchorX = x;
        anchorZ = z;
        red = r;
        green = g;
        blue = b;
        tiles = used = 0;
        made = VeloxVignette.generation();
        recording = true;
        return false;
    }

    public void append(BufferBuilder source) {
        if (!recording) return;
        int count = source.getVertexCount();
        ByteBuffer data = source.getBuffer();
        if (source.getFormat() != DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL
                || count < 0 || (count & 3) != 0 || count > 34 * 4 || count * WORDS * 4 > data.capacity()) {
            recording = false;
            return;
        }
        int size = count * WORDS;
        data.duplicate().clear().order(data.order()).asIntBuffer().get(scratch, used, size);
        used += size;
        if (++tiles == TILES) {
            recording = false;
            if (used > 0) packed = reduced();
        }
    }

    private int[] reduced() {
        int[] whole = Arrays.copyOf(scratch, used);
        boolean[] cells = CloudCells.get();
        int[] less = cells == null ? null : CloudMesh.reduce(whole, WORDS, cells, height > -5f && height <= 5f);
        if (less == null || less.length == 0) less = whole;
        plain = CloudMesh.coloured(less, WORDS, red, green, blue);
        return less;
    }

    // The game leaves out the bottom faces from y = -5 down and the top faces above y = 5. Between those limits a
    // jump or a fall only moves the clouds, so the recorded ones stay valid.
    private static boolean sameFaces(float a, float b) {
        return a > -5f == b > -5f && a <= 5f == b <= 5f;
    }

    private void draw() {
        if (CloudBuffer.draw(packed, WORDS)) {
            GlStateManager.clearColor();
            return;
        }
        BufferBuilder target = replay.getBuilder();
        target.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        target.vertices(packed);
        replay.end();
    }
}
*///?} else if >=1.7 {
/*import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.client.render.vertex.TesselatorState;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.impl.extensions.TessellatorExtension;
import java.util.Arrays;
import org.taumc.velox.fullscreen.CloudMesh;
import org.taumc.velox.fullscreen.VeloxVignette;

// 1.7.10 version of the retained fancy clouds: same recording and replay rules as 1.8.9, on that version's Tessellator
// (8 ints a vertex: position, texture, colour, normal, brightness) and plain GL calls.
public final class FancyCloudBatch {
    private static final int TILES = 64;
    private static final int WORDS = 8;
    private final int[] scratch = new int[TILES * 34 * 4 * WORDS];
    private TesselatorState packed;
    private int[] kept;
    private int tiles, used, made;
    private float anchorX, anchorZ, height, u, v, red, green, blue;
    private boolean recording, announced, plain;

    public boolean prepare(float y, float phaseU, float phaseV, float x, float z, float r, float g, float b) {
        recording = false;
        if (made != VeloxVignette.generation()) packed = null;
        if (!Float.isFinite(y) || !Float.isFinite(x) || !Float.isFinite(z) || !Float.isFinite(r + g + b)) return false;
        if (packed != null && u == phaseU && v == phaseV && sameFaces(height, y) && red == r && green == g && blue == b) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslatef(anchorX - x, y - height, anchorZ - z);
                GL11.glColorMask(false, false, false, false);
                draw();
                GL11.glColorMask(true, true, true, true);
                draw();
            } finally {
                GL11.glPopMatrix();
                GL11.glColor4f(1, 1, 1, 1);
                GL11.glDisable(GL11.GL_BLEND);
                GL11.glEnable(GL11.GL_CULL_FACE);
            }
            if (!announced) {
                System.out.println("Velox hybrid: replaying both fancy cloud passes, vertices=" + packed.getVertexCount());
                announced = true;
            }
            return true;
        }
        if (packed != null && plain && u == phaseU && v == phaseV && sameFaces(height, y)) {
            // Dusk and dawn: the same clouds in another colour, every frame.
            keep(CloudMesh.recolour(kept, WORDS, r, g, b));
            red = r;
            green = g;
            blue = b;
            return prepare(y, phaseU, phaseV, x, z, r, g, b);
        }
        packed = null;
        height = y;
        u = phaseU;
        v = phaseV;
        anchorX = x;
        anchorZ = z;
        red = r;
        green = g;
        blue = b;
        tiles = used = 0;
        made = VeloxVignette.generation();
        recording = true;
        return false;
    }

    public void append(Tessellator source) {
        if (!recording) return;
        TessellatorExtension raw = (TessellatorExtension) source;
        int count = raw.celeritas$getVertexCount();
        if (count < 0 || (count & 3) != 0 || count > 34 * 4) {
            recording = false;
            return;
        }
        System.arraycopy(raw.celeritas$getRawBuffer(), 0, scratch, used, count * WORDS);
        used += count * WORDS;
        if (++tiles == TILES) {
            recording = false;
            if (used > 0) keep(reduced());
        }
    }

    private void keep(int[] data) {
        kept = data;
        packed = new TesselatorState(data, data.length, data.length / WORDS, true, false, true, true);
    }

    private int[] reduced() {
        int[] whole = Arrays.copyOf(scratch, used);
        boolean[] cells = CloudCells.get();
        int[] less = cells == null ? null : CloudMesh.reduce(whole, WORDS, cells, height > -5f && height <= 5f);
        if (less == null || less.length == 0) less = whole;
        plain = CloudMesh.coloured(less, WORDS, red, green, blue);
        return less;
    }

    // The game leaves out the bottom faces from y = -5 down and the top faces above y = 5. Between those limits a
    // jump or a fall only moves the clouds, so the recorded ones stay valid.
    private static boolean sameFaces(float a, float b) {
        return a > -5f == b > -5f && a <= 5f == b <= 5f;
    }

    private void draw() {
        if (CloudBuffer.draw(kept, WORDS)) return;
        Tessellator target = Tessellator.INSTANCE;
        target.begin();
        target.setState(packed);
        target.end();
    }
}
*///?} else {
public final class FancyCloudBatch {}
//?}
