package org.taumc.velox.platform;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;
import org.taumc.velox.lwjgl.NvidiaDrs;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Velox's opt-in NVIDIA driver profile ({@code -Dvelox.nvapiProfile=own|shared|remove}, round 3 item 8). It changes
 * NVIDIA driver settings, so it never runs unless that property is set; there is no automatic path to it.
 *
 * <p>What it sets for the running .exe (javaw.exe, or the Velox launcher's .exe): threaded optimisation off (the
 * driver's own setting for what {@link NvidiaThreadedOptimisation} works around at run time), the Optimus GPU choice
 * "high-performance NVIDIA processor" (only matters on hybrid laptops), and with
 * {@code -Dvelox.nvapiPreferMaxPerformance=true} power management "prefer maximum performance". The driver reads
 * profiles when a process starts, so the changes apply from the next start.</p>
 *
 * <p>Where: {@code own} puts the .exe in a profile named {@link #PROFILE_NAME}, created if needed, and refuses if the
 * .exe already belongs to another profile (NVIDIA ships profiles that may already list javaw.exe; changing one changes
 * it for every program in it). {@code shared} changes the settings of that other profile instead (as a user override,
 * which NVIDIA Control Panel's "Restore" undoes). A note of what was changed is kept in config/velox (relative to the
 * game folder), and {@code remove} uses it: it deletes the Velox profile, or removes Velox's overrides from the shared
 * profile. Settings are written only when they differ, and saved once.</p>
 *
 * <p>Runs on its own thread at the first frame (DRS calls take a moment). Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-18.</p>
 */
public final class NvidiaProfile {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    static final String PROFILE_NAME = "Velox (Minecraft)";
    static final String FRIENDLY_NAME = "Minecraft (Velox)";
    static final String NOTE_FILE = "nvapi-profile.txt";

    // NvApiDriverSettings.h (github.com/NVIDIA/nvapi, MIT)
    static final int OGL_THREAD_CONTROL_ID = 0x20C1221E;
    static final int OGL_THREAD_CONTROL_DISABLE = 0x2;
    static final int SHIM_MCCOMPAT_ID = 0x10F9DC80;
    static final int SHIM_MCCOMPAT_ENABLE = 0x1;
    static final int SHIM_RENDERING_MODE_ID = 0x10F9DC81;
    static final int SHIM_RENDERING_MODE_ENABLE = 0x1;
    static final int PREFERRED_PSTATE_ID = 0x1057EB71;
    static final int PREFERRED_PSTATE_PREFER_MAX = 0x1;

    enum Mode {
        OFF, OWN, SHARED, REMOVE;

        static Mode parse(String value) {
            switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "own":
                case "on":
                case "true":
                    return OWN;
                case "shared":
                    return SHARED;
                case "remove":
                    return REMOVE;
                default:
                    return OFF;
            }
        }
    }

    record Setting(int id, int value, String name) {
    }

    /** What a run did, for the log and F3; {@code note} is what to remember for "remove" (null: forget). */
    record Outcome(String summary, boolean saved, @Nullable Note note) {
    }

    /** The profile Velox changed and the settings it set there. */
    record Note(String profile, boolean ownProfile, List<Integer> settingIds) {
        String format() {
            StringBuilder sb = new StringBuilder();
            sb.append("# Written by Velox: what -Dvelox.nvapiProfile changed, for -Dvelox.nvapiProfile=remove.\n");
            sb.append("profile=").append(this.profile).append('\n');
            sb.append("own=").append(this.ownProfile).append('\n');
            sb.append("settings=");

            for (int i = 0; i < this.settingIds.size(); i++) {
                sb.append(i > 0 ? "," : "").append(Integer.toHexString(this.settingIds.get(i)));
            }

            return sb.append('\n').toString();
        }

        static @Nullable Note parse(String text) {
            String profile = null;
            boolean own = false;
            List<Integer> ids = new ArrayList<>();

            for (String line : text.split("\r?\n")) {
                if (line.startsWith("profile=")) {
                    profile = line.substring(8);
                } else if (line.startsWith("own=")) {
                    own = Boolean.parseBoolean(line.substring(4).trim());
                } else if (line.startsWith("settings=")) {
                    for (String id : line.substring(9).split(",")) {
                        if (!id.trim().isEmpty()) {
                            try {
                                ids.add((int) Long.parseLong(id.trim(), 16));
                            } catch (NumberFormatException e) {
                                return null;
                            }
                        }
                    }
                }
            }

            return profile == null || profile.isEmpty() ? null : new Note(profile, own, List.copyOf(ids));
        }
    }

    private static volatile String state;

    private NvidiaProfile() {
    }

    static List<Setting> desiredSettings(boolean preferMaxPerformance) {
        List<Setting> settings = new ArrayList<>();
        settings.add(new Setting(OGL_THREAD_CONTROL_ID, OGL_THREAD_CONTROL_DISABLE, "threaded optimisation off"));
        settings.add(new Setting(SHIM_MCCOMPAT_ID, SHIM_MCCOMPAT_ENABLE, "Optimus: NVIDIA GPU"));
        settings.add(new Setting(SHIM_RENDERING_MODE_ID, SHIM_RENDERING_MODE_ENABLE, "Optimus rendering: NVIDIA GPU"));

        if (preferMaxPerformance) {
            settings.add(new Setting(PREFERRED_PSTATE_ID, PREFERRED_PSTATE_PREFER_MAX, "prefer maximum performance"));
        }

        return settings;
    }

    // ===================== THE DECISIONS (pure, tested with a fake DRS) =====================

    static Outcome apply(NvidiaDrs drs, Mode mode, String exeName, List<Setting> settings) {
        long holder = drs.findApplicationProfile(exeName);
        long profile;
        boolean own;

        if (holder != 0) {
            String holderName = drs.profileName(holder);
            own = PROFILE_NAME.equals(holderName);

            if (!own && mode != Mode.SHARED) {
                return new Outcome(exeName + " already belongs to NVIDIA profile \"" + holderName + "\"; nothing "
                        + "changed (use -Dvelox.nvapiProfile=shared to change that profile for every program in it, "
                        + "or the Velox launcher for a profile of its own)", false, null);
            }

            profile = holder;
        } else {
            own = true;
            profile = drs.findProfile(PROFILE_NAME);

            if (profile == 0) {
                profile = drs.createProfile(PROFILE_NAME);
            }

            drs.addApplication(profile, exeName, FRIENDLY_NAME);
        }

        boolean changed = holder == 0;
        List<String> set = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();

        for (Setting s : settings) {
            NvidiaDrs.Dword current = drs.getDword(profile, s.id());
            ids.add(s.id());

            if (current == null || current.value() != s.value() || !current.userSet()) {
                drs.setDword(profile, s.id(), s.value());
                set.add(s.name());
                changed = true;
            }
        }

        String where = own ? "profile \"" + PROFILE_NAME + "\"" : "shared profile \"" + drs.profileName(profile) + "\"";

        if (!changed) {
            return new Outcome("already set in " + where, false, new Note(own ? PROFILE_NAME : drs.profileName(profile),
                    own, ids));
        }

        drs.save();
        return new Outcome("changed NVIDIA driver settings in " + where + " for " + exeName + ": "
                + (set.isEmpty() ? "added the program" : String.join(", ", set)) + " (applies from the next start)",
                true, new Note(own ? PROFILE_NAME : drs.profileName(profile), own, ids));
    }

    static Outcome remove(NvidiaDrs drs, @Nullable Note note) {
        long profile;

        if (note == null) {
            profile = drs.findProfile(PROFILE_NAME);

            if (profile == 0) {
                return new Outcome("nothing to remove", false, null);
            }

            drs.deleteProfile(profile);
            drs.save();
            return new Outcome("deleted NVIDIA profile \"" + PROFILE_NAME + "\"", true, null);
        }

        profile = drs.findProfile(note.profile());

        if (profile == 0) {
            return new Outcome("NVIDIA profile \"" + note.profile() + "\" is gone; nothing to remove", false, null);
        }

        if (note.ownProfile()) {
            drs.deleteProfile(profile);
            drs.save();
            return new Outcome("deleted NVIDIA profile \"" + note.profile() + "\"", true, null);
        }

        for (int id : note.settingIds()) {
            drs.deleteSetting(profile, id);
        }

        drs.save();
        return new Outcome("removed Velox's overrides from NVIDIA profile \"" + note.profile() + "\"", true, null);
    }

    // ===================== RUNNING IT =====================

    /** From the first frame. Does nothing unless {@code -Dvelox.nvapiProfile} asks for it. */
    public static void startIfRequested() {
        Mode mode = Mode.parse(VeloxPlatformTuning.NVAPI_PROFILE);

        if (mode == Mode.OFF || HostOs.current() != HostOs.WINDOWS) {
            return;
        }

        String exe = ProcessHandle.current().info().command().orElse(null);

        if (exe == null) {
            state = "this process's .exe is unknown";
            return;
        }

        String exeName = Paths.get(exe).getFileName().toString();
        Thread thread = new Thread(() -> run(mode, exeName), "Velox NVIDIA profile");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(Mode mode, String exeName) {
        Path notePath = Paths.get("config", "velox", NOTE_FILE);

        try (NvidiaDrs drs = VeloxNatives.INSTANCE.openNvidiaDrs()) {
            if (drs == null) {
                state = "no NVIDIA driver settings here";
                LOGGER.info("Velox: -Dvelox.nvapiProfile: {}", state);
                return;
            }

            Outcome outcome;

            if (mode == Mode.REMOVE) {
                outcome = remove(drs, readNote(notePath));
                Files.deleteIfExists(notePath);
            } else {
                outcome = apply(drs, mode, exeName,
                        desiredSettings(VeloxPlatformTuning.NVAPI_PREFER_MAX_PERFORMANCE));

                if (outcome.note() != null) {
                    Files.createDirectories(notePath.getParent());
                    Files.write(notePath, outcome.note().format().getBytes(StandardCharsets.UTF_8));
                }
            }

            state = outcome.summary();
            LOGGER.info("Velox: -Dvelox.nvapiProfile={}: {}", mode.name().toLowerCase(Locale.ROOT), state);
        } catch (NvidiaDrs.Failure e) {
            state = e.status() == NvidiaDrs.INVALID_USER_PRIVILEGE ? "NVIDIA refused (needs administrator rights)"
                    : "failed (" + e.getMessage() + ")";
            LOGGER.warn("Velox: NVIDIA profile {}", state);
        } catch (IOException | RuntimeException | LinkageError e) {
            state = "failed (" + e.getClass().getSimpleName() + ")";
            LOGGER.warn("Velox: NVIDIA profile failed", e);
        }
    }

    private static @Nullable Note readNote(Path path) throws IOException {
        return Files.exists(path) ? Note.parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8)) : null;
    }

    public static void appendDebugLines(List<String> lines) {
        String s = state;

        if (s != null) {
            lines.add("NVIDIA profile: " + (s.length() > 90 ? s.substring(0, 90) + "..." : s));
        }
    }
}
