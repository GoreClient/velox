package org.taumc.velox.ornithe.atlas;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the S3TC block atlas (-Dvelox.compressedAtlas).
// After the atlas is stitched, every mip level is read back, compressed to DXT5 on
// the CPU (org.taumc.velox.terrain.atlas.Bc3Encoder) and specified again with glCompressedTexImage2D. Animated
// sprites are then compressed as they update: levels whose rectangle lines up with 4 x 4 blocks directly, other
// levels through a CPU copy of that level. Called by VeloxCompressedAtlasMixin (TextureAtlas) and
// VeloxCompressedAtlasUploadMixin (TextureUtil). Render thread only. Front end: not compiled here; untested on a GPU.

//? if >=1.8 {
/*import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GLContext;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.terrain.atlas.Bc3Encoder;
import org.taumc.velox.terrain.atlas.CompressedAtlasPolicy;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

public final class VeloxCompressedAtlas {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    // Largest mip level (in texels) kept on the CPU for sprites that don't line up with 4 x 4 blocks: 4 MiB.
    private static final int MAX_SHADOW_TEXELS = 1 << 20;

    // A stitch that never reached its end (an exception in vanilla) stops recording after this many uploads.
    private static final int MAX_RECORDED_UPLOADS = 1 << 16;

    private static boolean stitching;
    private static final List<int[]> stitchedRects = new ArrayList<>();
    private static int stitchedLevels;

    private static int compressedTexture = -1;
    private static int atlasWidth, atlasHeight, levelCount;
    private static int[][] shadows;
    private static boolean animating;
    private static boolean disabled, warnedStale, warnedUnsupported;

    private static byte[] scratch = new byte[0];
    private static ByteBuffer scratchBuffer = BufferUtils.createByteBuffer(4096);

    private VeloxCompressedAtlas() {
    }

    // Start of TextureAtlas.loadAndStitch: the atlas is about to be specified again, uncompressed.
    public static void beginStitch() {
        compressedTexture = -1;
        shadows = null;
        animating = false;
        stitchedRects.clear();
        stitchedLevels = 1;
        stitching = VeloxTerrainTuning.COMPRESSED_ATLAS && !disabled;
    }

    // Every TextureUtil.upload(int[][], w, h, x, y, blur, clamp). Returns true when the upload was done here.
    public static boolean onUpload(int[][] data, int width, int height, int x, int y) {
        if (stitching) {
            if (stitchedRects.size() >= MAX_RECORDED_UPLOADS) {
                stitching = false;
                stitchedRects.clear();
            } else {
                stitchedRects.add(new int[] { x, y, width, height });
                stitchedLevels = Math.max(stitchedLevels, data.length);
            }

            return false;
        }

        if (!animating) {
            return false;
        }

        uploadCompressed(data, width, height, x, y);
        return true;
    }

    // End of TextureAtlas.loadAndStitch.
    public static void endStitch(int texture) {
        if (!stitching) {
            return;
        }

        stitching = false;

        try {
            compress(texture);
        } catch (RuntimeException | OutOfMemoryError e) {
            disabled = true;
            LOGGER.warn("Velox: could not compress the block atlas; it stays uncompressed", e);
        } finally {
            stitchedRects.clear();
        }
    }

    // TextureAtlas.bindAndTick: animated sprites upload between these two calls.
    public static void beginAnimations(int texture) {
        animating = compressedTexture != -1 && texture == compressedTexture;
    }

    public static void endAnimations() {
        animating = false;
    }

    private static void compress(int texture) {
        ContextCapabilities caps = GLContext.getCapabilities();

        if (!caps.OpenGL13 || !caps.GL_EXT_texture_compression_s3tc) {
            if (!warnedUnsupported) {
                warnedUnsupported = true;
                LOGGER.info("Velox: compressed atlas needs EXT_texture_compression_s3tc; the block atlas stays uncompressed");
            }

            return;
        }

        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        try {
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            int[] widths = new int[stitchedRects.size()];

            for (int i = 0; i < widths.length; i++) {
                widths[i] = stitchedRects.get(i)[2];
            }

            if (!CompressedAtlasPolicy.shouldCompress(widths, width, height)) {
                LOGGER.info("Velox: block atlas left uncompressed (median sprite under {} texels)", CompressedAtlasPolicy.MIN_SPRITE_SIZE);
                return;
            }

            int levels = stitchedLevels;
            boolean[] needsShadow = new boolean[levels];

            for (int[] rect : stitchedRects) {
                for (int k = 0; k < levels; k++) {
                    if ((rect[2] >> k) > 0 && (rect[3] >> k) > 0 && !CompressedAtlasPolicy.levelAligned(k, rect[0], rect[1], rect[2], rect[3])) {
                        needsShadow[k] = true;
                    }
                }
            }

            while (GL11.glGetError() != GL11.GL_NO_ERROR) {
                // Clear errors left by others, so ours are ours.
            }

            long start = System.nanoTime();
            IntBuffer pixels = BufferUtils.createIntBuffer(width * height);
            byte[][] compressed = new byte[levels][];
            int[][] newShadows = new int[levels][];
            int oldPack = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);

            try {
                for (int k = 0; k < levels; k++) {
                    int lw = CompressedAtlasPolicy.levelSize(width, k), lh = CompressedAtlasPolicy.levelSize(height, k);
                    pixels.clear();
                    GL11.glGetTexImage(GL11.GL_TEXTURE_2D, k, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);

                    if (needsShadow[k] && lw * lh <= MAX_SHADOW_TEXELS) {
                        newShadows[k] = new int[lw * lh];
                        pixels.clear();
                        pixels.get(newShadows[k], 0, lw * lh);
                    }

                    compressed[k] = new byte[Bc3Encoder.compressedSize(lw, lh)];
                    Bc3Encoder.encode(pixels, 0, lw, lw, lh, compressed[k], 0, true);
                }
            } finally {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, oldPack);
            }

            long encoded = System.nanoTime();
            ByteBuffer upload = BufferUtils.createByteBuffer(compressed[0].length);

            for (int k = 0; k < levels; k++) {
                int lw = CompressedAtlasPolicy.levelSize(width, k), lh = CompressedAtlasPolicy.levelSize(height, k);
                upload.clear();
                upload.put(compressed[k]).flip();
                GL13.glCompressedTexImage2D(GL11.GL_TEXTURE_2D, k, Bc3Encoder.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT, lw, lh, 0, upload);
                int error = GL11.glGetError();

                if (error != GL11.GL_NO_ERROR) {
                    restoreUncompressed(compressed, k, width, height);
                    disabled = true;
                    LOGGER.warn("Velox: the driver refused the compressed atlas at level {} (GL error {}); it stays uncompressed", k, error);
                    return;
                }
            }

            atlasWidth = width;
            atlasHeight = height;
            levelCount = levels;
            shadows = newShadows;
            compressedTexture = texture;

            long bytes = 0;

            for (byte[] level : compressed) {
                bytes += level.length;
            }

            LOGGER.info("Velox: block atlas {}x{} ({} levels) compressed to DXT5: {} KiB instead of {} KiB, {} ms to encode, {} ms to upload",
                    width, height, levels, bytes / 1024, bytes * 4 / 1024, (encoded - start) / 1_000_000, (System.nanoTime() - encoded) / 1_000_000);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
    }

    // A failed level leaves the texture with compressed levels below it: put those back as RGBA (decoded from our own
    // data, so slightly lossy) so that every level has the same format again.
    private static void restoreUncompressed(byte[][] compressed, int failedLevel, int width, int height) {
        int oldRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int oldSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int oldSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);

        try {
            for (int k = 0; k < failedLevel; k++) {
                int lw = CompressedAtlasPolicy.levelSize(width, k), lh = CompressedAtlasPolicy.levelSize(height, k);
                int[] argb = Bc3Encoder.decode(compressed[k], lw, lh);
                IntBuffer buffer = BufferUtils.createIntBuffer(argb.length);
                buffer.put(argb).flip();
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, k, GL11.GL_RGBA, lw, lh, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
            }
        } finally {
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, oldRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, oldSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, oldSkipPixels);
        }
    }

    // One animated sprite frame, all its levels, into the bound (compressed) atlas.
    private static void uploadCompressed(int[][] data, int width, int height, int x, int y) {
        for (int k = 0; k < data.length && k < levelCount; k++) {
            int lw = width >> k, lh = height >> k;

            if (lw <= 0 || lh <= 0 || data[k] == null || data[k].length < lw * lh) {
                break;
            }

            int lx = x >> k, ly = y >> k;
            int levelWidth = CompressedAtlasPolicy.levelSize(atlasWidth, k);
            int levelHeight = CompressedAtlasPolicy.levelSize(atlasHeight, k);
            int[] shadow = shadows[k];

            if (shadow != null) {
                for (int row = 0; row < lh; row++) {
                    System.arraycopy(data[k], row * lw, shadow, (ly + row) * levelWidth + lx, lw);
                }

                int[] rect = CompressedAtlasPolicy.blockRect(lx, ly, lw, lh, levelWidth, levelHeight);
                int size = Bc3Encoder.compressedSize(rect[2], rect[3]);
                Bc3Encoder.encode(IntBuffer.wrap(shadow), rect[1] * levelWidth + rect[0], levelWidth, rect[2], rect[3], scratch(size), 0, false);
                subImage(k, rect[0], rect[1], rect[2], rect[3], size);
            } else if (CompressedAtlasPolicy.levelAligned(k, x, y, width, height)) {
                int size = Bc3Encoder.compressedSize(lw, lh);
                Bc3Encoder.encode(IntBuffer.wrap(data[k]), 0, lw, lw, lh, scratch(size), 0, false);
                subImage(k, lx, ly, lw, lh, size);
            } else if (!warnedStale) {
                warnedStale = true;
                LOGGER.warn("Velox: an animated sprite at {},{} ({}x{}) can't update mip level {} of the compressed atlas; that level stays on its first frame", x, y, width, height, k);
            }
        }
    }

    private static byte[] scratch(int size) {
        if (scratch.length < size) {
            scratch = new byte[size];
        }

        return scratch;
    }

    private static void subImage(int level, int x, int y, int width, int height, int size) {
        if (scratchBuffer.capacity() < size) {
            scratchBuffer = BufferUtils.createByteBuffer(Math.max(size, scratchBuffer.capacity() * 2));
        }

        scratchBuffer.clear();
        scratchBuffer.put(scratch, 0, size).flip();
        GL13.glCompressedTexSubImage2D(GL11.GL_TEXTURE_2D, level, x, y, width, height, Bc3Encoder.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT, scratchBuffer);
    }
}
*///?}
