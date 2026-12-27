package org.taumc.celeritas.mixin.features.solidsprites;

//? if >=1.7 <1.8 {
/*import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.resource.manager.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.SolidSprites;

import java.util.Map;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-24: maps the block atlas once it is laid out.
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasMixin {
    @Shadow
    @Final
    private Map sprites;

    @Shadow
    @Final
    private int type;

    @Inject(method = "loadAndStitch(Lnet/minecraft/client/resource/manager/ResourceManager;)V", at = @At("HEAD"))
    private void velox$forgetSolidSprites(ResourceManager manager, CallbackInfo ci) {
        if (this.type == 0) SolidSprites.publish(null);
    }

    @Inject(method = "loadAndStitch(Lnet/minecraft/client/resource/manager/ResourceManager;)V", at = @At("RETURN"))
    private void velox$mapSolidSprites(ResourceManager manager, CallbackInfo ci) {
        if (this.type != 0 || !SolidSprites.ENABLED) return;
        int width = 0, height = 0, cell = Integer.MAX_VALUE;
        for (Object value : this.sprites.values()) {
            TextureAtlasSprite s = (TextureAtlasSprite) value;
            // The atlas sides are powers of two; the game keeps them only as UVs.
            if (width == 0) {
                width = velox$side((s.getX() + s.getWidth()) / s.getUMax());
                height = velox$side((s.getY() + s.getHeight()) / s.getVMax());
            }
            cell = Math.min(cell, Integer.lowestOneBit(s.getX() | s.getY() | s.getWidth() | s.getHeight()));
        }
        if (width <= 0 || height <= 0) return;
        SolidSprites map = new SolidSprites(width, height, Math.max(4, cell));
        int solid = 0;
        for (Object value : this.sprites.values()) {
            TextureAtlasSprite s = (TextureAtlasSprite) value;
            if (((SolidSprites.Source) s).velox$isSolid()) {
                map.add(s.getX(), s.getY(), s.getWidth(), s.getHeight());
                solid++;
            }
        }
        SolidSprites.publish(map);
        System.out.println("Velox: " + solid + " of " + this.sprites.size() + " block sprites are solid, atlas "
                + width + "x" + height + ", grid " + Math.max(4, cell));
    }

    @org.spongepowered.asm.mixin.Unique
    private static int velox$side(float pixels) {
        return Integer.highestOneBit(Math.round(pixels * 1.25F));
    }
}
*///?}
