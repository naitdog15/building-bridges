package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.collision.CollisionLoader;
import com.temog.notminelegacy.buildingbridges.collision.CollisionSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Data-driven ambient sound override for the collision system.
 * Must target Mob (not LivingEntity) because getAmbientSound() is declared in Mob —
 * Mixin 0.8.5 cannot inject into inherited methods from the parent class.
 *
 * Supported slot: "ambient". See CollisionSoundOverrideMixin for "hurt" and "death".
 */
@Mixin(Mob.class)
public abstract class CollisionAmbientSoundMixin {

    @Inject(method = "getAmbientSound", at = @At("RETURN"), cancellable = true)
    private void bb$overrideAmbientSound(CallbackInfoReturnable<SoundEvent> cir) {
        CollisionSpec spec = CollisionLoader.getByCanonical(((Mob)(Object)this).getType());
        if (spec == null || spec.soundOverrides == null) return;
        ResourceLocation rl = spec.soundOverrides.get("ambient");
        if (rl == null) return;
        SoundEvent override = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (override != null) cir.setReturnValue(override);
    }
}
