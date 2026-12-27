// Modified by Velox (a fork of Celeritas), 2026-12-24: shaded vignette only with OpenGL so far (-Dgore.vulkan=true).
package org.taumc.velox;

/**
 * Switches for Velox's platform work: driver checks, timings, the frame limiter and power policy. Read once from JVM
 * system properties ({@code -Dvelox.<name>=<value>}).
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17. Kept apart from {@link VeloxTuning} so
 * work on different areas doesn't collide.</p>
 */
public final class VeloxPlatformTuning {
    static { VeloxExperimentalProfile.initialize(); }

    private VeloxPlatformTuning() {
    }

    /** Logs the driver profile, tier and known-driver warnings once, and shows them on the F3 screen. */
    /** Shows at most this many frames a second and only submits the others; 0 shows every frame. */
    public static final int PRESENT_CAP = integer("velox.presentCap", 0, 0, 100000);

    public static final boolean DRIVER_HEALTH = flag("velox.driverHealth", true);

    /**
     * On NVIDIA's proprietary driver, enable {@code GL_DEBUG_OUTPUT_SYNCHRONOUS} once at startup so the driver turns
     * off its threaded optimisation (as Celeritas' modern front ends do). On by default.
     */
    public static final boolean NVIDIA_THREADED_OPT_WORKAROUND = flag("velox.nvidiaThreadedOptWorkaround", true);

    /**
     * Per-frame CPU and GPU timings with a GPU/CPU-bound verdict on the F3 screen. Costs a few timestamp queries per
     * frame, so off by default. Dynamic resolution turns it on, since it steers by the verdict.
     */
    public static final boolean TIMINGS = flag("velox.timings", false) || flag("velox.dynamicResolution", false);

    // ===================== FRAME PACING (front end calls VeloxFrameScheduler) =====================

    /** Velox's deadline limiter (park, then a short spin) replaces vanilla's {@code Display.sync}. */
    public static final boolean LIMITER = flag("velox.limiter", true);

    /** The most the limiter busy-waits per frame, in microseconds (0 = sleep only). */
    public static final int LIMITER_MAX_SPIN_MICROS = integer("velox.limiterMaxSpinMicros", 2000, 0, 5000);

    /** Poll the window again after a limiter or fence wait, so the next frame uses input sampled after the wait. */
    public static final boolean POLL_AFTER_WAIT = flag("velox.pollAfterWait", true);

    /** FPS cap with no world loaded or the pause menu open (0 = off). Vanilla's own 30 FPS main-menu cap stays. */
    public static final int MENU_FPS = integer("velox.menuFps", 60, 0, 10000);

    /** FPS cap while another window has focus (0 = off). 60 suits streaming with OBS capturing the window. */
    public static final int UNFOCUSED_FPS = integer("velox.unfocusedFps", 30, 0, 10000);

    /** FPS cap while minimised (0 = off). */
    public static final int MINIMISED_FPS = integer("velox.minimisedFps", 10, 0, 10000);

    /** Skip the world and HUD render while minimised (ticking and networking go on). Off until tested in game. */
    public static final boolean SKIP_RENDER_WHEN_MINIMISED = flag("velox.skipRenderWhenMinimised", false);

    /** On battery, cap at this many times the refresh rate (0 = off). */
    public static final int BATTERY_REFRESH_MULTIPLE = integer("velox.batteryRefreshMultiple", 2, 0, 16);

    /** On battery when the refresh rate is unknown (0 = off). */
    public static final int BATTERY_FPS = integer("velox.batteryFps", 120, 0, 10000);

    /** Always cap at this many times the refresh rate, the plan's optional "esports cap" (0 = off). */
    public static final int REFRESH_MULTIPLE_CAP = integer("velox.refreshMultipleCap", 0, 0, 16);

    /** Frames the CPU may run ahead of the GPU: "off" (driver decides, upstream 1.8.9 behaviour), "auto" or 1-4. */
    public static final String FRAMES_IN_FLIGHT = System.getProperty("velox.framesInFlight", "off");

    // ===================== DIAGNOSTICS =====================

    /** GC pauses on the F3 screen and pauses of 50 ms or more in the log. Off by default. */
    public static final boolean GC_TELEMETRY = flag("velox.gcTelemetry", false);

    // ===================== WINDOWS =====================

    /** Opt the game out of Windows 11's EcoQoS ("efficiency mode"), which lowers clocks or uses efficiency cores. */
    public static final boolean ECO_QOS_OPT_OUT = flag("velox.ecoQosOptOut", true);

    /** {@code timeBeginPeriod(1)} while Velox's limiter is on, so its sleeps wake within about 1 ms. */
    public static final boolean HIGH_RES_TIMER = flag("velox.highResTimer", true);

    /**
     * The limiter sleeps on a high-resolution waitable timer ({@code CreateWaitableTimerExW} with
     * {@code CREATE_WAITABLE_TIMER_HIGH_RESOLUTION}, Windows 10 1803+) instead of {@code parkNanos}, so it wakes closer
     * to the deadline and spins less. Off: untested on Windows (Velox round 3, item 5).
     */
    public static final boolean WAITABLE_TIMER = flag("velox.waitableTimer", false);

    // ===================== WINDOW AND INPUT (GLFW under Pylon) =====================

    /** Unaccelerated mouse motion while the cursor is captured ({@code GLFW_RAW_MOUSE_MOTION}). Off: untested. */
    public static final boolean RAW_MOUSE = flag("velox.rawMouse", false);

    /**
     * With vsync on, a late frame is shown at once (tearing) instead of waiting a whole refresh: swap interval -1
     * where the driver has {@code WGL_EXT_swap_control_tear} / {@code GLX_EXT_swap_control_tear}. Off: untested.
     */
    public static final boolean ADAPTIVE_VSYNC = flag("velox.adaptiveVsync", false);

    /**
     * Ask for a {@code KHR_no_error} context (GLFW_CONTEXT_NO_ERROR): the driver skips error checking, and a GL error
     * becomes undefined behaviour instead. Never on macOS, never with {@code celeritas.enableGLDebug}. Off: untested.
     */
    public static final boolean NO_ERROR_CONTEXT = flag("velox.noErrorContext", false);

    /**
     * Compare the GL renderer with the GPUs Windows lists and warn when a faster one sits idle (hybrid laptops). Off
     * until it has run once on Windows: it calls DXGI through raw COM pointers, and a mistake there would crash.
     */
    public static final boolean WRONG_GPU_CHECK = flag("velox.wrongGpuCheck", false);

    /**
     * When the wrong-GPU check finds the game on the slower GPU, offer (in game, once, with a consent screen) to set
     * Windows' per-app graphics preference for this Java executable to "High performance" (HKCU UserGpuPreferences).
     * Nothing is written without the player pressing the button. Off: untested (round 3, item 7b).
     */
    public static final boolean GPU_PREFERENCE_WRITER = flag("velox.gpuPreferenceWriter", false);

    /**
     * NVIDIA driver profile for the running .exe, through NVAPI. This CHANGES NVIDIA DRIVER SETTINGS (the ones NVIDIA
     * Control Panel shows under Program Settings), so it is never done unless asked: "off" (default); "own" puts this
     * .exe in a "Velox (Minecraft)" profile (refused if the .exe already belongs to another profile); "shared" also
     * changes the settings of the profile the .exe already belongs to (e.g. a predefined one for javaw.exe, which every
     * Java program shares); "remove" undoes what Velox did. Untested (round 3, item 8).
     */
    public static final String NVAPI_PROFILE = System.getProperty("velox.nvapiProfile", "off");

    /** With {@code velox.nvapiProfile}: also set "Power management mode" to "Prefer maximum performance". */
    public static final boolean NVAPI_PREFER_MAX_PERFORMANCE = flag("velox.nvapiPreferMaxPerformance", false);

    // ===================== ROUND 3: PRESENTATION EXPERIMENT (B11) =====================

    /**
     * RESEARCH, off by default, untested: present through a flip-model DXGI swap chain fed by WGL_NV_DX_interop2
     * instead of the GL swap (Windows, LWJGL 3, 64-bit). Aims at lower latency, tearing with vsync off on VRR displays,
     * and independent flip in borderless windows. Expect FPS to DROP: every frame adds a full-screen copy and an
     * interop lock/unlock (Godot's experiment fell from 1846 to 660 FPS). Falls back to the GL swap on any failure.
     */
    public static final boolean DXGI_PRESENT = flag("velox.dxgiPresent", false);

    /** With {@code velox.dxgiPresent}: DXGI's maximum frame latency (1-16); 0 leaves DXGI's default (3). */
    public static final int DXGI_MAX_FRAME_LATENCY = integer("velox.dxgiMaxFrameLatency", 0, 0, 16);

    /** With {@code velox.dxgiPresent} and vsync off: let the present tear (needed for VRR in a window), if supported. */
    public static final boolean DXGI_ALLOW_TEARING = flag("velox.dxgiAllowTearing", true);

    // ===================== ROUND 3: FRAME ARENA + COMMAND RECORDING (cpu-frame #4) =====================

    /**
     * One streaming buffer for non-terrain draws, with a segment per frame in flight, and GL-free draw packets flushed
     * through one state tracker (org.taumc.velox.frame). Off by default and untested on a GPU; nothing uses it until a
     * renderer is ported to it, and nothing is allocated until then.
     */
    public static final boolean FRAME_ARENA = flag("velox.frameArena", false);

    /** {@code auto} (best the context supports), or {@code t1} / {@code t2} / {@code t3} to force a lower tier. */
    public static final String FRAME_ARENA_TIER = System.getProperty("velox.frameArenaTier", "auto");

    /** Starting size of each arena segment in MiB (it doubles after an overflow, up to 64). */
    public static final int FRAME_ARENA_SEGMENT_MIB = integer("velox.frameArenaSegmentMiB", 4, 1, 64);

    // ===================== ROUND 3: STARTUP AND JOIN HITCHES (B9) =====================
    // Velox, 2026-12-17. All off by default: none has run on a GPU.

    /**
     * Compile every terrain program variant (each pass with each fog mode) ahead of first use, a few per frame after
     * the first terrain frame, so going underwater or into lava doesn't stall on a compile mid-game.
     */
    public static final boolean PRECOMPILE_SHADERS = flag("velox.precompileShaders", false);

    /** With precompiling on: let the driver compile on its own threads (KHR/ARB_parallel_shader_compile). */
    public static final boolean PARALLEL_SHADER_COMPILE = flag("velox.parallelShaderCompile", true);

    /**
     * With precompiling on: draw one invisible (zero-area) quad with each precompiled program and its pass state, so a
     * driver that finishes compiling on first draw does it now rather than mid-game.
     */
    public static final boolean SHADER_WARMUP = flag("velox.shaderWarmup", false);

    /** Keep linked terrain programs on disk (GL 4.1 / ARB_get_program_binary), keyed by driver and shader source. */
    public static final boolean PROGRAM_CACHE = flag("velox.programCache", false);

    /** Most disk space for cached program binaries, in MiB (oldest files go first). */
    public static final int PROGRAM_CACHE_MIB = integer("velox.programCacheMiB", 64, 1, 4096);

    /**
     * Keep decoded block-atlas sprites (and their mipmaps) on disk, keyed by a hash of the enabled resource packs, so a
     * restart or resource reload skips PNG decoding and mipmap generation (front end).
     */
    public static final boolean ATLAS_CACHE = flag("velox.atlasCache", false);

    /** Most disk space for the atlas cache, in MiB. */
    public static final int ATLAS_CACHE_MIB = integer("velox.atlasCacheMiB", 256, 1, 8192);

    /** Where Velox keeps its caches, relative to the game directory unless absolute. */
    public static final String CACHE_DIR = System.getProperty("velox.cacheDir", "velox-cache");

    // ===================== ROUND 3: FULL-SCREEN EXTRAS (B5, front end) =====================

    /**
     * Render each frame straight into the window's back buffer instead of Minecraft's main framebuffer, skipping the
     * final full-screen copy, on every frame that doesn't need the framebuffer (a post shader, spectator outlines, a
     * screenshot, a reduced render scale keep it).
     */
    public static final boolean DIRECT_RENDERING = flag("velox.directRendering", false);

    /**
     * Fancy graphics' vignette: skip it when its strength rounds to nothing (daylight), otherwise draw only the parts
     * of the screen where its texture isn't black, instead of a full-screen blend.
     */
    public static final boolean VIGNETTE_RING = flag("velox.vignetteRing", false);

    /**
     * Apply the vignette while the world is drawn (in the terrain shader, and through a small fragment program for
     * everything the game draws with fixed function) instead of blending it over the finished image. Every pixel is
     * then written once instead of being written, read back and written again.
     */
    public static final boolean SHADED_VIGNETTE = VIGNETTE_RING && flag("velox.shadedVignette", false);

    /** Draw the sky after opaque terrain, at the far plane with a depth test, so terrain hides it before shading. */
    public static final boolean SKY_LAST = flag("velox.skyLast", false);

    // ===================== ROUND 3: RENDER SCALE (B10, front end) =====================

    /**
     * Scale of the world's render resolution (0.25-1.0); the HUD, text and menus stay at native resolution. With
     * dynamic resolution on, this is the largest scale it may use. 1.0 with dynamic resolution and HiDPI 1x off = off.
     */
    public static final double RENDER_SCALE = decimal("velox.renderScale", 1.0, 0.25, 1.0);

    /** Lower the world's render scale while the frame is GPU-bound (by the timings' verdict) and raise it after. */
    public static final boolean DYNAMIC_RESOLUTION = flag("velox.dynamicResolution", false);

    /** Smallest scale dynamic resolution may use. */
    public static final double RENDER_SCALE_MIN = decimal("velox.renderScaleMin", 0.5, 0.25, 1.0);

    /** Scale change per dynamic-resolution step. */
    public static final double RENDER_SCALE_STEP = decimal("velox.renderScaleStep", 0.1, 0.02, 0.5);

    /** On a HiDPI window (pixel scale above 1), render the world at the window's logical size (e.g. half on Retina). */
    public static final boolean HIDPI_WORLD_1X = flag("velox.hidpiWorld1x", false);

    /** Upscale filter: {@code nearest}, {@code bilinear}, {@code rcas} (bilinear then RCAS sharpening) or {@code fsr}. */
    public static final String RENDER_SCALE_FILTER = System.getProperty("velox.renderScaleFilter", "bilinear");

    /** RCAS sharpness in stops: 0 is the sharpest, each +1 halves it (AMD's default is 0.2). */
    public static final double RCAS_SHARPNESS = decimal("velox.rcasSharpness", 0.2, 0.0, 4.0);

    static boolean flag(String name, boolean fallback) {
        String value = System.getProperty(name);

        if (value == null) {
            return fallback;
        }

        value = value.trim();

        if (value.equalsIgnoreCase("true") || value.equals("1") || value.equalsIgnoreCase("on")) {
            return true;
        } else if (value.equalsIgnoreCase("false") || value.equals("0") || value.equalsIgnoreCase("off")) {
            return false;
        }

        return fallback;
    }

    static double decimal(String name, double fallback, double min, double max) {
        String value = System.getProperty(name);

        if (value == null) {
            return fallback;
        }

        try {
            double parsed = Double.parseDouble(value.trim());
            return Double.isNaN(parsed) ? fallback : Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static int integer(String name, int fallback, int min, int max) {
        Integer value = Integer.getInteger(name);

        if (value == null) {
            return fallback;
        }

        return Math.max(min, Math.min(max, value));
    }
}
