package org.taumc.velox.lwjgl;

import java.util.Locale;

/**
 * Presents GL frames through a flip-model DXGI swap chain (round 3 item 9, {@code -Dvelox.dxgiPresent}, research). The
 * GL default framebuffer is still rendered as usual; {@link #present} copies it into the swap chain's back buffer
 * (shared with GL through WGL_NV_DX_interop2) and calls {@code IDXGISwapChain::Present} instead of the GL swap. Only
 * the render thread, with the GL context current, may call it. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18.
 */
public interface DxgiPresenter extends AutoCloseable {
    /** {@link #present}: nothing to present (the window's client area is empty, e.g. minimised). Not an error. */
    int SKIPPED = 1;

    /** DXGI_PRESENT_ALLOW_TEARING (dxgi.h). */
    int PRESENT_ALLOW_TEARING = 0x200;

    /**
     * Copies the GL default framebuffer's back buffer, rectangle (0, 0, width, height), into the swap chain's back
     * buffer (scaled to the window's client size if that differs, flipped to D3D's top-down rows) and presents it.
     * Resizes the swap chain when the window's client size changed. Restores the GL framebuffer bindings and the
     * scissor test.
     *
     * @param syncInterval 0 (no vsync) or 1
     * @param flags        0 or {@link #PRESENT_ALLOW_TEARING} (only with sync interval 0, and only if
     *                     {@link #tearingSupported()})
     * @return the HRESULT of the present or of the step that failed ({@code < 0}: failed; the swap chain should be
     * closed and the GL swap used instead), or {@link #SKIPPED}
     */
    int present(int width, int height, int syncInterval, int flags);

    /** The window's client size at the last {@link #present}, as {@code width << 32 | height}. */
    long clientSize();

    /** {@code DXGI_FEATURE_PRESENT_ALLOW_TEARING}: Windows 10 1709+ with a driver that supports it. */
    boolean tearingSupported();

    /** For F3 and the log: adapter, swap effect, buffer format, tearing. */
    String description();

    /** The step that made the last {@link #present} fail, or "". */
    String lastFailedStep();

    /** Releases the swap chain, the D3D device and the interop objects. The window is then GL's again. */
    @Override
    void close();

    /** Why the swap chain could not be made, with the HRESULT or Win32 result where there is one. */
    final class Failure extends Exception {
        private final int code;

        public Failure(String message, int code) {
            super(code == 0 ? message : message + " (" + hex(code) + ")");
            this.code = code;
        }

        public int code() {
            return this.code;
        }
    }

    /** PCI vendor id of the GPU behind a {@code GL_VENDOR} string, or 0 when unknown. */
    static int vendorIdFromGlVendor(String glVendor) {
        if (glVendor == null) {
            return 0;
        }

        String v = glVendor.toLowerCase(Locale.ROOT);

        if (v.contains("nvidia")) {
            return 0x10DE;
        } else if (v.contains("ati technologies") || v.contains("amd") || v.contains("advanced micro devices")) {
            return 0x1002;
        } else if (v.contains("intel")) {
            return 0x8086;
        }

        return 0;
    }

    /**
     * Which DXGI adapter to make the D3D device on: the first non-software one from the GL driver's vendor, so GL and
     * D3D share a GPU (the interop needs that). -1: let D3D pick its default adapter (no vendor match, or unknown).
     */
    static int pickAdapter(int glVendorId, int[] adapterVendorIds, boolean[] software) {
        if (glVendorId == 0) {
            return -1;
        }

        for (int i = 0; i < adapterVendorIds.length; i++) {
            if (!software[i] && adapterVendorIds[i] == glVendorId) {
                return i;
            }
        }

        return -1;
    }

    static String hex(int code) {
        return "0x" + String.format(Locale.ROOT, "%08X", code);
    }
}
