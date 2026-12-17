package com.temog.notminelegacy.buildingbridges.mixin.nuclear.weave;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ActiveRegistries;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ControllerCtx;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveCtxHolder;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Gives a Create Nuclear reactor controller the weave's state ({@link ControllerCtx}). {@code tick()} advances it once
 * per server tick and binds it to the thread for the length of the tick, so the heat calculation and the leak read
 * the right controller; {@code write}/{@code read} save and load it under {@code bb_weave} (never into a client
 * packet). The controller class does not declare {@code setRemoved}, so removal is noticed by the registry instead.
 */
@Pseudo
@Mixin(targets = "net.nuclearteam.createnuclear.content.multiblock.controller.ReactorControllerBlockEntity", remap = false)
public abstract class ReactorControllerStateMixin implements WeaveCtxHolder {
    @Shadow
    private boolean isExploding;

    @Unique
    private ControllerCtx buildingbridges$ctx;

    @Override
    public ControllerCtx buildingbridges$weaveCtx() {
        return buildingbridges$ctx;
    }

    @Inject(method = "tick()V", at = @At("HEAD"), remap = false, require = 0)
    private void buildingbridges$tickStart(CallbackInfo ci) {
        // Whatever an earlier tick left bound (a controller tick that threw) is dropped first.
        ControllerCtx.bind(null);
        BlockEntity self = (BlockEntity) (Object) this;
        Level level = self.getLevel();
        if (!WeaveGate.active() || level == null || level.isClientSide || isExploding) {
            return;
        }
        if (buildingbridges$ctx == null) {
            buildingbridges$ctx = new ControllerCtx();
        }
        ActiveRegistries.registerController(self);
        buildingbridges$ctx.advance(self, level);
        ControllerCtx.bind(buildingbridges$ctx);
    }

    @Inject(method = "tick()V", at = @At("RETURN"), remap = false, require = 0)
    private void buildingbridges$tickEnd(CallbackInfo ci) {
        ControllerCtx.bind(null);
    }

    @Inject(method = "write(Lnet/minecraft/nbt/CompoundTag;Z)V", at = @At("TAIL"), remap = false, require = 0)
    private void buildingbridges$write(CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket && buildingbridges$ctx != null) {
            tag.put(ControllerCtx.NBT_KEY, buildingbridges$ctx.save());
        }
    }

    @Inject(method = "read(Lnet/minecraft/nbt/CompoundTag;Z)V", at = @At("TAIL"), remap = false, require = 0)
    private void buildingbridges$read(CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket && tag.contains(ControllerCtx.NBT_KEY, Tag.TAG_COMPOUND)) {
            if (buildingbridges$ctx == null) {
                buildingbridges$ctx = new ControllerCtx();
            }
            buildingbridges$ctx.load(tag.getCompound(ControllerCtx.NBT_KEY));
        }
    }
}
