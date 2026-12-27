package org.taumc.velox.ornithe;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.taumc.velox.VeloxPlatformTuning;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Plugin for {@code mixins.velox-platform.json}, Velox's platform front-end hooks (startup caches, full-screen
 * extras, render scale, window and input). A mixin whose feature switch is off is not applied at all, so a feature
 * that is off cannot break the game even if its injection points are wrong. {@code -Dvelox.platformMixins.disable=A,B}
 * drops mixins by simple class name without rebuilding.
 *
 * <p>Why a config of its own rather than {@code mixins.celeritas.json}: Celeritas' plugin adds every mixin class under
 * {@code org.taumc.celeritas.mixin} by scanning the jar, so removing a json entry there would not remove the mixin.
 * Here the json list is the whole list. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.</p>
 */
public final class VeloxPlatformMixinPlugin implements IMixinConfigPlugin {
    private static final Map<String, BooleanSupplier> FEATURES = new HashMap<>();
    private static final Set<String> DISABLED = new HashSet<>();

    static {
        FEATURES.put("VeloxFancyCloudMixin", () -> !"false".equalsIgnoreCase(System.getProperty("velox.fancyCloudBatch")));
        FEATURES.put("VeloxAtlasCacheMixin", () -> VeloxPlatformTuning.ATLAS_CACHE);
        FEATURES.put("VeloxSpriteMipmapCacheMixin", () -> VeloxPlatformTuning.ATLAS_CACHE);
        FEATURES.put("VeloxModelPartAccess", () -> org.taumc.velox.VeloxFrontendTuning.POSE_LOD);
        FEATURES.put("VeloxOutlineAccess", () -> VeloxPlatformTuning.DIRECT_RENDERING || org.taumc.velox.render.RenderScale.enabled());
        FEATURES.put("VeloxDirectRenderingMixin", () -> VeloxPlatformTuning.DIRECT_RENDERING);
        FEATURES.put("VeloxDirectRenderTargetMixin", () -> VeloxPlatformTuning.DIRECT_RENDERING);
        FEATURES.put("VeloxVignetteMixin", () -> VeloxPlatformTuning.VIGNETTE_RING);
        FEATURES.put("VeloxPresentLimitMixin", () -> VeloxPlatformTuning.PRESENT_CAP > 0);
        FEATURES.put("VeloxShadedSunMixin", () -> VeloxPlatformTuning.SHADED_VIGNETTE);
        FEATURES.put("VeloxShadedViewMixin", () -> VeloxPlatformTuning.SHADED_VIGNETTE);
        FEATURES.put("VeloxShadedStateMixin", () -> VeloxPlatformTuning.SHADED_VIGNETTE);
        FEATURES.put("VeloxShadedVignetteMixin", () -> VeloxPlatformTuning.SHADED_VIGNETTE);
        FEATURES.put("VeloxVignetteReloadMixin", () -> true);
        FEATURES.put("VeloxSkyLastMixin", () -> VeloxPlatformTuning.SKY_LAST);
        FEATURES.put("VeloxSkyLastDepthMixin", () -> VeloxPlatformTuning.SKY_LAST);
        FEATURES.put("VeloxGameRendererInvoker", () -> VeloxPlatformTuning.SKY_LAST);
        FEATURES.put("VeloxRenderScaleMixin", org.taumc.velox.render.RenderScale::enabled);
        FEATURES.put("VeloxRenderScaleTargetMixin", org.taumc.velox.render.RenderScale::enabled);
        FEATURES.put("VeloxRenderScaleViewportMixin", org.taumc.velox.render.RenderScale::enabled);
        FEATURES.put("VeloxPassTimingWorldMixin", () -> VeloxPlatformTuning.TIMINGS);
        FEATURES.put("VeloxPassTimingGameRendererMixin", () -> VeloxPlatformTuning.TIMINGS);
        FEATURES.put("VeloxPassTimingBlitMixin", () -> VeloxPlatformTuning.TIMINGS);
        FEATURES.put("VeloxWindowChangeMixin", org.taumc.velox.platform.WindowTuning::enabled);
        FEATURES.put("VeloxNoErrorContextMixin", org.taumc.velox.platform.NoErrorContext::enabled);
        FEATURES.put("VeloxGpuPreferenceMixin", org.taumc.velox.platform.GpuPreference::enabled);
        FEATURES.put("VeloxDxgiPresentMixin", org.taumc.velox.platform.DxgiPresent::enabled);
        FEATURES.put("VeloxMinecraftResizeInvoker", org.taumc.velox.platform.DxgiPresent::enabled);

        String disabled = System.getProperty("velox.platformMixins.disable", "");
        Arrays.stream(disabled.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(DISABLED::add);
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);

        if (DISABLED.contains(simple)) {
            return false;
        }

        BooleanSupplier feature = FEATURES.get(simple);
        return feature == null || feature.getAsBoolean();
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
