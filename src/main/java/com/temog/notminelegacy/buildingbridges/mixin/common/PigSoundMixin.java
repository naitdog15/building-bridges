package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.VariantSoundHelper;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.animal.Pig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Overrides pig sounds for warm/cold VB variants.
 * Warm pigs get a higher-pitched oink; cold pigs get a deeper oink.
 */
@Mixin(Pig.class)
public abstract class PigSoundMixin {

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$variantAmbient(CallbackInfoReturnable<SoundEvent> cir) {
        String type = VariantSoundHelper.getVariantType((Pig) (Object) this);
        if ("warm".equals(type))      cir.setReturnValue(VariantSoundRegistry.PIG_WARM_AMBIENT.get());
        else if ("cold".equals(type)) cir.setReturnValue(VariantSoundRegistry.PIG_COLD_AMBIENT.get());
    }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$variantHurt(DamageSource src, CallbackInfoReturnable<SoundEvent> cir) {
        String type = VariantSoundHelper.getVariantType((Pig) (Object) this);
        if ("warm".equals(type))      cir.setReturnValue(VariantSoundRegistry.PIG_WARM_HURT.get());
        else if ("cold".equals(type)) cir.setReturnValue(VariantSoundRegistry.PIG_COLD_HURT.get());
    }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$variantDeath(CallbackInfoReturnable<SoundEvent> cir) {
        String type = VariantSoundHelper.getVariantType((Pig) (Object) this);
        if ("warm".equals(type))      cir.setReturnValue(VariantSoundRegistry.PIG_WARM_DEATH.get());
        else if ("cold".equals(type)) cir.setReturnValue(VariantSoundRegistry.PIG_COLD_DEATH.get());
    }
}
