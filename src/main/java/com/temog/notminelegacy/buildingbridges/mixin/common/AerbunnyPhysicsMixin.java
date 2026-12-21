package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.config.toggle.AerbunnyOverhaulToggle;
import com.temog.notminelegacy.noaddedsugar.config.NoAddedSugarConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Gives Aerbunnies a higher ground hop and a slow jellyfish-style float on descent.
 *
 * <p>Adults: jumpFromGround → Y×1.4; travel descent → Y×0.62.
 * <p>Babies:  jumpFromGround → Y×1.6 (bouncier); travel descent → Y×0.78
 *             (weaker float — they don't hang in the air as long as adults).
 *
 * Uses a cached class reference so the hot path after first Aerbunny encounter is a
 * single isInstance() check rather than a registry lookup.
 */
@Mixin(LivingEntity.class)
public abstract class AerbunnyPhysicsMixin {

    private static final ResourceLocation AERBUNNY_KEY = new ResourceLocation("aether", "aerbunny");

    @Unique private static volatile Class<?> buildingbridges$aerbunnyClass;

    // Stable UUID for the baby speed reduction attribute modifier.
    @Unique private static final UUID BB_BABY_AERBUNNY_SPEED =
            UUID.fromString("4e3d2c1b-bb00-4e7a-b5c2-6aeb00000001");

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$aerbunnyNoFallDamage(
            float fallDistance, float multiplier, DamageSource source,
            CallbackInfoReturnable<Boolean> cir) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        if (!buildingbridges$isAerbunny()) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        cir.setReturnValue(false);
    }

    @Inject(method = "jumpFromGround", at = @At("RETURN"))
    private void buildingbridges$aerbunnyJumpBoost(CallbackInfo ci) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        if (!buildingbridges$isAerbunny()) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        LivingEntity self = (LivingEntity)(Object)this;
        Vec3 d = self.getDeltaMovement();
        float mult = self.isBaby() ? 1.15F : 1.4F;
        self.setDeltaMovement(d.x, d.y * mult, d.z);
        // jumpFromGround() is the hook the Aerbunny AI calls for every hop (ground and mid-air).
        // LivingEntity.jump() is not injectable in Mixin 0.8.5 without a refmap — it is not
        // declared on LivingEntity and throws "could not find any targets" at runtime.
        if (!self.level().isClientSide()) {
            float pitch = 0.85F + self.level().random.nextFloat() * 0.3F;
            if (self.isBaby()) {
                self.playSound(VariantSoundRegistry.AERBUNNY_BABY_JUMP.get(), 0.18F, pitch);
            } else {
                self.playSound(VariantSoundRegistry.AERBUNNY_JUMP.get(), 0.25F, pitch);
            }
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void buildingbridges$aerbunnyBabySpeed(CallbackInfo ci) {
        if (!buildingbridges$isAerbunny()) return;
        LivingEntity self = (LivingEntity)(Object)this;
        AttributeInstance attr = self.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get() || !AerbunnyOverhaulToggle.onShared()) {
            // Bridge switched off: clear the leftover baby slowdown so the original speed returns.
            if (attr.getModifier(BB_BABY_AERBUNNY_SPEED) != null) attr.removeModifier(BB_BABY_AERBUNNY_SPEED);
            return;
        }
        boolean isBaby      = self.isBaby();
        boolean hasModifier = attr.getModifier(BB_BABY_AERBUNNY_SPEED) != null;
        if (isBaby && !hasModifier) {
            attr.addPermanentModifier(new AttributeModifier(
                    BB_BABY_AERBUNNY_SPEED, "bb_baby_aerbunny_speed",
                    -0.2, AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if (!isBaby && hasModifier) {
            attr.removeModifier(BB_BABY_AERBUNNY_SPEED);
        }
    }

    @Inject(method = "travel", at = @At("RETURN"))
    private void buildingbridges$aerbunnyFloat(Vec3 travelVector, CallbackInfo ci) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        if (!buildingbridges$isAerbunny()) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        LivingEntity self = (LivingEntity)(Object)this;
        Vec3 d = self.getDeltaMovement();
        if (d.y < -0.08) {
            // Adults float longer (0.62); babies don't hang as high or as long (0.78).
            float mult = self.isBaby() ? 0.78F : 0.62F;
            self.setDeltaMovement(d.x, d.y * mult, d.z);
        }
    }

    @Unique
    private boolean buildingbridges$isAerbunny() {
        LivingEntity self = (LivingEntity)(Object)this;
        Class<?> cached = buildingbridges$aerbunnyClass;
        if (cached != null) return cached.isInstance(self);
        if (AERBUNNY_KEY.equals(ForgeRegistries.ENTITY_TYPES.getKey(self.getType()))) {
            buildingbridges$aerbunnyClass = self.getClass();
            return true;
        }
        return false;
    }
}
