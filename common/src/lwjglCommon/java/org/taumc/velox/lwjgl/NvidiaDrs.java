package org.taumc.velox.lwjgl;

/**
 * A session with NVIDIA's driver settings database (NVAPI "DRS": the profiles NVIDIA Control Panel edits), for
 * Velox's opt-in driver profile ({@code -Dvelox.nvapiProfile}, round 3 item 8). Only the calls that feature needs.
 * Every method throws {@link Failure} with the NVAPI status when a call fails. Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-18.
 */
public interface NvidiaDrs extends AutoCloseable {
    /** NVAPI status codes Velox reacts to (nvapi_lite_common.h). */
    int OK = 0;
    int SETTING_NOT_FOUND = -160;
    int PROFILE_NOT_FOUND = -163;
    int EXECUTABLE_NOT_FOUND = -166;
    int INVALID_USER_PRIVILEGE = -137;

    /** A profile handle, or 0 when there is no profile of that name. */
    long findProfile(String name);

    /** The handle of the profile that holds {@code exeName} (a file name such as javaw.exe), or 0. */
    long findApplicationProfile(String exeName);

    String profileName(long profile);

    long createProfile(String name);

    void addApplication(long profile, String exeName, String friendlyName);

    /**
     * A DWORD setting as the profile sees it.
     *
     * @return null when the profile has no value for it (neither its own nor a predefined one)
     */
    Dword getDword(long profile, int settingId);

    void setDword(long profile, int settingId, int value);

    /** Removes a user value from a profile, so the predefined one (if any) applies again. */
    void deleteSetting(long profile, int settingId);

    void deleteProfile(long profile);

    /** Writes the changes to the driver; nothing is changed before this. */
    void save();

    @Override
    void close();

    /** @param userSet the value was set by a user (not predefined by NVIDIA) */
    record Dword(int value, boolean userSet) {
    }

    final class Failure extends RuntimeException {
        private final int status;

        public Failure(String call, int status) {
            super(call + " failed with NVAPI status " + status);
            this.status = status;
        }

        public int status() {
            return this.status;
        }
    }
}
