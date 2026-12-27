package org.taumc.velox.blockentity;

import java.util.List;
import java.util.function.Predicate;

/** Velox: lets the client draw all block entities of one section together instead of one by one. */
public final class BlockEntityLists {
    /** Returns true if it drew the whole list. Null when there is none. */
    @SuppressWarnings("rawtypes")
    public static Predicate drawer;

    private BlockEntityLists() {}

    @SuppressWarnings("unchecked")
    public static boolean draw(List<?> list) {
        return drawer != null && drawer.test(list);
    }
}
