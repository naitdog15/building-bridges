package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Snake;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dispatch mixin onto vanilla {@code Mob} for the FX-07f Phase 2 AM behaviour grafts on Snake's
 * {@code doHurtTarget} (roadrunner "meepMeep" courtesy + rattlesnake serious venom) — both
 * formerly injects on the string-targeted {@code Snake} class, which fails at runtime (Mixin's
 * refmap AP doesn't cover a vanilla-inherited method reached through a third-party class
 * reference). Confirmed via bytecode that Snake's own {@code doHurtTarget()} unconditionally
 * calls {@code super.doHurtTarget()} on every path (no early return bypasses it), so a HEAD/RETURN
 * inject pair on {@code Mob} (the declaring vanilla class per this project's TSRG mapping)
 * reliably brackets every Snake doHurtTarget() call.
 *
 * <p>Neither inject touches {@code NaturalistSnakeCockroachPredationMixin}'s own {@code @Unique}
 * state (only the stateless "is this a rattlesnake" registry-key check, re-derived here directly
 * rather than bridged through an interface), so this needed no state-sharing plumbing.
 */
@Mixin(Mob.class)
public abstract class NaturalistSnakeCombatMixin {

    private static final ResourceLocation BB_RATTLESNAKE_ID = new ResourceLocation("naturalist", "rattlesnake");
    private static final ResourceLocation BB_ROADRUNNER_ID = new ResourceLocation("alexsmobs", "roadrunner");
    /** AM venom: Poison 300 ticks (15 s), amp 2 — amp 4 from babies (the venom joke). */
    private static final int BB_VENOM_TICKS = 300;

    private static boolean bb$isRattlesnake(Snake self) {
        return BB_RATTLESNAKE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(self.getType()));
    }

    /**
     * Roadrunner "meepMeep" courtesy (HEAD, cancels): a rattlesnake bite on a roadrunner
     * deals a flat 1.0 damage and skips both the native 2 s poison and the serious venom
     * below (the RETURN inject never runs on a cancelled call).
     */
    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void bb$roadrunnerCourtesy(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!(((Object) this) instanceof Snake self)) return;
        if (bb$isRattlesnake(self) && entity instanceof LivingEntity living
                && BB_ROADRUNNER_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(living.getType()))) {
            cir.setReturnValue(living.hurt(self.damageSources().mobAttack(self), 1.0F));
        }
    }

    /**
     * Serious venom: upgrade the rattlesnake's native token 2 s / amp 0 poison (applied
     * before super in the native method, so it's already on the target) to AM's
     * 15 s / amp 2 — amp 4 from babies. Higher amplifier replaces lower outright.
     * Only on a landed hit, unlike the native unconditional application.
     */
    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void bb$seriousVenom(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!(((Object) this) instanceof Snake self)) return;
        if (bb$isRattlesnake(self) && cir.getReturnValueZ() && entity instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, BB_VENOM_TICKS,
                    self.isBaby() ? 4 : 2));
        }
    }
}
