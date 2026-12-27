package org.taumc.velox.text;

/**
 * Implemented (through mixins) by the vanilla objects that carry cached text: entities (slot 0 nametag, slot 1
 * below-name score), chat lines and tab-list entries (slot 0). Entries are created on first use and live as long as
 * their object.
 *
 * <p>Velox is a fork of Celeritas (LGPL-3.0). Added by Velox, 2026-12-17 (round 3, {@code -Dvelox.textCache}).</p>
 */
public interface TextSlots {
    /** Slot for a nametag or a chat or tab-list line. */
    int NAME = 0;
    /** Slot for the score drawn under a player's name. */
    int BELOW_NAME = 1;

    /** The entry in {@code slot} (0 or 1), created on first use. */
    TextCacheEntry velox$textSlot(int slot);

    /** Holds the two entries for a {@link TextSlots} implementation; a mixin keeps one in a field. */
    final class Holder {
        private TextCacheEntry first;
        private TextCacheEntry second;

        public TextCacheEntry get(int slot) {
            if (slot == 0) {
                TextCacheEntry e = this.first;
                return e != null ? e : (this.first = new TextCacheEntry());
            }

            TextCacheEntry e = this.second;
            return e != null ? e : (this.second = new TextCacheEntry());
        }
    }
}
