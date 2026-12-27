package org.taumc.velox.ornithe.mixin;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.frontend.VeloxMixinList;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Applies Velox's optional front-end mixins ({@code mixins.velox.json}). The config lists them under
 * {@code "veloxMixins"} rather than {@code "client"}, and this plugin hands Mixin only the ones whose feature switch is
 * on and whose class exists for the Minecraft version being built (Velox's features are 1.8.9-only; on the older
 * versions the classes are empty and never built). So:
 * <ul>
 *     <li>a feature whose {@code -Dvelox.*} switch is off is not applied at all: vanilla's bytecode stays as it was;</li>
 *     <li>deleting a feature's entries from the json drops it, as does deleting its mixin classes;</li>
 *     <li>the config is not required, so a mixin that fails to apply is logged instead of stopping the game.</li>
 * </ul>
 * Uses no Minecraft names, so it is the same for every Stonecutter version.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-17.</p>
 */
public class VeloxMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final String CONFIG = "/mixins.velox.json";

    private String mixinPackage = "";

    @Override
    public void onLoad(String mixinPackage) {
        this.mixinPackage = mixinPackage == null ? "" : mixinPackage;
    }

    @Override
    public String getRefMapperConfig() {
        return "";
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        String json = readConfig();

        if (json == null) {
            LOGGER.warn("Velox: {} not found; no Velox front-end mixins applied", CONFIG);
            return Collections.emptyList();
        }

        String base = "/" + this.mixinPackage.replace('.', '/') + "/";
        VeloxMixinList.Selection selection = VeloxMixinList.select(VeloxMixinList.parse(json),
                VeloxFrontendTuning::mixinFeatureEnabled,
                entry -> VeloxMixinPlugin.class.getResource(base + entry.replace('.', '/') + ".class") != null);

        String summary = selection.summary();

        if (summary != null) {
            LOGGER.info(summary);
        }

        return selection.applied;
    }

    private static String readConfig() {
        try (InputStream in = VeloxMixinPlugin.class.getResourceAsStream(CONFIG)) {
            if (in == null) {
                return null;
            }

            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;

            while ((n = in.read(buffer)) > 0) {
                bytes.write(buffer, 0, n);
            }

            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Velox: could not read " + CONFIG, e);
            return null;
        }
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
