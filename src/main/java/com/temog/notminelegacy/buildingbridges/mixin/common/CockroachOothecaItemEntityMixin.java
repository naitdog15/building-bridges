package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class CockroachOothecaItemEntityMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$plantAlexsMobsOothecaWhenValid(CallbackInfo ci) {
        ItemEntity item = (ItemEntity) (Object) this;
        if (!(item.level() instanceof ServerLevel serverLevel)
                || !CockroachOothecaHelper.isAlexsMobsOotheca(item.getItem())) {
            return;
        }

        if (CockroachOothecaHelper.tryPlantDroppedOotheca(serverLevel, item)) {
            ci.cancel();
        }
    }
}
