package org.taumc.velox.ornithe.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the caches behind -Dvelox.textCache, called from
// the "textcache" mixins. Render thread only. Names: Feather 1.8.9.

//? if >=1.8 {
/*import com.google.common.collect.Ordering;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.scoreboard.team.AbstractTeam;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.Text;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.gui.DrawRecording;
import org.taumc.velox.gui.RecordedPanel;
import org.taumc.velox.text.TextCacheEntry;
import org.taumc.velox.text.TextCacheStats;
import org.taumc.velox.text.TextSlots;
import org.taumc.velox.text.TextStamps;

import java.util.List;

public final class VeloxTextCache {
    public static final boolean VERIFY = VeloxFrontendTuning.TEXT_CACHE == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final long MAX_AGE = VeloxFrontendTuning.TEXT_CACHE_MAX_AGE_MS * 1_000_000L;
    private static final TextCacheStats STATS = TextCacheStats.create("textCache");
    // Marks a player's nametag key, so a player and a non-player with the same other keys never share an entry.
    private static final Object PLAYER_KEY = new Object();

    static {
        VeloxDebugLines.register(STATS::debugLine);
    }

    private VeloxTextCache() {
    }

    // ---- nametags (EntityRenderer / LivingEntityRenderer.renderNameTag): entity.getDisplayName().getFormattedString()

    private static TextCacheEntry pendingName;
    private static String pendingVanillaName;

    // * Wraps {@code entity.getDisplayName()}: on a hit returns the component vanilla built last time (so nothing is
    //      * allocated), and remembers the entry for the {@code getFormattedString()} call that follows.
    public static Text displayName(Entity entity, Operation<Text> original) {
        if (!(entity instanceof TextSlots)) {
            return original.call(entity); // the slot mixin didn't apply: no cache
        }

        TextCacheEntry entry = ((TextSlots) entity).velox$textSlot(TextSlots.NAME);
        Object k0, k1, k2, k3;

        if (entity instanceof PlayerEntity) {
            // A player's name tag is the team prefix + profile name + suffix (the profile name never changes).
            AbstractTeam team = ((PlayerEntity) entity).getScoreboardTeam();
            k0 = PLAYER_KEY;
            k1 = team;
            k2 = team instanceof Team ? ((Team) team).getPrefix() : null;
            k3 = team instanceof Team ? ((Team) team).getSuffix() : null;
        } else {
            // Other entities show their custom name (a String replaced, never changed, by metadata packets). Some
            // (villagers) add their team's prefix and suffix; a non-player's team is looked up by its UUID string,
            // which would allocate, so any team change refreshes them instead.
            k0 = entity.getCustomName();
            k1 = TextStamps.teamsToken();
            k2 = k3 = null;
        }

        long now = System.nanoTime();
        pendingVanillaName = null;

        if (entry.payload != null && entry.text != null && entry.matches(k0, k1, k2, k3, now, MAX_AGE)) {
            STATS.hit();
            pendingName = entry;

            if (VERIFY) {
                pendingVanillaName = original.call(entity).getFormattedString();
            }

            return (Text) entry.payload;
        }

        STATS.miss();
        Text text = original.call(entity);
        entry.reset(k0, k1, k2, k3, now);
        entry.payload = text;
        pendingName = entry;
        return text;
    }

    // Wraps the {@code getFormattedString()} on the nametag component: the cached string on a hit.
    public static String nameFormatted(Text text, Operation<String> original) {
        TextCacheEntry entry = pendingName;

        if (entry == null || entry.payload != text) {
            return original.call(text);
        }

        pendingName = null;

        if (entry.text == null) {
            return entry.text = original.call(text);
        }

        if (VERIFY && pendingVanillaName != null) {
            String vanilla = pendingVanillaName;
            pendingVanillaName = null;

            if (!STATS.check("nametag", entry.text, vanilla)) {
                entry.invalidate();
            }

            return vanilla;
        }

        return entry.text;
    }

    // ---- below-name score (PlayerRenderer.m_1456877): score + " " + objective.getDisplayName()

    private static final StringBuilder BELOW_NAME_BUILDER = new StringBuilder(64);
    private static Entity belowNameEntity;

    public static void beginBelowName(Entity player) {
        belowNameEntity = player;
    }

    public static void endBelowName() {
        belowNameEntity = null;
    }

    // Wraps {@code new StringBuilder()}: hands out one reused builder while a below-name label is being built.
    public static StringBuilder belowNameBuilder(Operation<StringBuilder> original) {
        if (belowNameEntity == null) {
            return original.call();
        }

        BELOW_NAME_BUILDER.setLength(0);
        return BELOW_NAME_BUILDER;
    }

    // Wraps {@code toString()}: the cached string when its characters are the same (an exact check), else a new one.
    public static String belowNameString(StringBuilder builder, Operation<String> original) {
        Entity entity = belowNameEntity;

        if (builder != BELOW_NAME_BUILDER || !(entity instanceof TextSlots)) {
            return original.call(builder);
        }

        TextCacheEntry entry = ((TextSlots) entity).velox$textSlot(TextSlots.BELOW_NAME);
        String cached = entry.text;

        if (cached != null && cached.contentEquals(builder)) {
            STATS.hit();
            return cached;
        }

        STATS.miss();
        return entry.text = original.call(builder);
    }

    // ---- chat (ChatGui.render): message.getText().getFormattedString()

    private static TextSlots pendingChatLine;

    public static Text chatText(Object message, Operation<Text> original) {
        pendingChatLine = message instanceof TextSlots ? (TextSlots) message : null;
        return original.call(message);
    }

    public static String chatFormatted(Text text, Operation<String> original) {
        TextSlots line = pendingChatLine;
        pendingChatLine = null;
        return line == null ? original.call(text) : formattedByIdentity(line.velox$textSlot(TextSlots.NAME), text, original, "chat line");
    }

    // The formatted string of a component that vanilla never changes after building it, cached by the component's identity.
    private static String formattedByIdentity(TextCacheEntry entry, Text text, Operation<String> original, String what) {
        long now = System.nanoTime();

        if (entry.text != null && entry.matches(text, null, null, null, now, MAX_AGE)) {
            STATS.hit();

            if (VERIFY) {
                String vanilla = original.call(text);

                if (!STATS.check(what, entry.text, vanilla)) {
                    entry.invalidate();
                }

                return vanilla;
            }

            return entry.text;
        }

        STATS.miss();
        entry.reset(text, null, null, null, now);
        return entry.text = original.call(text);
    }

    // ---- tab list (PlayerTabOverlay.render)

    private static List<?> tabSorted;
    private static Object tabSortedSource;
    private static Object tabSortedOrdering;
    private static int tabSortedStamp;
    private static long tabSortedAt;

    // Wraps {@code PLAYER_ORDERING.sortedCopy(onlinePlayers)}: re-sorts only when the tab list or teams changed.
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List tabSorted(Ordering ordering, Iterable players, Operation<List> original) {
        long now = System.nanoTime();
        int stamp = TextStamps.players();

        if (tabSorted != null && tabSortedSource == players && tabSortedOrdering == ordering && tabSortedStamp == stamp
                && now - tabSortedAt < MAX_AGE) {
            STATS.hit();

            if (VERIFY) {
                List vanilla = original.call(ordering, players);

                if (!STATS.check("tab list order", tabSorted, vanilla)) {
                    tabSorted = null;
                }

                return vanilla;
            }

            return tabSorted;
        }

        STATS.miss();
        List sorted = original.call(ordering, players);
        tabSorted = sorted;
        tabSortedSource = players;
        tabSortedOrdering = ordering;
        tabSortedStamp = stamp;
        tabSortedAt = now;
        return sorted;
    }

    // Wraps {@code this.getDisplayName(info)}: cached per entry, keyed by its display name, team, prefix and suffix.
    public static String tabName(Object overlay, PlayerInfo info, Operation<String> original) {
        if (!((Object) info instanceof TextSlots)) {
            return original.call(overlay, info);
        }

        TextCacheEntry entry = ((TextSlots) (Object) info).velox$textSlot(TextSlots.NAME);
        Team team = info.getTeam();
        Object k0 = info.getDisplayName();
        Object k2 = team != null ? team.getPrefix() : null;
        Object k3 = team != null ? team.getSuffix() : null;
        long now = System.nanoTime();

        if (entry.text != null && entry.matches(k0, team, k2, k3, now, MAX_AGE)) {
            STATS.hit();

            if (VERIFY) {
                String vanilla = original.call(overlay, info);

                if (!STATS.check("tab name", entry.text, vanilla)) {
                    entry.invalidate();
                }

                return vanilla;
            }

            return entry.text;
        }

        STATS.miss();
        entry.reset(k0, team, k2, k3, now);
        return entry.text = original.call(overlay, info);
    }

    private static final TextCacheEntry TAB_HEADER = new TextCacheEntry();
    private static final TextCacheEntry TAB_FOOTER = new TextCacheEntry();

    // Wraps the header's and footer's {@code getFormattedString()}; other components go straight to vanilla.
    public static String tabFormatted(Text text, Text header, Text footer, Operation<String> original) {
        if (text == header) {
            return formattedByIdentity(TAB_HEADER, text, original, "tab header");
        }

        if (text == footer) {
            return formattedByIdentity(TAB_FOOTER, text, original, "tab footer");
        }

        return original.call(text);
    }

    private static final SplitCache SPLIT_HEADER = new SplitCache();
    private static final SplitCache SPLIT_FOOTER = new SplitCache();

    private static final class SplitCache {
        String source;
        int width;
        List<?> lines;
    }

    // Wraps {@code textRenderer.split(formattedHeaderOrFooter, width)}: cached while the string (by identity) and width are the same.
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List tabSplit(TextRenderer renderer, String text, int width, Operation<List> original) {
        // In verify mode the header and footer strings are vanilla's fresh copies, so match them by value there.
        SplitCache cache = sameString(text, TAB_HEADER.text) ? SPLIT_HEADER : sameString(text, TAB_FOOTER.text) ? SPLIT_FOOTER : null;

        if (cache == null) {
            return original.call(renderer, text, width);
        }

        if (cache.lines != null && sameString(cache.source, text) && cache.width == width) {
            STATS.hit();

            if (VERIFY) {
                List vanilla = original.call(renderer, text, width);

                if (!STATS.check("tab header/footer lines", cache.lines, vanilla)) {
                    cache.lines = null;
                }

                return vanilla;
            }

            return cache.lines;
        }

        STATS.miss();
        List lines = original.call(renderer, text, width);
        cache.source = text;
        cache.width = width;
        cache.lines = lines;
        return lines;
    }

    private static boolean sameString(String a, String b) {
        return a == b || (VERIFY && a != null && a.equals(b));
    }

    // ---- sidebar (GameGui.renderScoreboardObjective): record vanilla's fill/text calls once, replay them

    private static final RecordedPanel SIDEBAR = new RecordedPanel();
    private static boolean sidebarChecking;
    private static TextRenderer sidebarRenderer;
    private static final DrawRecording.Sink SIDEBAR_SINK = new DrawRecording.Sink() {
        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            GuiElement.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void text(String text, int x, int y, int color) {
            sidebarRenderer.draw(text, x, y, color);
        }
    };

    // * At the start of the sidebar: true when it was drawn from the recording (the caller then cancels vanilla's
    //      * method); false when vanilla should draw it, recording the calls (on a miss, or every frame in verify mode).
    public static boolean sidebarBegin(TextRenderer renderer, Object objective, int width, int height) {
        long now = System.nanoTime();
        int stamp = TextStamps.scoreboard();
        sidebarChecking = false;
        sidebarStamp = stamp;

        if (SIDEBAR.canReplay(objective, width, height, stamp, now, MAX_AGE)) {
            STATS.hit();

            if (VERIFY) {
                sidebarChecking = true;
                SIDEBAR.beginRecording();
                return false;
            }

            sidebarRenderer = renderer;
            SIDEBAR.cached().replay(SIDEBAR_SINK);
            sidebarRenderer = null;
            return true;
        }

        STATS.miss();
        SIDEBAR.beginRecording();
        return false;
    }

    // The scoreboard stamp read before vanilla reads the scoreboard, so a change during the frame makes the next one record.
    private static int sidebarStamp;

    // At the normal end of vanilla's sidebar method.
    public static void sidebarEnd(Object objective, int width, int height) {
        if (sidebarChecking) {
            sidebarChecking = false;
            String difference = SIDEBAR.finishCheck();
            STATS.check("sidebar draw calls", "the same", difference == null ? "the same" : difference);
            return;
        }

        SIDEBAR.finishRecording(objective, width, height, sidebarStamp, System.nanoTime());
    }

    // Wraps {@code fill(...)} in the sidebar method: records it when recording.
    public static void sidebarFill(int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        DrawRecording recording = SIDEBAR.recording();

        if (recording != null) {
            recording.fill(x1, y1, x2, y2, color);
        }

        original.call(x1, y1, x2, y2, color);
    }

    // Wraps {@code textRenderer.draw(text, x, y, color)} in the sidebar method: records it when recording.
    public static int sidebarText(TextRenderer renderer, String text, int x, int y, int color, Operation<Integer> original) {
        DrawRecording recording = SIDEBAR.recording();

        if (recording != null) {
            recording.text(text, x, y, color);
        }

        return original.call(renderer, text, x, y, color);
    }
}
*///?}
