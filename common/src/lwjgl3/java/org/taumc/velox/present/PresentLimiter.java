package org.taumc.velox.present;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;

/**
 * Shows at most {@code -Dvelox.presentCap} frames a second and doesn't make the others pay for being shown.
 *
 * <p>On a full-screen window every swap leaves the GPU idle until the display has switched buffers (about 115 us on a
 * GTX 1060) and costs about as much CPU time. With frames drawn far faster than the monitor refreshes, most of them are
 * replaced within the same refresh anyway. Here the game draws into a texture. When a swap is due, the frame that was
 * just finished is copied to the window pixel for pixel and swapped; in between, frames are only submitted.</p>
 *
 * <p>The cost: frames between two swaps are never shown, and what is on screen is older by up to one swap interval.
 * Render thread only. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-21.</p>
 */
public final class PresentLimiter {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final int CAP = Integer.getInteger("velox.presentCap", 0);
    private static final long INTERVAL = CAP > 0 ? 1_000_000_000L / CAP : 0;

    private static long pace;
    private static int framebuffer, color, depth, width, height, frame;
    private static long due;
    private static boolean failed;

    private PresentLimiter() {
    }

    /**
     * The end of a frame. True: nothing else to do. False: the caller swaps, then calls {@link #presented}.
     *
     * @param allowed false to go back to (or stay with) drawing into the window
     */
    public static boolean frame(boolean allowed, int w, int h) {
        if (framebuffer == 0) {
            return false;
        }

        if (!allowed || w != width || h != height) {
            stop();
            return false;
        }

        long now = System.nanoTime();

        if (now >= due) {
            due = Math.max(due + INTERVAL, now); // keeps the average rate without catching up in bursts
            copy();
            return false;
        }

        // A swap would have submitted this and kept the game from running far ahead of the GPU. Every other frame is
        // often enough: at most about three are under way.
        if ((++frame & 1) != 0) {
            return true;
        }

        long previous = pace;
        pace = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL11C.glFlush();

        if (previous != 0) {
            GL32C.glClientWaitSync(previous, 0, 1_000_000_000L);
            GL32C.glDeleteSync(previous);
        }

        return true;
    }

    /** After a swap: the next frame goes into the texture again, or for the first time. */
    public static void presented(boolean allowed, int w, int h) {
        if (framebuffer == 0 && allowed && !failed && CAP > 0 && w > 0 && h > 0) {
            start(w, h);
        } else if (framebuffer != 0) {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
        }
    }

    private static void start(int w, int h) {
        if (!GL.getCapabilities().OpenGL32) {
            failed = true;
            return;
        }

        int texture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D), renderbuffer = GL11C.glGetInteger(GL30C.GL_RENDERBUFFER_BINDING);
        width = w;
        height = h;
        color = GL11C.glGenTextures();
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, color);
        GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL11C.GL_RGBA8, w, h, 0, GL11C.GL_RGBA, GL11C.GL_UNSIGNED_BYTE, 0L);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, 0x813D /* GL_TEXTURE_MAX_LEVEL */, 0);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, texture);
        depth = GL30C.glGenRenderbuffers();
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, depth);
        GL30C.glRenderbufferStorage(GL30C.GL_RENDERBUFFER, GL30C.GL_DEPTH24_STENCIL8, w, h);
        GL30C.glBindRenderbuffer(GL30C.GL_RENDERBUFFER, renderbuffer);
        framebuffer = GL30C.glGenFramebuffers();
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
        GL30C.glFramebufferTexture2D(GL30C.GL_FRAMEBUFFER, GL30C.GL_COLOR_ATTACHMENT0, GL11C.GL_TEXTURE_2D, color, 0);
        GL30C.glFramebufferRenderbuffer(GL30C.GL_FRAMEBUFFER, GL30C.GL_DEPTH_STENCIL_ATTACHMENT, GL30C.GL_RENDERBUFFER, depth);

        if (GL30C.glCheckFramebufferStatus(GL30C.GL_FRAMEBUFFER) != GL30C.GL_FRAMEBUFFER_COMPLETE) {
            failed = true;
            delete();
            return;
        }

        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT | GL11C.GL_DEPTH_BUFFER_BIT);
        WindowTarget.framebuffer = framebuffer;
        due = System.nanoTime();
        LOGGER.info("Velox: showing at most {} frames a second ({}x{})", CAP, w, h);
    }

    /** Copies the frame to the window and leaves the window bound. */
    private static void copy() {
        boolean scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);

        if (scissor) {
            GL11C.glDisable(GL11C.GL_SCISSOR_TEST);
        }

        GL30C.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, framebuffer);
        GL30C.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, 0);
        GL30C.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11C.GL_COLOR_BUFFER_BIT, GL11C.GL_NEAREST);
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);

        if (scissor) {
            GL11C.glEnable(GL11C.GL_SCISSOR_TEST);
        }
    }

    /** Back to drawing into the window, with the last frame in it. Does nothing when not in use. */
    public static void stop() {
        if (framebuffer != 0) {
            copy();
            delete();
        }
    }

    private static void delete() {
        WindowTarget.framebuffer = 0;
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);
        GL30C.glDeleteFramebuffers(framebuffer);
        GL30C.glDeleteRenderbuffers(depth);
        GL11C.glDeleteTextures(color);
        framebuffer = depth = color = 0;

        if (pace != 0) {
            GL32C.glDeleteSync(pace);
            pace = 0;
        }
    }
}
