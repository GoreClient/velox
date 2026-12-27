package org.taumc.celeritas.impl.extensions;

//? if <1.8
import com.mojang.blaze3d.vertex.Tessellator;

public interface BlockRendererExtension {
    //? if <1.8
    void velox$drawInto(Tessellator tesselator);
}
