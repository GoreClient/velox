package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.Block;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

// A worker thread that builds chunks keeps the size of the block it draws to itself.
@Mixin(Block.class)
public abstract class BlockShapeMixin implements BlockThreads.Shaped {
    @Shadow protected double minX, minY, minZ, maxX, maxY, maxZ;
    @Unique private double[] velox$default;
    @Unique private volatile int velox$number;

    @Override public double[] velox$default() { return this.velox$default; }
    @Override public int velox$number() { return this.velox$number; }
    @Override public void velox$remember(int number) {
        double x0 = this.minX, y0 = this.minY, z0 = this.minZ, x1 = this.maxX, y1 = this.maxY, z1 = this.maxZ;
        // A few blocks only get their real size here (the end portal frame), and the game calls it for every item it draws.
        ((Block) (Object) this).resetShape();
        this.velox$default = new double[] {this.minX, this.minY, this.minZ, this.maxX, this.maxY, this.maxZ};
        this.minX = x0;
        this.minY = y0;
        this.minZ = z0;
        this.maxX = x1;
        this.maxY = y1;
        this.maxZ = z1;
        this.velox$number = number;
    }

    @Inject(method = "init()V", at = @At("RETURN"))
    private static void velox$rememberAll(CallbackInfo ci) {
        BlockThreads.rememberAll();
    }

    @Inject(method = "setShape(FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void velox$setShape(float x0, float y0, float z0, float x1, float y1, float z1, CallbackInfo ci) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        if (own != null) {
            own[0] = x0;
            own[1] = y0;
            own[2] = z0;
            own[3] = x1;
            own[4] = y1;
            own[5] = z1;
            ci.cancel();
        }
    }

    @Redirect(method = {"getMinX()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;minX:D", opcode = Opcodes.GETFIELD))
    private double velox$minX(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.minX : own[0];
    }

    @Redirect(method = {"getMinY()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;minY:D", opcode = Opcodes.GETFIELD))
    private double velox$minY(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.minY : own[1];
    }

    @Redirect(method = {"getMinZ()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;minZ:D", opcode = Opcodes.GETFIELD))
    private double velox$minZ(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.minZ : own[2];
    }

    @Redirect(method = {"getMaxX()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;maxX:D", opcode = Opcodes.GETFIELD))
    private double velox$maxX(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.maxX : own[3];
    }

    @Redirect(method = {"getMaxY()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;maxY:D", opcode = Opcodes.GETFIELD))
    private double velox$maxY(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.maxY : own[4];
    }

    @Redirect(method = {"getMaxZ()D", "shouldRenderFace(Lnet/minecraft/world/WorldView;IIII)Z"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/Block;maxZ:D", opcode = Opcodes.GETFIELD))
    private double velox$maxZ(Block block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? this.maxZ : own[5];
    }
}
*///?}
