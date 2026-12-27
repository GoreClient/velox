package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Writes Windows' per-app GPU preference for the running Java executable, only after the player agrees on an in-game
 * screen ({@code -Dvelox.gpuPreferenceWriter=true}, round 3 item 7b). The setting is the one Windows Settings > System
 * > Display > Graphics makes: a REG_SZ value under {@code HKCU\Software\Microsoft\DirectX\UserGpuPreferences} named
 * after the .exe's full path, holding {@code GpuPreference=2;} (2 = high performance). Other settings Windows keeps in
 * the same string (such as {@code SwapEffectUpgradeEnable=1;}) are kept. It is written with Windows' own
 * {@code reg.exe}, so no native code is involved; it applies to the next start of that .exe, and to every program that
 * runs the same javaw.exe (the screen says so).
 *
 * <p>The offer is made only when the wrong-GPU check (see {@link WrongGpuCheck}) found the game on a slower GPU while
 * a faster one is listed, at most once per session, never again after "Don't ask again" (a marker file in the game
 * folder's config/velox), and never when the value already asks for high performance.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.</p>
 */
public final class GpuPreference {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    public static final String KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";
    static final String SETTING = "GpuPreference";
    static final int HIGH_PERFORMANCE = 2;
    static final String DECLINED_FILE = "gpu-preference-declined";
    private static final long REG_TIMEOUT_SECONDS = 10;

    /** What the screen shows while and after writing. */
    public enum Status {
        IDLE, WRITING, WRITTEN, FAILED
    }

    private static volatile WrongGpuCheck.@Nullable Result lastCheck;
    private static boolean askedThisSession;
    private static volatile Status status = Status.IDLE;
    private static volatile String statusDetail = "";

    private GpuPreference() {
    }

    public static boolean enabled() {
        return VeloxPlatformTuning.GPU_PREFERENCE_WRITER && HostOs.current() == HostOs.WINDOWS;
    }

    /** From the wrong-GPU check at render-device start. */
    static void noteCheck(WrongGpuCheck.Result result) {
        lastCheck = result;
    }

    // ===================== DECIDING =====================

    /** Whether to show the consent screen now (the front end asks when the title screen opens). */
    public static boolean shouldPrompt(Path gameDir) {
        if (!enabled() || askedThisSession) {
            return false;
        }

        WrongGpuCheck.Result check = lastCheck;
        String exe = currentExecutable();
        return shouldPrompt(true, check != null && check.verdict() == WrongGpuCheck.Verdict.WRONG_GPU,
                Files.exists(declinedMarker(gameDir)), exe != null);
    }

    static boolean shouldPrompt(boolean enabled, boolean wrongGpu, boolean declinedForGood, boolean knowExe) {
        return enabled && wrongGpu && !declinedForGood && knowExe;
    }

    /** The screen was shown: don't show it again this session, whatever the answer. */
    public static void markAsked() {
        askedThisSession = true;
    }

    /** The full path of the running .exe (javaw.exe, or velox-launcher.exe), or null. */
    public static @Nullable String currentExecutable() {
        return ProcessHandle.current().info().command().orElse(null);
    }

    /** The text of the consent screen, one paragraph per entry. */
    public static List<String> promptText() {
        WrongGpuCheck.Result check = lastCheck;
        String exe = currentExecutable();
        List<String> lines = new ArrayList<>();
        lines.add("Minecraft is running on " + name(check != null ? check.current() : null) + ", but "
                + name(check != null ? check.better() : null) + " is also in this PC.");
        lines.add("Velox can set Windows' graphics preference for this Java to \"High performance\" (the same as "
                + "Settings > System > Display > Graphics). This changes a Windows setting: every program that uses "
                + "this Java will start on the faster GPU. It takes effect after you restart the game, and you can "
                + "undo it on that Settings page.");
        lines.add("Java: " + (exe != null ? exe : "unknown"));
        return lines;
    }

    private static String name(WrongGpuCheck.@Nullable Adapter adapter) {
        return adapter != null ? adapter.name() : "another GPU";
    }

    // ===================== ANSWERS =====================

    /** "Not now" (false) or "Don't ask again" (true). */
    public static void decline(Path gameDir, boolean forGood) {
        markAsked();

        if (!forGood) {
            return;
        }

        try {
            Path marker = declinedMarker(gameDir);
            Files.createDirectories(marker.getParent());
            Files.write(marker, "The GPU preference offer was declined; delete this file to be asked again.\n"
                    .getBytes(Charset.forName("UTF-8")));
        } catch (IOException e) {
            LOGGER.warn("Velox: couldn't save the GPU preference answer", e);
        }
    }

    static Path declinedMarker(Path gameDir) {
        return gameDir.resolve("config").resolve("velox").resolve(DECLINED_FILE);
    }

    /**
     * "Set it": writes the preference on a background thread (reg.exe takes a moment); {@link #status()} reports the
     * result. Only ever called from the consent screen's button.
     */
    public static void acceptAndWrite() {
        markAsked();
        String exe = currentExecutable();

        if (exe == null || !enabled()) {
            status = Status.FAILED;
            statusDetail = "this Java's path is unknown";
            return;
        }

        status = Status.WRITING;
        Thread thread = new Thread(() -> write(exe), "Velox GPU preference");
        thread.setDaemon(true);
        thread.start();
    }

    private static void write(String exe) {
        try {
            Run query = run(queryCommand(exe));
            String existing = query.exitCode == 0 ? parseQuery(query.output, exe) : null;
            String value = mergeValue(existing, HIGH_PERFORMANCE);

            if (value.equals(existing)) {
                finish(Status.WRITTEN, "already set to high performance");
                return;
            }

            Run add = run(addCommand(exe, value));

            if (add.exitCode != 0) {
                finish(Status.FAILED, "reg.exe exited with " + add.exitCode);
                return;
            }

            finish(Status.WRITTEN, "set; restart the game to use it");
            LOGGER.info("Velox: wrote Windows GPU preference for {} ({} -> {}) after the player agreed", exe,
                    existing, value);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Velox: writing the GPU preference failed", e);
            finish(Status.FAILED, e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finish(Status.FAILED, "interrupted");
        }
    }

    private static void finish(Status s, String detail) {
        statusDetail = detail;
        status = s;
    }

    public static Status status() {
        return status;
    }

    public static String statusDetail() {
        return statusDetail;
    }

    // ===================== REG.EXE (pure parts unit-tested) =====================

    static List<String> queryCommand(String exe) {
        return List.of("reg", "query", KEY, "/v", exe);
    }

    static List<String> addCommand(String exe, String value) {
        return List.of("reg", "add", KEY, "/v", exe, "/t", "REG_SZ", "/d", value, "/f");
    }

    /**
     * The data of value {@code name} in {@code reg query} output, or null. A line looks like
     * {@code "    C:\Program Files\Java\bin\javaw.exe    REG_SZ    GpuPreference=1;"}; the name may contain spaces.
     */
    static @Nullable String parseQuery(String output, String name) {
        for (String line : output.split("\r?\n")) {
            int type = line.indexOf("    REG_SZ");

            if (type < 0) {
                continue;
            }

            if (!line.substring(0, type).trim().equalsIgnoreCase(name)) {
                continue;
            }

            String rest = line.substring(type + "    REG_SZ".length());
            return rest.startsWith("    ") ? rest.substring(4) : rest.trim();
        }

        return null;
    }

    /** Sets {@code GpuPreference=<pref>;} in a value like {@code "SwapEffectUpgradeEnable=1;GpuPreference=1;"}. */
    static String mergeValue(@Nullable String existing, int preference) {
        Map<String, String> settings = new LinkedHashMap<>();

        if (existing != null) {
            for (String part : existing.split(";")) {
                int eq = part.indexOf('=');

                if (eq > 0) {
                    settings.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
                }
            }
        }

        settings.put(SETTING, Integer.toString(preference));
        StringBuilder sb = new StringBuilder();

        for (Map.Entry<String, String> e : settings.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append(';');
        }

        return sb.toString();
    }

    private record Run(int exitCode, String output) {
    }

    private static Run run(List<String> command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        try (InputStream in = process.getInputStream()) {
            byte[] buf = new byte[4096];
            int n;

            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }

        if (!process.waitFor(REG_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException("reg.exe timed out");
        }

        // reg.exe prints in the console's OEM code page; paths outside ASCII may not compare equal, which only means
        // the existing value isn't merged (GpuPreference is still written).
        return new Run(process.exitValue(), out.toString(Charset.defaultCharset().name()));
    }

    public static void appendDebugLines(List<String> lines) {
        if (enabled() && status != Status.IDLE) {
            lines.add("GPU preference: " + status.name().toLowerCase(Locale.ROOT) + " (" + statusDetail + ")");
        }
    }
}
