package org.taumc.velox.lwjgl.lwjgl3;

import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.WGL;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.FFIType;
import org.lwjgl.system.libffi.LibFFI;
import org.lwjgl.system.windows.WindowsLibrary;
import org.taumc.velox.lwjgl.DxgiPresenter;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL11C.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.system.MemoryUtil.*;

/**
 * A flip-model DXGI swap chain on the GL window, fed through {@code WGL_NV_DX_interop2} (round 3 item 9, research,
 * untested). Set-up: a D3D 11 device on the DXGI adapter of the GL driver's vendor, {@code CreateSwapChainForHwnd} with
 * {@code DXGI_SWAP_EFFECT_FLIP_DISCARD} (FLIP_SEQUENTIAL before Windows 10), two RGBA8 buffers and
 * {@code ALLOW_TEARING} when DXGI supports it; then the swap chain's buffer 0 (which D3D 11 keeps pointing at the
 * current back buffer) is registered with GL as a renderbuffer, as in the extension's own sample, and attached to a
 * framebuffer. Each frame: lock it, blit GL's back buffer into it with the rows flipped (D3D's row 0 is the top),
 * unlock, {@code Present}. The lock and unlock are where GL and D3D wait for each other; that and the extra copy are
 * why FPS may drop.
 *
 * <p>Calls go through LWJGL's generic {@link JNI} entry points (COM methods by vtable index, from the Windows SDK's
 * interface order as published in the mingw-w64 headers) and libffi for the two with more arguments than any
 * {@code JNI} overload ({@code D3D11CreateDevice}, {@code CreateSwapChainForHwnd}). 64-bit only: 32-bit arguments are
 * passed as 64-bit ones in some calls, which only the x64 calling convention allows. Velox (a fork of Celeritas,
 * LGPL-3.0), 2026-12-18.</p>
 */
final class DxgiInteropPresenter implements DxgiPresenter {
    // COM vtable indices (IUnknown 0-2, IDXGIObject 3-6, then each interface's own methods in declaration order)
    private static final int VTBL_QUERY_INTERFACE = 0;
    private static final int VTBL_RELEASE = 2;
    private static final int VTBL_OBJECT_GET_PARENT = 6;
    private static final int VTBL_DEVICE_GET_ADAPTER = 7;
    private static final int VTBL_DEVICE1_SET_MAXIMUM_FRAME_LATENCY = 12;
    private static final int VTBL_FACTORY_MAKE_WINDOW_ASSOCIATION = 8;
    private static final int VTBL_FACTORY1_ENUM_ADAPTERS1 = 12;
    private static final int VTBL_FACTORY2_CREATE_SWAP_CHAIN_FOR_HWND = 15;
    private static final int VTBL_FACTORY5_CHECK_FEATURE_SUPPORT = 28;
    private static final int VTBL_ADAPTER1_GET_DESC1 = 10;
    private static final int VTBL_SWAP_CHAIN_PRESENT = 8;
    private static final int VTBL_SWAP_CHAIN_GET_BUFFER = 9;
    private static final int VTBL_SWAP_CHAIN_RESIZE_BUFFERS = 13;

    // dxgi.h, dxgi1_2.h, dxgi1_5.h, dxgiformat.h, d3dcommon.h, d3d11.h
    private static final int DXGI_FORMAT_R8G8B8A8_UNORM = 28;
    private static final int DXGI_USAGE_RENDER_TARGET_OUTPUT = 0x20;
    private static final int DXGI_SCALING_STRETCH = 0;
    private static final int DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL = 3;
    private static final int DXGI_SWAP_EFFECT_FLIP_DISCARD = 4;
    private static final int DXGI_ALPHA_MODE_UNSPECIFIED = 0;
    private static final int DXGI_SWAP_CHAIN_FLAG_ALLOW_TEARING = 0x800;
    private static final int DXGI_FEATURE_PRESENT_ALLOW_TEARING = 0;
    private static final int DXGI_MWA_NO_ALT_ENTER = 0x2;
    private static final int DXGI_ADAPTER_FLAG_SOFTWARE = 2;
    private static final int DXGI_ERROR_NOT_FOUND = 0x887A0002;
    private static final int DESC1_SIZE = 312; // DXGI_ADAPTER_DESC1 on 64-bit: Description[128], VendorId at 256, Flags at 304
    private static final int SWAP_CHAIN_DESC1_SIZE = 48; // 12 UINT-sized fields
    private static final int D3D_DRIVER_TYPE_UNKNOWN = 0;
    private static final int D3D_DRIVER_TYPE_HARDWARE = 1;
    private static final int D3D11_SDK_VERSION = 7;
    private static final int MAX_ADAPTERS = 16;
    private static final int E_FAIL = 0x80004005;

    // WGL_NV_DX_interop
    private static final int WGL_ACCESS_WRITE_DISCARD_NV = 0x2;

    private static WindowsLibrary user32;
    private static WindowsLibrary dxgi;
    private static WindowsLibrary d3d11;

    // WGL_NV_DX_interop2 entry points
    private final long fnOpenDevice;
    private final long fnCloseDevice;
    private final long fnRegisterObject;
    private final long fnUnregisterObject;
    private final long fnLockObjects;
    private final long fnUnlockObjects;
    private final long fnGetClientRect;

    private final long hwnd;
    private final long scratch; // [0..8) object handle for lock/unlock, [8..24) RECT, [24..32) out pointer, [32..48) IID

    private long device;          // ID3D11Device
    private long dxgiDevice;      // IDXGIDevice1
    private long dxgiAdapter;     // IDXGIAdapter
    private long factory;         // IDXGIFactory2
    private long swapChain;       // IDXGISwapChain1
    private long interopDevice;   // wglDXOpenDeviceNV handle
    private long backBuffer;      // ID3D11Texture2D, buffer 0
    private long interopObject;   // wglDXRegisterObjectNV handle
    private int framebuffer;
    private int renderbuffer;
    private int bufferWidth;
    private int bufferHeight;
    private int clientWidth;
    private int clientHeight;
    private int swapChainFlags;
    private boolean tearing;
    private boolean framebufferChecked;
    private String adapterName = "default adapter";
    private String swapEffect = "flip discard";
    private int maxFrameLatency;
    private String lastFailedStep = "";
    private boolean closed;

    private DxgiInteropPresenter(long hwnd, long[] wglFunctions, long getClientRect) {
        this.hwnd = hwnd;
        this.fnOpenDevice = wglFunctions[0];
        this.fnCloseDevice = wglFunctions[1];
        this.fnRegisterObject = wglFunctions[2];
        this.fnUnregisterObject = wglFunctions[3];
        this.fnLockObjects = wglFunctions[4];
        this.fnUnlockObjects = wglFunctions[5];
        this.fnGetClientRect = getClientRect;
        this.scratch = nmemCalloc(1, 64);
    }

    static DxgiPresenter open(int maxFrameLatency) throws Failure {
        if (Pointer.POINTER_SIZE != 8) {
            return null;
        }

        long hdc = WGL.wglGetCurrentDC();

        if (hdc == NULL) {
            throw new Failure("no current GL context", 0);
        }

        long getExtensions = WGL.wglGetProcAddress("wglGetExtensionsStringARB");

        if (getExtensions == NULL || !hasToken(memASCIISafe(JNI.invokePP(hdc, getExtensions)), "WGL_NV_DX_interop2")) {
            throw new Failure("the GL driver lacks WGL_NV_DX_interop2", 0);
        }

        String[] names = { "wglDXOpenDeviceNV", "wglDXCloseDeviceNV", "wglDXRegisterObjectNV",
                "wglDXUnregisterObjectNV", "wglDXLockObjectsNV", "wglDXUnlockObjectsNV" };
        long[] functions = new long[names.length];

        for (int i = 0; i < names.length; i++) {
            functions[i] = WGL.wglGetProcAddress(names[i]);

            if (functions[i] == NULL) {
                throw new Failure(names[i] + " missing", 0);
            }
        }

        long windowFromDc;
        long getClientRect;

        synchronized (DxgiInteropPresenter.class) {
            if (user32 == null) {
                user32 = new WindowsLibrary("user32");
            }

            windowFromDc = user32.getFunctionAddress("WindowFromDC");
            getClientRect = user32.getFunctionAddress("GetClientRect");
        }

        long hwnd = windowFromDc != NULL ? JNI.invokePP(hdc, windowFromDc) : NULL;

        if (hwnd == NULL || getClientRect == NULL) {
            throw new Failure("no window for the GL context", 0);
        }

        DxgiInteropPresenter presenter = new DxgiInteropPresenter(hwnd, functions, getClientRect);

        try {
            presenter.create(maxFrameLatency);
            return presenter;
        } catch (Failure | RuntimeException | LinkageError e) {
            presenter.close();
            throw e;
        }
    }

    private void create(int maxFrameLatency) throws Failure {
        long adapter = this.pickAdapter(DxgiPresenter.vendorIdFromGlVendor(glGetString(GL_VENDOR)));
        long out = this.scratch + 24;

        try {
            synchronized (DxgiInteropPresenter.class) {
                if (d3d11 == null) {
                    d3d11 = new WindowsLibrary("d3d11"); // left loaded, like dxgi
                }
            }

            long createDevice = d3d11.getFunctionAddress("D3D11CreateDevice");

            if (createDevice == NULL) {
                throw new Failure("D3D11CreateDevice missing", 0);
            }

            memPutAddress(out, NULL);
            // D3D11CreateDevice(adapter, driverType, NULL, flags 0, NULL, 0, SDK version, &device, NULL, NULL).
            // Flags stay 0: the extension's sample says not to make the device single-threaded.
            int hr = ffiCall(createDevice, new FFIType[] { LibFFI.ffi_type_pointer, LibFFI.ffi_type_uint32,
                    LibFFI.ffi_type_pointer, LibFFI.ffi_type_uint32, LibFFI.ffi_type_pointer, LibFFI.ffi_type_uint32,
                    LibFFI.ffi_type_uint32, LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer,
                    LibFFI.ffi_type_pointer }, adapter, adapter != NULL ? D3D_DRIVER_TYPE_UNKNOWN
                    : D3D_DRIVER_TYPE_HARDWARE, NULL, 0, NULL, 0, D3D11_SDK_VERSION, out, NULL, NULL);
            check(hr, "D3D11CreateDevice");
            this.device = memGetAddress(out);
        } finally {
            if (adapter != NULL) {
                release(adapter); // the device keeps its own reference
            }
        }

        this.dxgiDevice = this.queryInterface(this.device, Iid.DXGI_DEVICE1, "IDXGIDevice1");

        if (maxFrameLatency > 0) {
            int hr = JNI.invokePI(this.dxgiDevice, maxFrameLatency,
                    method(this.dxgiDevice, VTBL_DEVICE1_SET_MAXIMUM_FRAME_LATENCY));
            check(hr, "SetMaximumFrameLatency");
            this.maxFrameLatency = maxFrameLatency;
        }

        memPutAddress(out, NULL);
        check(JNI.invokePPI(this.dxgiDevice, out, method(this.dxgiDevice, VTBL_DEVICE_GET_ADAPTER)), "GetAdapter");
        this.dxgiAdapter = memGetAddress(out);

        long iid = Iid.write(this.scratch + 32, Iid.DXGI_FACTORY2);
        memPutAddress(out, NULL);
        int hr = JNI.invokePPPI(this.dxgiAdapter, iid, out, method(this.dxgiAdapter, VTBL_OBJECT_GET_PARENT));
        check(hr, "IDXGIFactory2 (DXGI 1.2, Windows 8 or later)");
        this.factory = memGetAddress(out);

        this.tearing = this.checkTearing();
        this.swapChainFlags = this.tearing ? DXGI_SWAP_CHAIN_FLAG_ALLOW_TEARING : 0;

        this.readClientSize();
        int width = Math.max(1, this.clientWidth);
        int height = Math.max(1, this.clientHeight);

        hr = this.createSwapChain(width, height, DXGI_SWAP_EFFECT_FLIP_DISCARD);

        if (hr < 0) {
            int discardFailure = hr;
            hr = this.createSwapChain(width, height, DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL);

            if (hr < 0) {
                throw new Failure("CreateSwapChainForHwnd refused (another swap chain on this window, e.g. the "
                        + "driver's own DXGI present for GL?)", discardFailure);
            }

            this.swapEffect = "flip sequential";
        }

        // Alt+Enter stays Minecraft's (F11); DXGI must not take the window to exclusive full screen.
        JNI.invokePPI(this.factory, this.hwnd, DXGI_MWA_NO_ALT_ENTER,
                method(this.factory, VTBL_FACTORY_MAKE_WINDOW_ASSOCIATION));

        this.interopDevice = JNI.invokePP(this.device, this.fnOpenDevice);

        if (this.interopDevice == NULL) {
            throw new Failure("wglDXOpenDeviceNV failed (GL and D3D on different GPUs?)", 0);
        }

        this.framebuffer = glGenFramebuffers();
        this.renderbuffer = glGenRenderbuffers();
        this.bufferWidth = width;
        this.bufferHeight = height;

        if (!this.acquireBackBuffer()) {
            throw new Failure("could not share the swap chain's buffer with GL: " + this.lastFailedStep, 0);
        }
    }

    /** The first adapter from the GL driver's vendor (an owned reference), or NULL for D3D's default. */
    private long pickAdapter(int glVendorId) {
        if (glVendorId == 0) {
            return NULL;
        }

        long createFactory;

        synchronized (DxgiInteropPresenter.class) {
            if (dxgi == null) {
                dxgi = new WindowsLibrary("dxgi");
            }

            createFactory = dxgi.getFunctionAddress("CreateDXGIFactory1");
        }

        if (createFactory == NULL) {
            return NULL;
        }

        long out = this.scratch + 24;
        long iid = Iid.write(this.scratch + 32, Iid.DXGI_FACTORY1);
        memPutAddress(out, NULL);

        if (JNI.invokePPI(iid, out, createFactory) < 0 || memGetAddress(out) == NULL) {
            return NULL;
        }

        long factory1 = memGetAddress(out);
        List<Long> adapters = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int[] vendors = new int[MAX_ADAPTERS];
        boolean[] software = new boolean[MAX_ADAPTERS];

        try (MemoryStack stack = MemoryStack.stackPush()) {
            long desc = stack.ncalloc(8, 1, DESC1_SIZE);

            for (int i = 0; i < MAX_ADAPTERS; i++) {
                memPutAddress(out, NULL);
                int hr = JNI.invokePPI(factory1, i, out, method(factory1, VTBL_FACTORY1_ENUM_ADAPTERS1));

                if (hr == DXGI_ERROR_NOT_FOUND || hr < 0 || memGetAddress(out) == NULL) {
                    break;
                }

                long adapter = memGetAddress(out);
                memSet(desc, 0, DESC1_SIZE);

                if (JNI.invokePPI(adapter, desc, method(adapter, VTBL_ADAPTER1_GET_DESC1)) >= 0) {
                    vendors[adapters.size()] = memGetInt(desc + 256);
                    software[adapters.size()] = (memGetInt(desc + 304) & DXGI_ADAPTER_FLAG_SOFTWARE) != 0;
                    names.add(memUTF16(desc));
                } else {
                    software[adapters.size()] = true; // unknown: never picked
                    names.add("?");
                }

                adapters.add(adapter);
            }
        } finally {
            release(factory1);
        }

        int count = adapters.size();
        int picked = DxgiPresenter.pickAdapter(glVendorId, java.util.Arrays.copyOf(vendors, count),
                java.util.Arrays.copyOf(software, count));

        for (int i = 0; i < count; i++) {
            if (i != picked) {
                release(adapters.get(i));
            }
        }

        if (picked < 0) {
            return NULL;
        }

        this.adapterName = names.get(picked).trim();
        return adapters.get(picked);
    }

    private boolean checkTearing() {
        long factory5;

        try {
            factory5 = this.queryInterface(this.factory, Iid.DXGI_FACTORY5, "IDXGIFactory5");
        } catch (Failure e) {
            return false; // before Windows 10 1607's DXGI 1.5
        }

        try {
            long allow = this.scratch + 8;
            memPutInt(allow, 0);
            // CheckFeatureSupport(feature, BOOL*, sizeof(BOOL)); the two 32-bit arguments passed as 64-bit ones.
            int hr = JNI.invokePPPPI(factory5, (long) DXGI_FEATURE_PRESENT_ALLOW_TEARING, allow, 4L,
                    method(factory5, VTBL_FACTORY5_CHECK_FEATURE_SUPPORT));
            return hr >= 0 && memGetInt(allow) != 0;
        } finally {
            release(factory5);
        }
    }

    private int createSwapChain(int width, int height, int swapEffect) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long desc = stack.ncalloc(8, 1, SWAP_CHAIN_DESC1_SIZE);
            memPutInt(desc, width);
            memPutInt(desc + 4, height);
            memPutInt(desc + 8, DXGI_FORMAT_R8G8B8A8_UNORM);
            memPutInt(desc + 12, 0); // Stereo
            memPutInt(desc + 16, 1); // SampleDesc.Count
            memPutInt(desc + 20, 0); // SampleDesc.Quality
            memPutInt(desc + 24, DXGI_USAGE_RENDER_TARGET_OUTPUT);
            memPutInt(desc + 28, 2); // BufferCount
            memPutInt(desc + 32, DXGI_SCALING_STRETCH);
            memPutInt(desc + 36, swapEffect);
            memPutInt(desc + 40, DXGI_ALPHA_MODE_UNSPECIFIED);
            memPutInt(desc + 44, this.swapChainFlags);

            long out = this.scratch + 24;
            memPutAddress(out, NULL);
            // CreateSwapChainForHwnd(this, device, hwnd, desc, NULL fullscreen desc, NULL output, &swapChain)
            FFIType p = LibFFI.ffi_type_pointer;
            int hr = ffiCall(method(this.factory, VTBL_FACTORY2_CREATE_SWAP_CHAIN_FOR_HWND),
                    new FFIType[] { p, p, p, p, p, p, p }, this.factory, this.device, this.hwnd, desc, NULL, NULL, out);

            if (hr >= 0) {
                this.swapChain = memGetAddress(out);
            }

            return hr;
        }
    }

    /** Takes buffer 0, registers it with GL and attaches it to the framebuffer. False (with lastFailedStep) if not. */
    private boolean acquireBackBuffer() {
        long out = this.scratch + 24;
        long iid = Iid.write(this.scratch + 32, Iid.D3D11_TEXTURE2D);
        memPutAddress(out, NULL);
        int hr = JNI.invokePPPI(this.swapChain, 0, iid, out, method(this.swapChain, VTBL_SWAP_CHAIN_GET_BUFFER));

        if (hr < 0) {
            this.lastFailedStep = "GetBuffer " + DxgiPresenter.hex(hr);
            return false;
        }

        this.backBuffer = memGetAddress(out);
        // wglDXRegisterObjectNV(device, texture, name, GL_RENDERBUFFER, WGL_ACCESS_WRITE_DISCARD_NV); the three
        // 32-bit arguments passed as 64-bit ones.
        this.interopObject = JNI.invokePPPPPP(this.interopDevice, this.backBuffer, (long) this.renderbuffer,
                (long) GL_RENDERBUFFER, (long) WGL_ACCESS_WRITE_DISCARD_NV, this.fnRegisterObject);

        if (this.interopObject == NULL) {
            this.lastFailedStep = "wglDXRegisterObjectNV";
            return false;
        }

        int previous = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.framebuffer);
        glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, this.renderbuffer);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previous);
        this.framebufferChecked = false;
        return true;
    }

    private void releaseBackBuffer() {
        if (this.interopObject != NULL) {
            JNI.invokePPI(this.interopDevice, this.interopObject, this.fnUnregisterObject);
            this.interopObject = NULL;
        }

        if (this.backBuffer != NULL) {
            release(this.backBuffer);
            this.backBuffer = NULL;
        }
    }

    private void readClientSize() {
        long rect = this.scratch + 8;

        if (JNI.invokePPI(this.hwnd, rect, this.fnGetClientRect) != 0) {
            this.clientWidth = memGetInt(rect + 8) - memGetInt(rect);
            this.clientHeight = memGetInt(rect + 12) - memGetInt(rect + 4);
        } else {
            this.clientWidth = 0;
            this.clientHeight = 0;
        }
    }

    @Override
    public int present(int width, int height, int syncInterval, int flags) {
        this.readClientSize();
        int cw = this.clientWidth;
        int ch = this.clientHeight;

        if (cw <= 0 || ch <= 0 || width <= 0 || height <= 0) {
            return SKIPPED;
        }

        if (cw != this.bufferWidth || ch != this.bufferHeight) {
            this.releaseBackBuffer();
            // ResizeBuffers(count 0 = keep, width, height, DXGI_FORMAT_UNKNOWN = keep, flags): all six arguments
            // passed as 64-bit ones.
            int hr = JNI.invokePPPPPPI(this.swapChain, 0L, (long) cw, (long) ch, 0L, (long) this.swapChainFlags,
                    method(this.swapChain, VTBL_SWAP_CHAIN_RESIZE_BUFFERS));

            if (hr < 0) {
                this.lastFailedStep = "ResizeBuffers " + DxgiPresenter.hex(hr);
                return hr;
            }

            this.bufferWidth = cw;
            this.bufferHeight = ch;

            if (!this.acquireBackBuffer()) {
                return E_FAIL;
            }
        }

        long handles = this.scratch;
        memPutAddress(handles, this.interopObject);

        if (JNI.invokePPI(this.interopDevice, 1, handles, this.fnLockObjects) == 0) {
            this.lastFailedStep = "wglDXLockObjectsNV";
            return E_FAIL;
        }

        boolean copied;

        try {
            copied = this.blit(width, height, cw, ch);
        } finally {
            memPutAddress(handles, this.interopObject);
            JNI.invokePPI(this.interopDevice, 1, handles, this.fnUnlockObjects);
        }

        if (!copied) {
            return E_FAIL;
        }

        int hr = JNI.invokePI(this.swapChain, syncInterval, this.tearing ? flags : flags & ~PRESENT_ALLOW_TEARING,
                method(this.swapChain, VTBL_SWAP_CHAIN_PRESENT));

        if (hr < 0) {
            this.lastFailedStep = "Present " + DxgiPresenter.hex(hr);
        }

        return hr;
    }

    private boolean blit(int width, int height, int cw, int ch) {
        int previousRead = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int previousDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);

        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.framebuffer);

            if (!this.framebufferChecked) {
                int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);

                if (status != GL_FRAMEBUFFER_COMPLETE) {
                    this.lastFailedStep = "framebuffer incomplete " + DxgiPresenter.hex(status);
                    return false;
                }

                this.framebufferChecked = true;
            }

            if (scissor) {
                glDisable(GL_SCISSOR_TEST); // the scissor test clips blits
            }

            // Destination rows reversed: GL's bottom row goes to D3D's last row.
            glBlitFramebuffer(0, 0, width, height, 0, ch, cw, 0, GL_COLOR_BUFFER_BIT,
                    width == cw && height == ch ? GL_NEAREST : GL_LINEAR);
            return true;
        } finally {
            if (scissor) {
                glEnable(GL_SCISSOR_TEST);
            }

            glBindFramebuffer(GL_READ_FRAMEBUFFER, previousRead);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previousDraw);
        }
    }

    @Override
    public long clientSize() {
        return (long) this.clientWidth << 32 | (this.clientHeight & 0xFFFFFFFFL);
    }

    @Override
    public boolean tearingSupported() {
        return this.tearing;
    }

    @Override
    public String description() {
        return this.adapterName + ", " + this.swapEffect + ", RGBA8 x2, tearing " + (this.tearing ? "yes" : "no")
                + (this.maxFrameLatency > 0 ? ", max latency " + this.maxFrameLatency : "");
    }

    @Override
    public String lastFailedStep() {
        return this.lastFailedStep;
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        try {
            if (this.interopDevice != NULL) {
                this.releaseBackBuffer();
                JNI.invokePI(this.interopDevice, this.fnCloseDevice);
                this.interopDevice = NULL;
            } else if (this.backBuffer != NULL) {
                release(this.backBuffer);
                this.backBuffer = NULL;
            }

            if (this.framebuffer != 0) {
                glDeleteFramebuffers(this.framebuffer);
                this.framebuffer = 0;
            }

            if (this.renderbuffer != 0) {
                glDeleteRenderbuffers(this.renderbuffer);
                this.renderbuffer = 0;
            }
        } finally {
            this.swapChain = releaseIfSet(this.swapChain);
            this.factory = releaseIfSet(this.factory);
            this.dxgiAdapter = releaseIfSet(this.dxgiAdapter);
            this.dxgiDevice = releaseIfSet(this.dxgiDevice);
            this.device = releaseIfSet(this.device);
            nmemFree(this.scratch);
        }
    }

    // ===================== helpers =====================

    private long queryInterface(long object, byte[] iidBytes, String what) throws Failure {
        long out = this.scratch + 24;
        long iid = Iid.write(this.scratch + 32, iidBytes);
        memPutAddress(out, NULL);
        int hr = JNI.invokePPPI(object, iid, out, method(object, VTBL_QUERY_INTERFACE));
        check(hr, what);
        return memGetAddress(out);
    }

    private static void check(int hr, String step) throws Failure {
        if (hr < 0) {
            throw new Failure(step + " failed", hr);
        }
    }

    private static boolean hasToken(String list, String token) {
        if (list == null) {
            return false;
        }

        for (String s : list.split(" ")) {
            if (s.equals(token)) {
                return true;
            }
        }

        return false;
    }

    private static long method(long object, int index) {
        long vtbl = memGetAddress(object);
        return memGetAddress(vtbl + (long) index * Pointer.POINTER_SIZE);
    }

    private static void release(long object) {
        JNI.invokePI(object, method(object, VTBL_RELEASE));
    }

    private static long releaseIfSet(long object) {
        if (object != NULL) {
            release(object);
        }

        return NULL;
    }

    /**
     * Calls {@code fn} through libffi (for the calls with more arguments than LWJGL's {@link JNI} overloads take) and
     * returns its 32-bit result. Each argument is given as a long; uint32 ones are read from its low 4 bytes.
     */
    private static int ffiCall(long fn, FFIType[] types, long... args) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FFICIF cif = FFICIF.calloc(stack);
            PointerBuffer argTypes = stack.mallocPointer(types.length);

            for (int i = 0; i < types.length; i++) {
                argTypes.put(i, types[i].address());
            }

            if (LibFFI.ffi_prep_cif(cif, LibFFI.FFI_DEFAULT_ABI, LibFFI.ffi_type_sint32, argTypes) != LibFFI.FFI_OK) {
                return E_FAIL;
            }

            long values = stack.nmalloc(8, 8 * args.length);
            PointerBuffer argValues = stack.mallocPointer(args.length);

            for (int i = 0; i < args.length; i++) {
                memPutLong(values + 8L * i, args[i]); // little-endian: a uint32 is the first 4 bytes
                argValues.put(i, values + 8L * i);
            }

            ByteBuffer result = stack.calloc(8); // libffi widens small results to a full register
            LibFFI.ffi_call(cif, fn, result, argValues);
            return result.getInt(0);
        }
    }

    /** Interface ids (dxgi.h, dxgi1_2.h, dxgi1_5.h, d3d11.h), in GUID memory order. */
    private static final class Iid {
        static final byte[] DXGI_FACTORY1 = guid(0x770aae78, 0xf26f, 0x4dba, 0xa8, 0x29, 0x25, 0x3c, 0x83, 0xd1, 0xb3, 0x87);
        static final byte[] DXGI_DEVICE1 = guid(0x77db970f, 0x6276, 0x48ba, 0xba, 0x28, 0x07, 0x01, 0x43, 0xb4, 0x39, 0x2c);
        static final byte[] DXGI_FACTORY2 = guid(0x50c83a1c, 0xe072, 0x4c48, 0x87, 0xb0, 0x36, 0x30, 0xfa, 0x36, 0xa6, 0xd0);
        static final byte[] DXGI_FACTORY5 = guid(0x7632e1f5, 0xee65, 0x4dca, 0x87, 0xfd, 0x84, 0xcd, 0x75, 0xf8, 0x83, 0x8d);
        static final byte[] D3D11_TEXTURE2D = guid(0x6f15aaf2, 0xd208, 0x4e89, 0x9a, 0xb4, 0x48, 0x95, 0x35, 0xd3, 0x4f, 0x9c);

        private static byte[] guid(int d1, int d2, int d3, int... d4) {
            byte[] b = new byte[16];
            b[0] = (byte) d1;
            b[1] = (byte) (d1 >>> 8);
            b[2] = (byte) (d1 >>> 16);
            b[3] = (byte) (d1 >>> 24);
            b[4] = (byte) d2;
            b[5] = (byte) (d2 >>> 8);
            b[6] = (byte) d3;
            b[7] = (byte) (d3 >>> 8);

            for (int i = 0; i < 8; i++) {
                b[8 + i] = (byte) d4[i];
            }

            return b;
        }

        static long write(long address, byte[] iid) {
            for (int i = 0; i < 16; i++) {
                memPutByte(address + i, iid[i]);
            }

            return address;
        }
    }
}
