package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.collision.CollisionLoader;
import com.temog.notminelegacy.buildingbridges.collision.CollisionSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Global, data-driven sound override for hurt and death sounds.
 * Targets LivingEntity because getHurtSound and getDeathSound are declared there.
 *
 * getAmbientSound() is NOT declared in LivingEntity — it is in Mob.
 * That override lives in CollisionAmbientSoundMixin instead.
 *
 * Supported slots: "hurt", "death". See CollisionAmbientSoundMixin for "ambient".
 */
@Mixin(LivingEntity.class)
public abstract class CollisionSoundOverrideMixin {

    @Inject(method = "getHurtSound", at = @At("RETURN"), cancellable = true)
    private void bb$overrideHurtSound(DamageSource damageSource, CallbackInfoReturnable<SoundEvent> cir) {
        CollisionSpec spec = CollisionLoader.getByCanonical(((LivingEntity)(Object)this).getType());
        if (spec == null || spec.soundOverrides == null) return;
        ResourceLocation rl = spec.soundOverrides.get("hurt");
        if (rl == null) return;
        SoundEvent override = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (override != null) cir.setReturnValue(override);
    }

    @Inject(method = "getDeathSound", at = @At("RETURN"), cancellable = true)
    private void bb$overrideDeathSound(CallbackInfoReturnable<SoundEvent> cir) {
        CollisionSpec spec = CollisionLoader.getByCanonical(((LivingEntity)(Object)this).getType());
        if (spec == null || spec.soundOverrides == null) return;
        ResourceLocation rl = spec.soundOverrides.get("death");
        if (rl == null) return;
        SoundEvent override = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (override != null) cir.setReturnValue(override);
    }
}
