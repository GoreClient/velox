package org.taumc.velox.platform;

import java.util.Locale;

/** The operating system the game runs on, as far as driver rules care. Velox, 2026-12-17. */
public enum HostOs {
    WINDOWS,
    MACOS,
    LINUX,
    OTHER;

    private static final HostOs CURRENT = fromName(System.getProperty("os.name", ""));

    public static HostOs current() {
        return CURRENT;
    }

    public static HostOs fromName(String osName) {
        String name = osName.toLowerCase(Locale.ROOT);

        if (name.startsWith("windows")) {
            return WINDOWS;
        } else if (name.startsWith("mac") || name.startsWith("darwin")) {
            return MACOS;
        } else if (name.contains("linux") || name.contains("bsd")) {
            return LINUX;
        }

        return OTHER;
    }
}
