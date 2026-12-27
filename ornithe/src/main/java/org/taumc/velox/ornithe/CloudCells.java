package org.taumc.velox.ornithe;

//? if >=1.7 {
/*import java.nio.ByteBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.taumc.velox.fullscreen.CloudMesh;
import org.taumc.velox.fullscreen.VeloxVignette;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-25: which cells of the bound clouds texture are filled. Read once per
// texture and resource reload. Null for a texture of another size or a smooth one, whose clouds are drawn as the game
// made them. -Dvelox.cloudMesh=false turns it off. Render thread only.
final class CloudCells {
    private static final boolean ENABLED = !"false".equals(System.getProperty("velox.cloudMesh"));
    private static int texture = -1, generation;
    private static boolean[] cells;

    private CloudCells() {}

    static boolean[] get() {
        if (!ENABLED) return null;
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (bound != texture || generation != VeloxVignette.generation()) {
            texture = bound;
            generation = VeloxVignette.generation();
            cells = read();
        }
        return cells;
    }

    private static boolean[] read() {
        int size = CloudMesh.SIZE;
        if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != size
                || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != size
                || GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER) != GL11.GL_NEAREST
                || GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER) != GL11.GL_NEAREST) return null;
        ByteBuffer pixels = BufferUtils.createByteBuffer(size * size * 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        byte[] rgba = new byte[size * size * 4];
        pixels.get(rgba);
        return CloudMesh.filled(rgba);
    }
}
*///?} else {
final class CloudCells {}
//?}
