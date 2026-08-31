package com.temog.notminelegacy.buildingbridges.mixin.common;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Forces {@link MobEffectInstance#isVisible()} to {@code false} for
 * {@code mixedblessings:immobilized} regardless of how the instance was constructed.
 * <p>
 * Mirrors {@code remnantstars.mixin.common.BlightEffectVisibilityMixin} exactly, but this one
 * lives in <b>BuildingBridges</b> rather than the module that owns the effect: Immobilized is a
 * MixedBlessings status effect (per this project's module ownership rule, "new pack-specific
 * status effects -> MixedBlessings"), while BuildingBridges owns cross-mod bridging — including
 * the Particle Effects bridge this mixin exists to support (Immobilized has its own custom
 * ambient particle emitter, {@code buildingbridges.events.ImmobilizedParticleEvents}, and must
 * never show vanilla's generic coloured status-effect swirl,
 * {@code ParticleTypes.ENTITY_EFFECT} / {@code AMBIENT_ENTITY_EFFECT}). BuildingBridges must
 * never hard-import MixedBlessings, so the effect is resolved by {@link ResourceLocation} through
 * {@link ForgeRegistries#MOB_EFFECTS} — the same registry-name-lookup technique
 * {@code MixedBlessingsEffectBridge} already uses — rather than referencing
 * {@code MixedBlessingsEffects.IMMOBILIZED} directly. If MixedBlessings isn't installed the
 * lookup simply returns null and this mixin is a complete no-op.
 * <p>
 * Runs on BOTH sides (common, not client-only): effect visibility is server-authoritative state
 * that also gates what gets synced to the client via {@code ClientboundUpdateMobEffectPacket} and
 * the entity's synced effect-color data.
 * <p>
 * The registry lookup is a single hash-map read done fresh on every call rather than cached once
 * statically — cheap, and avoids ever permanently missing the effect if this mixin's HEAD somehow
 * fired before MixedBlessings' {@code DeferredRegister} event has run (not a real concern for
 * live gameplay, since registries are fully populated long before a world loads, but the cost of
 * re-checking is negligible either way).
 */
@Mixin(MobEffectInstance.class)
public abstract class ImmobilizedEffectVisibilityMixin {

    private static final ResourceLocation IMMOBILIZED_ID = new ResourceLocation("mixedblessings", "immobilized");

    @Inject(method = "isVisible", at = @At("HEAD"), cancellable = true)
    private void bb$hideImmobilizedSwirls(CallbackInfoReturnable<Boolean> cir) {
        MobEffect immobilized = ForgeRegistries.MOB_EFFECTS.getValue(IMMOBILIZED_ID);
        if (immobilized == null) {
            return;
        }
        MobEffectInstance self = (MobEffectInstance) (Object) this;
        MobEffect effect = self.getEffect();
        if (effect != null && effect == immobilized) {
            cir.setReturnValue(false);
        }
    }
}
