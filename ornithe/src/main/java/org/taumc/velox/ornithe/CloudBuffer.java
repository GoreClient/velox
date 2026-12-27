package org.taumc.velox.ornithe;

//? if >=1.7 {
/*import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

// Velox: keeps the recorded fancy clouds in graphics memory. They were copied to the driver twice on every frame.
// Vertex layout of both versions: position 0, texture 12, colour 20, normal 24. -Dvelox.cloudBuffer=false turns it off.
final class CloudBuffer {
    private static final boolean ENABLED = !"false".equals(System.getProperty("velox.cloudBuffer"));
    private static int buffer;
    private static int[] loaded;

    private CloudBuffer() {}

    static boolean draw(int[] data, int words) {
        if (!ENABLED || data == null) return false;
        if (buffer == 0) buffer = GL15.glGenBuffers();
        if (buffer == 0) return false;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        if (loaded != data) {
            ByteBuffer bytes = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder());
            bytes.asIntBuffer().put(data);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, bytes, GL15.GL_STATIC_DRAW);
            loaded = data;
        }
        int stride = words * 4;
        GL11.glVertexPointer(3, GL11.GL_FLOAT, stride, 0L);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, 12L);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, stride, 20L);
        GL11.glNormalPointer(GL11.GL_BYTE, stride, 24L);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
        GL11.glDrawArrays(GL11.GL_QUADS, 0, data.length / words);
        GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        return true;
    }
}
*///?} else {
final class CloudBuffer {}
//?}
