package org.taumc.velox.lwjgl.lwjgl3;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.windows.WindowsLibrary;
import org.taumc.velox.lwjgl.VeloxNatives;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.system.MemoryUtil.*;

/**
 * The few Win32 and DXGI calls Velox makes, through LWJGL 3's generic {@link JNI} entry points, so no new native
 * library ships with Velox. Every caller catches {@link LinkageError}: the {@code JNI.invoke*} overloads differ between
 * LWJGL releases, and the launcher's LWJGL may lack one. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
final class WindowsCalls {
    private WindowsCalls() {
    }

    private static final long CURRENT_PROCESS = -1L; // GetCurrentProcess()'s pseudo handle

    // SetProcessInformation
    private static final int PROCESS_POWER_THROTTLING = 4; // PROCESS_INFORMATION_CLASS.ProcessPowerThrottling
    private static final int PROCESS_POWER_THROTTLING_CURRENT_VERSION = 1;
    private static final int PROCESS_POWER_THROTTLING_EXECUTION_SPEED = 0x1;

    // DXGI
    private static final int DXGI_ERROR_NOT_FOUND = 0x887A0002;
    private static final int DXGI_ADAPTER_FLAG_SOFTWARE = 2;
    private static final int VTBL_RELEASE = 2;
    private static final int VTBL_FACTORY1_ENUM_ADAPTERS1 = 12;
    private static final int VTBL_ADAPTER1_GET_DESC1 = 10;
    private static final int DESC1_SIZE = 312; // DXGI_ADAPTER_DESC1 on 64-bit
    private static final int MAX_ADAPTERS = 16;

    private static WindowsLibrary kernel32;
    private static WindowsLibrary winmm;
    private static long getSystemPowerStatus;

    private static synchronized WindowsLibrary kernel32() {
        if (kernel32 == null) {
            kernel32 = new WindowsLibrary("kernel32");
        }

        return kernel32;
    }

    static int optOutOfEcoQos() {
        long fn = kernel32().getFunctionAddress("SetProcessInformation");

        if (fn == NULL) {
            return 0; // before Windows 8
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            // PROCESS_POWER_THROTTLING_STATE { ULONG Version; ULONG ControlMask; ULONG StateMask; }
            long state = stack.ncalloc(4, 1, 12);
            memPutInt(state, PROCESS_POWER_THROTTLING_CURRENT_VERSION);
            memPutInt(state + 4, PROCESS_POWER_THROTTLING_EXECUTION_SPEED);
            memPutInt(state + 8, 0); // execution speed throttling off

            return JNI.invokePPI(CURRENT_PROCESS, PROCESS_POWER_THROTTLING, state, 12, fn) != 0 ? 1 : 0;
        }
    }

    static synchronized boolean raiseTimerResolution() {
        if (winmm == null) {
            winmm = new WindowsLibrary("winmm"); // kept loaded with the raised resolution
        }

        long fn = winmm.getFunctionAddress("timeBeginPeriod");
        return fn != NULL && JNI.invokeI(1, fn) == 0; // TIMERR_NOERROR
    }

    static int powerSource() {
        long fn;

        synchronized (WindowsCalls.class) {
            if (getSystemPowerStatus == NULL) {
                getSystemPowerStatus = kernel32().getFunctionAddress("GetSystemPowerStatus");
            }

            fn = getSystemPowerStatus;
        }

        if (fn == NULL) {
            return -1;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            // SYSTEM_POWER_STATUS: BYTE ACLineStatus, BatteryFlag, BatteryLifePercent, SystemStatusFlag; DWORD x2
            long status = stack.ncalloc(4, 1, 12);

            if (JNI.invokePI(status, fn) == 0) {
                return -1;
            }

            int acLine = memGetByte(status) & 0xFF;
            int batteryFlag = memGetByte(status + 1) & 0xFF;

            if (batteryFlag == 128) {
                return 0; // no system battery
            }

            return acLine == 0 ? 1 : acLine == 1 ? 0 : -1;
        }
    }

    static List<VeloxNatives.GpuAdapter> listGpuAdapters() {
        if (Pointer.POINTER_SIZE != 8) {
            return null; // the descriptor layout below is the 64-bit one
        }

        WindowsLibrary dxgi = new WindowsLibrary("dxgi"); // left loaded: the GL driver may use it too
        long create = dxgi.getFunctionAddress("CreateDXGIFactory1");

        if (create == NULL) {
            return null;
        }

        List<VeloxNatives.GpuAdapter> adapters = new ArrayList<>();

        try (MemoryStack stack = MemoryStack.stackPush()) {
            long iid = stack.ncalloc(8, 1, 16);
            writeGuid(iid, 0x770aae78, (short) 0xf26f, (short) 0x4dba,
                    new byte[] { (byte) 0xa8, 0x29, 0x25, 0x3c, (byte) 0x83, (byte) 0xd1, (byte) 0xb3, (byte) 0x87 });

            long out = stack.ncalloc(8, 1, 8);

            if (JNI.invokePPI(iid, out, create) < 0) {
                return null;
            }

            long factory = memGetAddress(out);

            if (factory == NULL) {
                return null;
            }

            try {
                long desc = stack.ncalloc(8, 1, DESC1_SIZE);

                for (int i = 0; i < MAX_ADAPTERS; i++) {
                    memPutAddress(out, NULL);
                    int hr = JNI.invokePPI(factory, i, out, method(factory, VTBL_FACTORY1_ENUM_ADAPTERS1));

                    if (hr == DXGI_ERROR_NOT_FOUND || hr < 0) {
                        break;
                    }

                    long adapter = memGetAddress(out);

                    if (adapter == NULL) {
                        break;
                    }

                    try {
                        memSet(desc, 0, DESC1_SIZE);

                        if (JNI.invokePPI(adapter, desc, method(adapter, VTBL_ADAPTER1_GET_DESC1)) >= 0) {
                            adapters.add(new VeloxNatives.GpuAdapter(memUTF16(desc), memGetInt(desc + 256),
                                    memGetInt(desc + 260), memGetLong(desc + 272),
                                    (memGetInt(desc + 304) & DXGI_ADAPTER_FLAG_SOFTWARE) != 0));
                        }
                    } finally {
                        release(adapter);
                    }
                }
            } finally {
                release(factory);
            }
        }

        return adapters;
    }

    // ===================== HIGH-RESOLUTION WAITABLE TIMER =====================

    private static final int CREATE_WAITABLE_TIMER_HIGH_RESOLUTION = 0x00000002;
    private static final int TIMER_ALL_ACCESS = 0x001F0003;
    private static final int INFINITE = 0xFFFFFFFF;
    private static final int WAIT_OBJECT_0 = 0;

    private static long setWaitableTimer;
    private static long waitForSingleObject;

    /**
     * {@code CreateWaitableTimerExW(NULL, NULL, CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS)}: an
     * auto-reset timer whose waits end within a fraction of a millisecond. NULL before Windows 10 1803, which rejects
     * the flag. 64-bit only: {@link #waitOnTimer} passes 32-bit arguments as 64-bit ones, which only the x64 calling
     * convention allows.
     */
    static synchronized long createHighResolutionTimer() {
        if (Pointer.POINTER_SIZE != 8) {
            return NULL;
        }

        long create = kernel32().getFunctionAddress("CreateWaitableTimerExW");
        setWaitableTimer = kernel32().getFunctionAddress("SetWaitableTimer");
        waitForSingleObject = kernel32().getFunctionAddress("WaitForSingleObject");

        if (create == NULL || setWaitableTimer == NULL || waitForSingleObject == NULL) {
            return NULL;
        }

        return JNI.invokePPP(NULL, NULL, CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS, create);
    }

    /**
     * {@code SetWaitableTimer(timer, &due, 0, NULL, NULL, FALSE)} with a relative due time (negative, in 100 ns units),
     * then {@code WaitForSingleObject(timer, INFINITE)}. LWJGL 3.3 has no JNI entry point with SetWaitableTimer's exact
     * (pointer, pointer, int, pointer, pointer, int) shape, so the six-pointer one is used: on x64 every argument takes
     * a 64-bit register or stack slot and the callee reads the low 32 bits of the two int ones.
     */
    static boolean waitOnTimer(long timer, long nanos) {
        long set = setWaitableTimer;
        long wait = waitForSingleObject;

        if (set == NULL || wait == NULL) {
            return false;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            long due = stack.nmalloc(8, 8);
            memPutLong(due, -Math.max(1L, nanos / 100L));

            if (JNI.invokePPPPPPI(timer, due, 0L, NULL, NULL, 0L, set) == 0) {
                return false;
            }
        }

        return JNI.invokePI(timer, INFINITE, wait) == WAIT_OBJECT_0;
    }

    private static long method(long object, int index) {
        long vtbl = memGetAddress(object);
        return memGetAddress(vtbl + (long) index * Pointer.POINTER_SIZE);
    }

    private static void release(long object) {
        JNI.invokePI(object, method(object, VTBL_RELEASE));
    }

    private static void writeGuid(long address, int data1, short data2, short data3, byte[] data4) {
        memPutInt(address, data1);
        memPutShort(address + 4, data2);
        memPutShort(address + 6, data3);

        for (int i = 0; i < 8; i++) {
            memPutByte(address + 8 + i, data4[i]);
        }
    }
}
