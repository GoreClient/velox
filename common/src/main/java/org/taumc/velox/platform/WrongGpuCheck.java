package org.taumc.velox.platform;

import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Hybrid laptops often start {@code javaw.exe} on the integrated GPU (plan B1). This compares the GL renderer with
 * the GPUs Windows lists and says when a clearly faster one sits idle. Pure; the adapter list comes from DXGI.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class WrongGpuCheck {
    private WrongGpuCheck() {
    }

    public static final int PCI_NVIDIA = 0x10DE;
    public static final int PCI_AMD = 0x1002;
    public static final int PCI_AMD_ALT = 0x1022;
    public static final int PCI_INTEL = 0x8086;
    public static final int PCI_MICROSOFT = 0x1414;

    static final long GIB = 1024L * 1024L * 1024L;
    static final long MIN_FLOOR_VRAM = 256L * 1024L * 1024L;

    /** One GPU as Windows lists it. */
    public record Adapter(String name, int vendorId, long dedicatedVideoMemory, boolean software) {
    }

    public enum Verdict {
        /** The GL renderer couldn't be matched to a listed adapter. */
        UNKNOWN,
        OK,
        WRONG_GPU
    }

    public record Result(Verdict verdict, @Nullable Adapter current, @Nullable Adapter better) {
        public String message() {
            if (this.verdict != Verdict.WRONG_GPU || this.current == null || this.better == null) {
                return "";
            }

            return "Minecraft is running on " + this.current.name() + ", but " + this.better.name()
                    + " is also in this PC. In Windows Settings > System > Display > Graphics, add javaw.exe (the one"
                    + " your launcher uses) and set it to High performance, or pick the GPU in the NVIDIA/AMD control"
                    + " panel, then restart the game.";
        }
    }

    public static Result check(DriverProfile gl, List<Adapter> adapters) {
        int[] glVendorIds = switch (gl.vendor()) {
            case NVIDIA -> new int[] { PCI_NVIDIA };
            case AMD -> new int[] { PCI_AMD, PCI_AMD_ALT };
            case INTEL -> new int[] { PCI_INTEL };
            default -> null;
        };

        if (glVendorIds == null) {
            return new Result(Verdict.UNKNOWN, null, null);
        }

        Adapter current = match(gl.renderer(), adapters, glVendorIds);

        if (current == null) {
            return new Result(Verdict.UNKNOWN, null, null);
        }

        Adapter better = null;

        for (Adapter a : adapters) {
            if (!isHardware(a) || sameDevice(a, current)) {
                continue;
            }

            boolean nvidiaWhileNotOnNvidia = a.vendorId() == PCI_NVIDIA && current.vendorId() != PCI_NVIDIA;
            boolean muchMoreMemory = a.dedicatedVideoMemory() >= GIB
                    && a.dedicatedVideoMemory() >= 2 * Math.max(current.dedicatedVideoMemory(), MIN_FLOOR_VRAM);

            if ((nvidiaWhileNotOnNvidia || muchMoreMemory)
                    && (better == null || a.dedicatedVideoMemory() > better.dedicatedVideoMemory())) {
                better = a;
            }
        }

        return better != null ? new Result(Verdict.WRONG_GPU, current, better) : new Result(Verdict.OK, current, null);
    }

    private static boolean isHardware(Adapter a) {
        return !a.software() && a.vendorId() != PCI_MICROSOFT;
    }

    private static boolean sameDevice(Adapter a, Adapter b) {
        return a == b || (a.vendorId() == b.vendorId() && a.name().equals(b.name())
                && a.dedicatedVideoMemory() == b.dedicatedVideoMemory());
    }

    /** The listed adapter the GL renderer string names, or null when that is ambiguous. */
    static @Nullable Adapter match(String renderer, List<Adapter> adapters, int[] vendorIds) {
        String glName = normalise(renderer);
        Set<String> glTokens = tokens(glName);

        Adapter best = null;
        int bestScore = Integer.MIN_VALUE;
        boolean tie = false;

        for (Adapter a : adapters) {
            if (!isHardware(a) || !contains(vendorIds, a.vendorId())) {
                continue;
            }

            String name = normalise(a.name());
            int score;

            if (!name.isEmpty() && (glName.contains(name) || name.contains(glName))) {
                score = 1000;
            } else {
                Set<String> tokens = tokens(name);
                int shared = 0;

                for (String t : tokens) {
                    if (glTokens.contains(t)) {
                        shared++;
                    }
                }

                score = 2 * shared - (tokens.size() - shared);
            }

            if (score > bestScore) {
                best = a;
                bestScore = score;
                tie = false;
            } else if (score == bestScore && !sameDevice(a, best)) {
                tie = true;
            }
        }

        return tie ? null : best;
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) {
            if (v == value) {
                return true;
            }
        }

        return false;
    }

    static String normalise(String s) {
        String n = s.toLowerCase(Locale.ROOT).replace("(r)", " ").replace("(tm)", " ");
        int slash = n.indexOf('/'); // "/PCIe/SSE2" on NVIDIA

        if (slash >= 0) {
            n = n.substring(0, slash);
        }

        return n.replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static final Set<String> STOP_WORDS = Set.of("nvidia", "amd", "ati", "intel", "graphics", "gpu", "laptop",
            "radeon", "geforce", "corporation", "technologies", "inc", "series", "opengl", "engine", "the");

    private static Set<String> tokens(String normalised) {
        Set<String> set = new HashSet<>();

        for (String t : normalised.split(" ")) {
            if (!t.isEmpty() && !STOP_WORDS.contains(t)) {
                set.add(t);
            }
        }

        return set;
    }
}
