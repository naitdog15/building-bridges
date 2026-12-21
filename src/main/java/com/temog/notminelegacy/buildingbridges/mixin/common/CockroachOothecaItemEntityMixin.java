package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class CockroachOothecaItemEntityMixin {
    @org.spongepowered.asm.mixin.Unique
    private static final int PLANT_RETRY_INTERVAL = 10;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$plantAlexsMobsOothecaWhenValid(CallbackInfo ci) {
        ItemEntity item = (ItemEntity) (Object) this;
        // Spawn-time planting is handled by EntityJoinLevelEvent; this tick path only covers an
        // ootheca that lands somewhere valid later. Re-trying the site scan every tick per item
        // was wasted work, so retry every PLANT_RETRY_INTERVAL ticks, staggered by entity id.
        if ((item.tickCount + item.getId()) % PLANT_RETRY_INTERVAL != 0
                || !(item.level() instanceof ServerLevel serverLevel)
                || !CockroachOothecaHelper.isAlexsMobsOotheca(item.getItem())
                || !CockroachConfig.bridgeEnabled()) {
            return;
        }

        if (CockroachOothecaHelper.tryPlantDroppedOotheca(serverLevel, item)) {
            ci.cancel();
        }
    }
}
