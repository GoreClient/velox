package org.taumc.velox;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Only the private 1.8.9 distribution includes this resource. Never create driver profiles at startup. */
final class VeloxExperimentalProfile {
    private VeloxExperimentalProfile() {}
    static void initialize() {} // JVM class initialization serializes all callers.

    static {
        if (!"false".equalsIgnoreCase(System.getProperty("velox.experimental"))) {
            try (InputStream stream = VeloxExperimentalProfile.class.getResourceAsStream("/velox-experimental-189.properties")) {
                if (stream != null) {
                    Properties props = new Properties();
                    props.load(stream);
                    for (String key : props.stringPropertyNames()) {
                        if (key.startsWith("velox.") && !key.startsWith("velox.nvapi")) {
                            System.getProperties().putIfAbsent(key, props.getProperty(key));
                        }
                    }
                    System.out.println("Velox: 1.8.9 experimental defaults loaded (" + props.size()
                            + "), pageMultidraw=" + System.getProperty("velox.pageMultidraw")
                            + ", gpuCulling=" + System.getProperty("velox.gpuCulling")
                            + ", cpuHiZ=" + System.getProperty("velox.cpuHiZ"));
                }
            } catch (IOException e) {
                throw new IllegalStateException("Cannot load Velox defaults", e);
            }
        }
    }
}
