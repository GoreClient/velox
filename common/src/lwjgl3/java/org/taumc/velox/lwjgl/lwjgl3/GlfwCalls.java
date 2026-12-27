package org.taumc.velox.lwjgl.lwjgl3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * The few GLFW calls Velox makes (raw mouse motion, swap interval, the swap_control_tear check), found by reflection
 * so Velox needs no compile-time dependency on lwjgl-glfw: on 1.8.9 the GLFW binding comes with Pylon, which bundles
 * LWJGL 3. The window is the one whose context is current on the calling thread ({@code glfwGetCurrentContext}), so
 * no window handle has to be fished out of Pylon's {@code Display}. Render thread only (it is also the main thread in
 * 1.8.9, as GLFW requires for input modes). Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
final class GlfwCalls {
    private static final int GLFW_RAW_MOUSE_MOTION = 0x00033005;
    private static final int GLFW_CONTEXT_NO_ERROR = 0x0002200A;
    private static final int GLFW_TRUE = 1;
    private static final int GLFW_FALSE = 0;

    private static boolean loaded;
    private static MethodHandle getCurrentContext;
    private static MethodHandle rawMouseMotionSupported;
    private static MethodHandle setInputMode;
    private static MethodHandle extensionSupported;
    private static MethodHandle swapInterval;
    private static MethodHandle windowHint;
    private static MethodHandle sdlHint;
    private static int sdlNoError;

    private GlfwCalls() {
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }

        loaded = true;

        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            getCurrentContext = lookup.findStatic(glfw, "glfwGetCurrentContext", MethodType.methodType(long.class));
            setInputMode = lookup.findStatic(glfw, "glfwSetInputMode",
                    MethodType.methodType(void.class, long.class, int.class, int.class));
            swapInterval = lookup.findStatic(glfw, "glfwSwapInterval", MethodType.methodType(void.class, int.class));
            windowHint = lookup.findStatic(glfw, "glfwWindowHint", MethodType.methodType(void.class, int.class, int.class));
            extensionSupported = lookup.findStatic(glfw, "glfwExtensionSupported",
                    MethodType.methodType(boolean.class, CharSequence.class));

            try {
                // GLFW 3.3 / LWJGL 3.2.2+
                rawMouseMotionSupported = lookup.findStatic(glfw, "glfwRawMouseMotionSupported",
                        MethodType.methodType(boolean.class));
            } catch (NoSuchMethodException e) {
                rawMouseMotionSupported = null;
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            getCurrentContext = null;
            // Pylon 0.2.8 creates an SDL3 window. Look up the binding without linking it on GLFW-only clients.
            try {
                Class<?> video = Class.forName("org.lwjgl.sdl.SDLVideo");
                sdlNoError = video.getField("SDL_GL_CONTEXT_NO_ERROR").getInt(null);
                sdlHint = MethodHandles.publicLookup().findStatic(video, "SDL_GL_SetAttribute",
                        MethodType.methodType(boolean.class, int.class, int.class));
            } catch (ReflectiveOperationException | LinkageError ignored) {
                sdlHint = null;
            }
        }
    }

    private static long currentWindow() throws Throwable {
        load();
        return getCurrentContext != null ? (long) getCurrentContext.invokeExact() : 0L;
    }

    /** @return 1 set, 0 unsupported or no GLFW window current, -1 no GLFW binding */
    static int setRawMouseMotion(boolean on) {
        try {
            long window = currentWindow();

            if (getCurrentContext == null) {
                return -1;
            }

            if (window == 0L || rawMouseMotionSupported == null || !(boolean) rawMouseMotionSupported.invokeExact()) {
                return 0;
            }

            setInputMode.invokeExact(window, GLFW_RAW_MOUSE_MOTION, on ? GLFW_TRUE : GLFW_FALSE);
            return 1;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    static boolean hasSwapControlTear() {
        try {
            if (currentWindow() == 0L) {
                return false;
            }

            return (boolean) extensionSupported.invokeExact((CharSequence) "WGL_EXT_swap_control_tear")
                    || (boolean) extensionSupported.invokeExact((CharSequence) "GLX_EXT_swap_control_tear");
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    static boolean swapInterval(int interval) {
        try {
            if (currentWindow() == 0L) {
                return false;
            }

            swapInterval.invokeExact(interval);
            return true;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** @return 1 set, -1 no GLFW binding. Before window creation, so no current context is needed. */
    static int hintNoError(boolean on) {
        load();
        try {
            if (sdlHint != null) {
                // Pylon normally starts SDL video inside Display.create, which is too late for this hint.
                if (on) {
                    try {
                        Class<?> display = Class.forName("pl.tomgirl.pylon.window.DisplaySdl");
                        Object window = display.getMethod("instance").invoke(null);
                        display.getMethod("initializeVideo").invoke(window);
                    } catch (ClassNotFoundException ignored) {
                        // Other SDL hosts manage their own lifecycle.
                    }
                }
                return (boolean) sdlHint.invokeExact(sdlNoError, on ? 1 : 0) ? 1 : 0;
            }
            if (getCurrentContext == null) {
                return -1;
            }
            windowHint.invokeExact(GLFW_CONTEXT_NO_ERROR, on ? GLFW_TRUE : GLFW_FALSE);
            return 1;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
