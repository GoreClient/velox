package org.taumc.velox.pacing;

/**
 * Which FPS cap applies right now, and whether to render at all (plan B4, cpu-frame #7). A laptop's CPU and iGPU share
 * one power budget, so frames nobody looks at (menus, a window in the background, a minimised game) steal turbo from
 * the frames that matter. Pure; the front end supplies the window state. Velox (a fork of Celeritas, LGPL-3.0),
 * 2026-12-17.
 */
public final class PowerPolicy {
    private PowerPolicy() {
    }

    public enum Reason {
        NONE("none"),
        USER("FPS setting"),
        REFRESH_MULTIPLE("refresh multiple"),
        BATTERY("on battery"),
        MENU("menu or pause"),
        UNFOCUSED("unfocused"),
        MINIMISED("minimised");

        private final String displayName;

        Reason(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return this.displayName;
        }
    }

    /**
     * Caps in FPS; 0 turns a rule off.
     *
     * @param menuFps                 with no world loaded or the pause menu open (not inventories: PvP players use
     *                                them mid-fight)
     * @param unfocusedFps            when another window has focus
     * @param minimisedFps            when minimised and still rendering
     * @param skipRenderWhenMinimised whether to skip the world and HUD while minimised (ticking goes on)
     * @param batteryRefreshMultiple  on battery, cap at this many times the refresh rate
     * @param batteryFps              on battery when the refresh rate is unknown
     * @param refreshMultiple         always cap at this many times the refresh rate (the "esports cap")
     */
    public record Settings(int menuFps, int unfocusedFps, int minimisedFps, boolean skipRenderWhenMinimised,
                           int batteryRefreshMultiple, int batteryFps, int refreshMultiple) {
    }

    /**
     * @param userFps     the game's own frame limit, 0 when unlimited
     * @param refreshRate the monitor's refresh rate in Hz, 0 when unknown
     */
    public record State(boolean focused, boolean minimised, boolean menuOrPaused, boolean onBattery, int refreshRate,
                        int userFps) {
    }

    public record Decision(int fpsCap, boolean skipRender, Reason reason) {
    }

    public static Decision decide(Settings settings, State state) {
        int cap = Math.max(0, state.userFps());
        Reason reason = cap > 0 ? Reason.USER : Reason.NONE;

        int refresh = state.refreshRate() > 0 ? state.refreshRate() : 0;

        if (settings.refreshMultiple() > 0 && refresh > 0) {
            int c = refresh * settings.refreshMultiple();

            if (lower(c, cap)) {
                cap = c;
                reason = Reason.REFRESH_MULTIPLE;
            }
        }

        if (state.onBattery() && settings.batteryRefreshMultiple() > 0) {
            int c = refresh > 0 ? refresh * settings.batteryRefreshMultiple() : settings.batteryFps();

            if (lower(c, cap)) {
                cap = c;
                reason = Reason.BATTERY;
            }
        }

        if (state.menuOrPaused() && lower(settings.menuFps(), cap)) {
            cap = settings.menuFps();
            reason = Reason.MENU;
        }

        if (!state.focused() && lower(settings.unfocusedFps(), cap)) {
            cap = settings.unfocusedFps();
            reason = Reason.UNFOCUSED;
        }

        boolean skipRender = false;

        if (state.minimised()) {
            skipRender = settings.skipRenderWhenMinimised();

            if (lower(settings.minimisedFps(), cap)) {
                cap = settings.minimisedFps();
                reason = Reason.MINIMISED;
            }
        }

        return new Decision(cap, skipRender, reason);
    }

    /** Whether candidate {@code c} (0 = rule off) is a tighter cap than {@code cap} (0 = uncapped). */
    private static boolean lower(int c, int cap) {
        return c > 0 && (cap == 0 || c < cap);
    }
}
