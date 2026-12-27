package org.taumc.velox.lwjgl.lwjgl3;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.windows.WindowsLibrary;
import org.taumc.velox.lwjgl.NvidiaDrs;

import static org.lwjgl.system.MemoryUtil.*;

/**
 * NVAPI driver-settings calls through {@code nvapi64.dll}'s one export, {@code nvapi_QueryInterface(id)}, and LWJGL's
 * generic {@link JNI} entry points (no native library ships with Velox). Function ids, structure layouts (pack 4) and
 * version numbers ({@code sizeof | version << 16}) are from NVIDIA's public NVAPI headers (github.com/NVIDIA/nvapi,
 * MIT licence): nvapi_interface.h, nvapi.h, nvapi_lite_common.h. 64-bit only: NVAPI functions are {@code __cdecl},
 * which LWJGL's 32-bit entry points (stdcall) don't match. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
final class NvapiDrs implements NvidiaDrs {
    // nvapi_interface.h
    private static final int ID_INITIALIZE = 0x0150E828;
    private static final int ID_DRS_CREATE_SESSION = 0x0694D52E;
    private static final int ID_DRS_DESTROY_SESSION = 0xDAD9CFF8;
    private static final int ID_DRS_LOAD_SETTINGS = 0x375DBD6B;
    private static final int ID_DRS_SAVE_SETTINGS = 0xFCBC7E14;
    private static final int ID_DRS_CREATE_PROFILE = 0xCC176068;
    private static final int ID_DRS_DELETE_PROFILE = 0x17093206;
    private static final int ID_DRS_GET_PROFILE_INFO = 0x61CD6FD6;
    private static final int ID_DRS_FIND_PROFILE_BY_NAME = 0x7E4A9A0B;
    private static final int ID_DRS_CREATE_APPLICATION = 0x4347A9DE;
    private static final int ID_DRS_FIND_APPLICATION_BY_NAME = 0xEEE566B2;
    private static final int ID_DRS_SET_SETTING = 0x577DD202;
    private static final int ID_DRS_GET_SETTING = 0x73BF8338;
    private static final int ID_DRS_DELETE_PROFILE_SETTING = 0xE4A26362;

    // nvapi.h layouts, #pragma pack(4); NvAPI_UnicodeString = NvU16[2048]
    private static final int UNICODE_CHARS = 2048;
    private static final int UNICODE_BYTES = UNICODE_CHARS * 2;
    /** NVDRS_SETTING_V1: version, settingName, settingId, settingType, settingLocation, isCurrentPredefined,
     * isPredefinedValid, then two 4100-byte unions (predefined, current). */
    static final int SETTING_SIZE = 4 + UNICODE_BYTES + 5 * 4 + 2 * (4 + 4096);
    static final int SETTING_VERSION = SETTING_SIZE | (1 << 16);
    private static final int SETTING_ID = 4 + UNICODE_BYTES;
    private static final int SETTING_TYPE = SETTING_ID + 4;
    private static final int SETTING_IS_CURRENT_PREDEFINED = SETTING_ID + 12;
    private static final int SETTING_IS_PREDEFINED_VALID = SETTING_ID + 16;
    private static final int SETTING_PREDEFINED_VALUE = SETTING_ID + 20;
    private static final int SETTING_CURRENT_VALUE = SETTING_PREDEFINED_VALUE + 4 + 4096;
    private static final int DWORD_TYPE = 0; // NVDRS_DWORD_TYPE
    /** NVDRS_APPLICATION_V1: version, isPredefined, appName, userFriendlyName, launcher. */
    static final int APPLICATION_SIZE = 8 + 3 * UNICODE_BYTES;
    static final int APPLICATION_VERSION = APPLICATION_SIZE | (1 << 16);
    /** NVDRS_PROFILE_V1: version, profileName, gpuSupport (bit field, 4 bytes), isPredefined, numOfApps,
     * numOfSettings. */
    static final int PROFILE_SIZE = 4 + UNICODE_BYTES + 4 * 4;
    static final int PROFILE_VERSION = PROFILE_SIZE | (1 << 16);

    private static long queryInterface;
    private static boolean initialized;

    private final long session;
    private boolean closed;

    private NvapiDrs(long session) {
        this.session = session;
    }

    /** @return a session with the settings loaded, or null when there is no NVIDIA driver */
    static synchronized NvidiaDrs open() {
        if (Pointer.POINTER_SIZE != 8) {
            return null;
        }

        if (!initialized) {
            long dll = 0;

            try {
                dll = new WindowsLibrary("nvapi64").getFunctionAddress("nvapi_QueryInterface");
            } catch (RuntimeException | UnsatisfiedLinkError e) {
                return null; // no NVIDIA driver installed
            }

            if (dll == NULL) {
                return null;
            }

            queryInterface = dll;
            check("NvAPI_Initialize", JNI.invokeI(fn(ID_INITIALIZE)));
            initialized = true;
        }

        long session;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            long out = stack.ncalloc(8, 1, 8);
            check("NvAPI_DRS_CreateSession", JNI.invokePI(out, fn(ID_DRS_CREATE_SESSION)));
            session = memGetAddress(out);
        }

        NvapiDrs drs = new NvapiDrs(session);

        try {
            check("NvAPI_DRS_LoadSettings", JNI.invokePI(session, fn(ID_DRS_LOAD_SETTINGS)));
        } catch (RuntimeException e) {
            drs.close();
            throw e;
        }

        return drs;
    }

    private static long fn(int id) {
        long f = JNI.invokeP(id, queryInterface);

        if (f == NULL) {
            throw new Failure("nvapi_QueryInterface(0x" + Integer.toHexString(id) + ")", -3);
        }

        return f;
    }

    private static void check(String call, int status) {
        if (status != OK) {
            throw new Failure(call, status);
        }
    }

    private static void putUnicode(long address, String s) {
        int n = Math.min(s.length(), UNICODE_CHARS - 1);

        for (int i = 0; i < n; i++) {
            memPutShort(address + 2L * i, (short) s.charAt(i));
        }

        memPutShort(address + 2L * n, (short) 0);
    }

    private static String getUnicode(long address) {
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < UNICODE_CHARS; i++) {
            char c = (char) memGetShort(address + 2L * i);

            if (c == 0) {
                break;
            }

            sb.append(c);
        }

        return sb.toString();
    }

    @Override
    public long findProfile(String name) {
        long buf = nmemCalloc(1, UNICODE_BYTES + 8);

        try {
            putUnicode(buf, name);
            int status = JNI.invokePPPI(this.session, buf, buf + UNICODE_BYTES, fn(ID_DRS_FIND_PROFILE_BY_NAME));

            if (status == PROFILE_NOT_FOUND) {
                return 0;
            }

            check("NvAPI_DRS_FindProfileByName", status);
            return memGetAddress(buf + UNICODE_BYTES);
        } finally {
            nmemFree(buf);
        }
    }

    @Override
    public long findApplicationProfile(String exeName) {
        long name = nmemCalloc(1, UNICODE_BYTES + 8);
        long app = nmemCalloc(1, APPLICATION_SIZE);

        try {
            putUnicode(name, exeName);
            memPutInt(app, APPLICATION_VERSION);
            int status = JNI.invokePPPPI(this.session, name, name + UNICODE_BYTES, app,
                    fn(ID_DRS_FIND_APPLICATION_BY_NAME));

            if (status == EXECUTABLE_NOT_FOUND) {
                return 0;
            }

            check("NvAPI_DRS_FindApplicationByName", status);
            return memGetAddress(name + UNICODE_BYTES);
        } finally {
            nmemFree(app);
            nmemFree(name);
        }
    }

    @Override
    public String profileName(long profile) {
        long info = nmemCalloc(1, PROFILE_SIZE);

        try {
            memPutInt(info, PROFILE_VERSION);
            check("NvAPI_DRS_GetProfileInfo", JNI.invokePPPI(this.session, profile, info, fn(ID_DRS_GET_PROFILE_INFO)));
            return getUnicode(info + 4);
        } finally {
            nmemFree(info);
        }
    }

    @Override
    public long createProfile(String name) {
        long info = nmemCalloc(1, PROFILE_SIZE + 8);

        try {
            memPutInt(info, PROFILE_VERSION);
            putUnicode(info + 4, name);
            long out = info + PROFILE_SIZE;
            check("NvAPI_DRS_CreateProfile", JNI.invokePPPI(this.session, info, out, fn(ID_DRS_CREATE_PROFILE)));
            return memGetAddress(out);
        } finally {
            nmemFree(info);
        }
    }

    @Override
    public void addApplication(long profile, String exeName, String friendlyName) {
        long app = nmemCalloc(1, APPLICATION_SIZE);

        try {
            memPutInt(app, APPLICATION_VERSION);
            putUnicode(app + 8, exeName);
            putUnicode(app + 8 + UNICODE_BYTES, friendlyName);
            check("NvAPI_DRS_CreateApplication",
                    JNI.invokePPPI(this.session, profile, app, fn(ID_DRS_CREATE_APPLICATION)));
        } finally {
            nmemFree(app);
        }
    }

    @Override
    public Dword getDword(long profile, int settingId) {
        long s = nmemCalloc(1, SETTING_SIZE);

        try {
            memPutInt(s, SETTING_VERSION);
            int status = JNI.invokePPPI(this.session, profile, settingId, s, fn(ID_DRS_GET_SETTING));

            if (status == SETTING_NOT_FOUND) {
                return null;
            }

            check("NvAPI_DRS_GetSetting", status);

            if (memGetInt(s + SETTING_TYPE) != DWORD_TYPE) {
                return null;
            }

            return new Dword(memGetInt(s + SETTING_CURRENT_VALUE), memGetInt(s + SETTING_IS_CURRENT_PREDEFINED) == 0);
        } finally {
            nmemFree(s);
        }
    }

    @Override
    public void setDword(long profile, int settingId, int value) {
        long s = nmemCalloc(1, SETTING_SIZE);

        try {
            memPutInt(s, SETTING_VERSION);
            memPutInt(s + SETTING_ID, settingId);
            memPutInt(s + SETTING_TYPE, DWORD_TYPE);
            memPutInt(s + SETTING_CURRENT_VALUE, value);
            check("NvAPI_DRS_SetSetting", JNI.invokePPPI(this.session, profile, s, fn(ID_DRS_SET_SETTING)));
        } finally {
            nmemFree(s);
        }
    }

    @Override
    public void deleteSetting(long profile, int settingId) {
        int status = JNI.invokePPI(this.session, profile, settingId, fn(ID_DRS_DELETE_PROFILE_SETTING));

        if (status != SETTING_NOT_FOUND) {
            check("NvAPI_DRS_DeleteProfileSetting", status);
        }
    }

    @Override
    public void deleteProfile(long profile) {
        check("NvAPI_DRS_DeleteProfile", JNI.invokePPI(this.session, profile, fn(ID_DRS_DELETE_PROFILE)));
    }

    @Override
    public void save() {
        check("NvAPI_DRS_SaveSettings", JNI.invokePI(this.session, fn(ID_DRS_SAVE_SETTINGS)));
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            JNI.invokePI(this.session, fn(ID_DRS_DESTROY_SESSION));
        }
    }
}
