package org.taumc.velox.diag;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import org.taumc.velox.VeloxPlatformTuning;

import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * GC pause telemetry for the F3 screen and the log (plan cpu-frame #5), behind {@code -Dvelox.gcTelemetry=true}. Uses
 * the standard GC MXBean notifications, read as plain {@link CompositeData} so no {@code com.sun.*} class is needed.
 * Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class GcTelemetry {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    static final String GC_NOTIFICATION = "com.sun.management.gc.notification";
    private static final long WINDOW_NANOS = 10_000_000_000L;
    /** Pauses at least this long are logged: at 144 FPS they are a visible hitch. */
    static final long LONG_PAUSE_MILLIS = 50;

    private static final GcEventLog LOG = new GcEventLog(256);
    private static boolean started;
    private static final List<String> collectors = new ArrayList<>();

    private GcTelemetry() {
    }

    public static synchronized void ensureStarted() {
        if (started || !VeloxPlatformTuning.GC_TELEMETRY) {
            return;
        }

        started = true;

        try {
            NotificationListener listener = (notification, handback) -> onNotification(notification);

            for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
                collectors.add(bean.getName());

                if (bean instanceof NotificationEmitter emitter) {
                    emitter.addNotificationListener(listener, null, null);
                }
            }

            LOGGER.info("Velox: GC telemetry on ({})", String.join(", ", collectors));
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Velox: GC telemetry unavailable", e);
        }
    }

    private static void onNotification(Notification notification) {
        GcEventLog.Event event = parse(notification, System.nanoTime());

        if (event == null) {
            return;
        }

        LOG.add(event);

        if (!event.concurrent() && event.durationMillis() >= LONG_PAUSE_MILLIS) {
            LOGGER.info("Velox GC: {} ms pause ({})", event.durationMillis(), event.collector());
        }
    }

    /** The event a GC notification describes, or null for other notifications. */
    static @Nullable GcEventLog.Event parse(Notification notification, long now) {
        if (!GC_NOTIFICATION.equals(notification.getType()) || !(notification.getUserData() instanceof CompositeData data)) {
            return null;
        }

        try {
            String name = String.valueOf(data.get("gcName"));
            Object info = data.get("gcInfo");
            long duration = 0;

            if (info instanceof CompositeData gcInfo && gcInfo.get("duration") instanceof Number n) {
                duration = n.longValue();
            }

            return new GcEventLog.Event(now, name, GcEventLog.isConcurrent(name), duration);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void appendDebugLines(List<String> lines) {
        if (!VeloxPlatformTuning.GC_TELEMETRY) {
            return;
        }

        ensureStarted();
        lines.add(LOG.summarise(System.nanoTime(), WINDOW_NANOS).describe(WINDOW_NANOS / 1_000_000_000L));
    }
}
