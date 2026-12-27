// Modified by Velox (a fork of Celeritas), 2026-12-17: adds the -Dvelox.noGlGet and -Dvelox.allocMeter lines when those switches are used; round 3 adds the mirror's counts to the noGlGet line and lines from optional features (VeloxDebugLines).
package org.taumc.celeritas.impl.debug;

import it.unimi.dsi.fastutil.Pair;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import org.taumc.celeritas.impl.Celeritas;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.ornithe.VeloxFrameStats;
import org.taumc.velox.ornithe.VeloxGlReadback;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

public class CeleritasDebugStrings {
    public static List<Pair<String, Integer>> getStringsToRender() {
        List<Pair<String, Integer>> stringsToRender = new ArrayList<>();

        stringsToRender.add(Pair.of(getNativeMemoryString(), -1));
        stringsToRender.add(Pair.of("", -1));

        stringsToRender.add(Pair.of("%s Renderer (%s)".formatted("Velox", Celeritas.VERSION), 0xFF55FF55));

        // Velox: checks and mismatches of -Dvelox.noGlGet (no line when it is off)
        String readbackLine = VeloxGlReadback.debugLine();

        if (readbackLine != null) {
            stringsToRender.add(Pair.of(readbackLine, -1));
        }

        // Velox: render-thread bytes per frame with -Dvelox.allocMeter (no line when it is off)
        String allocLine = VeloxFrameStats.debugLine();

        if (allocLine != null) {
            stringsToRender.add(Pair.of(allocLine, -1));
        }

        // Velox round 3: lines from optional features that are switched on (none by default)
        VeloxDebugLines.forEach(line -> stringsToRender.add(Pair.of(line, -1)));
        stringsToRender.add(Pair.of("", -1));

        var renderer = CeleritasWorldRenderer.instanceNullable();

        if (renderer != null) {
            renderer.getDebugStrings().forEach(str -> stringsToRender.add(Pair.of(str, -1)));
        }

        return stringsToRender;
    }

    private static String getNativeMemoryString() {
        return "Off-Heap: +" + MathUtil.toMib(getNativeMemoryUsage()) + "MB";
    }

    private static long getNativeMemoryUsage() {
        return ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed() + NativeBuffer.getTotalAllocated();
    }
}
