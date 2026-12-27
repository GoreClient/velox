package gg.gore.vulkan;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.PixelFormat;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.FunctionProvider;
import org.lwjgl.system.MemoryUtil;
import pl.tomgirl.pylon.window.DisplaySdl;
import pl.tomgirl.pylon.window.GlSurface;
import pl.tomgirl.pylon.window.GpuSurface;
import pl.tomgirl.pylon.window.MainThread;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.lwjgl.sdl.SDLError.SDL_GetError;
import static org.lwjgl.sdl.SDLProperties.*;
import static org.lwjgl.sdl.SDLVideo.*;

/** Puts gore_vk.dll where the graphics driver's OpenGL would be. Off unless -Dgore.vulkan=true. */
public final class Engine implements PreLaunchEntrypoint, GpuSurface {
    /** 0 when this PC can run the engine. Needs no window. */
    static native int check();
    static native int start(long window, long cacheFile, boolean validation);
    /** Text for the last answer of check, start or swap that was not 0. */
    static native long problem();
    static native long address(long name);
    /** Not 0: the graphics card is lost or out of memory, nothing can be drawn any more. */
    static native int swap();
    static native void vsync(boolean on);
    static native void stop();

    private long window;
    private GLCapabilities capabilities;
    private boolean started;
    /** The client switches this off by name on the OpenGL surface; there is nothing to do here. */
    @SuppressWarnings("unused") private boolean forceOpaqueAlpha;

    private static final Logger LOG = LogManager.getLogger("Gore Vulkan");

    @Override
    public void onPreLaunch() {
        if (!Boolean.getBoolean("gore.vulkan")) return;
        try {
            load();
            int r = check();
            if (r != 0) {
                useOpenGl(r, reason());
                return;
            }
        } catch (Exception | LinkageError e) {
            useOpenGl(-1, e.toString());
            return;
        }
        DisplaySdl.instance().setSurface(this);
    }

    /** After so many pictures the start has gone well. */
    private static final int RUNNING = 300;
    private int frames;

    /** The renderer and the client ask for the property later, so from here on the whole game takes OpenGL. */
    private static void useOpenGl(int code, String why) {
        System.setProperty("gore.vulkan", "false");
        System.setProperty("gore.vulkan.failed", why); // for the button in the video settings
        LOG.error("VULKAN IS NOT USED, the game runs on OpenGL instead. Reason {}: {}", code, why);
    }

    private static String reason() {
        long text = problem();
        return text == 0 ? "unknown" : MemoryUtil.memUTF8(text);
    }

    private static void load() {
        String given = System.getProperty("gore.vulkan.library");
        if (given != null) {
            System.load(given);
            return;
        }
        try {
            byte[] engine = packed("gore_vk.dll");
            // One folder per build of the library, used again at the next start. The engine looks for the compiler beside itself.
            CRC32 crc = new CRC32();
            crc.update(engine);
            Path folder = Path.of(System.getProperty("java.io.tmpdir"), "gore-vulkan-" + engine.length + "-" + Long.toHexString(crc.getValue()));
            unpack(folder.resolve("shaderc.dll"), packed("shaderc.dll"));
            Path file = folder.resolve("gore_vk.dll");
            unpack(file, engine);
            System.load(file.toString());
        } catch (IOException e) {
            throw new IllegalStateException("The Vulkan engine could not be unpacked: " + e, e);
        }
    }

    private static byte[] packed(String name) throws IOException {
        try (InputStream in = Engine.class.getResourceAsStream("/natives/" + name)) {
            if (in == null) throw new IOException(name + " is not in the jar");
            return in.readAllBytes();
        }
    }

    /** What is there already is compared byte by byte: a file somebody else has put there is not loaded. */
    private static void unpack(Path file, byte[] data) throws IOException {
        if (Files.exists(file) && Arrays.equals(Files.readAllBytes(file), data)) return;
        Files.createDirectories(file.getParent());
        Path part = Files.createTempFile(file.getParent(), "gore", ".part");
        Files.write(part, data);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public long createWindow(String title, int width, int height, boolean resizable) {
        MainThread.run(() -> {
            int p = SDL_CreateProperties();
            try {
                SDL_SetNumberProperty(p, SDL_PROP_WINDOW_CREATE_X_NUMBER, SDL_WINDOWPOS_CENTERED);
                SDL_SetNumberProperty(p, SDL_PROP_WINDOW_CREATE_Y_NUMBER, SDL_WINDOWPOS_CENTERED);
                SDL_SetNumberProperty(p, SDL_PROP_WINDOW_CREATE_WIDTH_NUMBER, width);
                SDL_SetNumberProperty(p, SDL_PROP_WINDOW_CREATE_HEIGHT_NUMBER, height);
                SDL_SetStringProperty(p, SDL_PROP_WINDOW_CREATE_TITLE_STRING, title);
                SDL_SetBooleanProperty(p, SDL_PROP_WINDOW_CREATE_HIDDEN_BOOLEAN, true);
                SDL_SetBooleanProperty(p, SDL_PROP_WINDOW_CREATE_RESIZABLE_BOOLEAN, resizable);
                SDL_SetBooleanProperty(p, SDL_PROP_WINDOW_CREATE_HIGH_PIXEL_DENSITY_BOOLEAN, DisplaySdl.instance().isHighPixelDensity());
                window = SDL_CreateWindowWithProperties(p);
            } finally {
                SDL_DestroyProperties(p);
            }
        });
        if (window == 0) throw new IllegalStateException("No window: " + SDL_GetError());
        long handle = SDL_GetPointerProperty(SDL_GetWindowProperties(window), SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
        int r;
        Path pipelines = Path.of(System.getProperty("gore.vulkan.cache", "gore-vulkan-pipelines.bin")).toAbsolutePath();
        boolean sure = StartGuard.enter(pipelines);
        System.setProperty("gore.vulkan.guard", String.valueOf(StartGuard.file()));
        if (!sure) {
            useOpenGl(-2, "the last two starts with Vulkan ended before the game was running. Vulkan is tried again after a day, or when it is chosen again in the video settings");
            destroy();
            return openGlWindow(title, width, height, resizable);
        }
        ByteBuffer cache = MemoryUtil.memUTF8(pipelines.toString());
        try {
            r = start(handle, MemoryUtil.memAddress(cache), Boolean.getBoolean("gore.vulkan.validation"));
        } finally {
            MemoryUtil.memFree(cache);
        }
        if (r != 0) {
            StartGuard.done();
            useOpenGl(r, reason());
            destroy();
            return openGlWindow(title, width, height, resizable);
        }
        started = true;
        Configuration.OPENGL_EXPLICIT_INIT.set(true);
        GL.create((FunctionProvider) name -> address(MemoryUtil.memAddress(name)));
        capabilities = GL.createCapabilities(MemoryUtil::memCallocPointer);
        return window;
    }

    /** Pylon keeps calling the surface it has stored, so its own OpenGL surface takes this one's place there. */
    private static long openGlWindow(String title, int width, int height, boolean resizable) {
        GpuSurface gl = new GlSurface(new PixelFormat().withDepthBits(24));
        try {
            Field surface = DisplaySdl.class.getDeclaredField("surface");
            surface.setAccessible(true);
            surface.set(DisplaySdl.instance(), gl);
        } catch (ReflectiveOperationException e) {
            // Pylon forgets the surface after this, and the game tries again a second later: then with OpenGL.
            throw new IllegalStateException("Gore Vulkan could not start", e);
        }
        return gl.createWindow(title, width, height, resizable);
    }

    @Override
    public void makeCurrent() {
        GL.setCapabilities(capabilities);
    }

    @Override
    public void releaseCurrent() {
        GL.setCapabilities(null);
    }

    @Override
    public void swapBuffers() {
        if (swap() != 0) {
            StartGuard.done();
            throw new IllegalStateException("Gore Vulkan stopped: " + reason());
        }
        if (frames < RUNNING && ++frames == RUNNING) StartGuard.done();
    }

    @Override
    public void setVSyncEnabled(boolean enabled) {
        if (started) vsync(enabled);
    }

    @Override
    public void destroy() {
        if (started) {
            stop();
            StartGuard.done();
        }
        started = false;
        if (capabilities != null) {
            MemoryUtil.memFree(capabilities.getAddressBuffer());
            GL.setCapabilities(null);
            capabilities = null;
            GL.destroy();
        }
        if (window != 0) {
            MainThread.run(() -> SDL_DestroyWindow(window));
            window = 0;
        }
    }
}
