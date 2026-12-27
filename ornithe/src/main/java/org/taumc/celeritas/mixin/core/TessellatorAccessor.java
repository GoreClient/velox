package org.taumc.celeritas.mixin.core;

//? if >=1.8 {
//import com.mojang.blaze3d.vertex.BufferBuilder;
//?} else
import com.mojang.blaze3d.vertex.Tessellator;
import org.spongepowered.asm.mixin.Mixin;

//? if >=1.8 {
//@Mixin(BufferBuilder.class)
//?} else
@Mixin(Tessellator.class)
public interface TessellatorAccessor {
    //? if >=1.7 <1.8 {
    /*@org.spongepowered.asm.mixin.gen.Invoker("<init>")
    static Tessellator velox$create(int size) {
        throw new AssertionError();
    }
    *///?}

    //? if <1.7 {
    @org.spongepowered.asm.mixin.gen.Accessor("f_5537920")
    static void celeritas$setTriangleMode(boolean bl) {
        throw new AssertionError();
    }

    @org.spongepowered.asm.mixin.gen.Accessor("f_5537920")
    static boolean celeritas$getTriangleMode() {
        throw new AssertionError();
    }
    //?}
}
