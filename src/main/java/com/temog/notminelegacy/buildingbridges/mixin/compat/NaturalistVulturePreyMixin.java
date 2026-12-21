package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — {@code registerGoals} is declared directly there;
 * injecting into a string-targeted {@code Vulture} reference fails at runtime (Mixin's refmap AP
 * does not generate coverage for a vanilla-inherited method reached through a third-party class
 * reference). Confirmed via bytecode that {@code Vulture.registerGoals()} unconditionally calls
 * {@code super.registerGoals()} (landing on {@code PathfinderMob} → {@code Mob}) at its very
 * first instruction, so a TAIL inject here still runs after every native goal is registered.
 */
@Mixin(Mob.class)
public abstract class NaturalistVulturePreyMixin {

    /** vulture.json's own key — resolved once, never cached alongside the spec itself. */
    @Unique
    private static final ResourceLocation VULTURE_ID = new ResourceLocation("naturalist", "vulture");

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addPreyTargets(CallbackInfo ci) {
        if (!(((Object) this) instanceof Vulture self)) return;

        // No goalSelector combat goal is added here: native priority-1 VultureAttackGoal already
        // attacks whatever this.mob.getTarget() is set to (including the wounded-Animal target
        // below) via its doHurtTarget(enemy) branch for any non-Player target, AND it already
        // enforces the "obligate scavenger, only aggressive with an empty mainhand" invariant
        // (canUse()/canContinueToUse() both require this.mob.getMainHandItem().isEmpty()). A
        // separate MeleeAttackGoal here would be redundant at best and, lacking that same
        // mainhand-empty gate, would let a vulture peck wounded prey to death while still
        // holding rotten flesh at worst.

        // NearestAttackableTargetGoal's third int parameter is the RANDOM RE-ROLL INTERVAL,
        // not a scan radius — the pre-refactor literal 5 here was always a reroll cadence, and
        // the goal's true scan radius has always been TargetGoal#getFollowDistance() (the
        // vulture's FOLLOW_RANGE attribute, vanilla default 16). wounded_prey.range therefore
        // documents 16 in vulture.json (matching live behaviour), and this goal makes it LIVE
        // data by overriding getFollowDistance() to read the spec — the same pattern as
        // EcosystemThreatTargetGoal. The reroll interval stays the original literal 5.
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(
            self, Animal.class, 5, true, false,
            target -> {
                if (EcosystemTameGuard.isProtectedPet(target)) return false;
                EcosystemSpec spec = EcosystemLoader.get(VULTURE_ID);
                EcosystemSpec.WoundedPrey woundedPrey = spec != null ? spec.woundedPrey : null;
                boolean belowThreshold = woundedPrey != null
                        ? woundedPrey.appliesTo(target.getType())
                                && target.getHealth() < target.getMaxHealth() * woundedPrey.healthFraction
                        : target.getHealth() < target.getMaxHealth() * 0.30f;
                // Vulture-on-vulture exclusion is an instance check, not something
                // wounded_prey's data (anySpecies + exclude) currently expresses — vulture.json
                // omits naturalist:vulture from "exclude", so keep this hardcoded in BOTH
                // branches rather than let a future data-only change accidentally turn on
                // vulture cannibalism as a side effect of the health-fraction refactor.
                return !(target instanceof Vulture) && belowThreshold;
            }
        ) {
            @Override
            protected double getFollowDistance() {
                // Live scan radius from wounded_prey.range. NOTE: this override is also invoked
                // once DURING the super constructor (TargetingConditions bakes it) — safe here
                // because it touches no instance fields of this subclass, only the static
                // VULTURE_ID and the loader. Fallback 16 = the vanilla FOLLOW_RANGE default
                // this goal always effectively used before the range became data-driven.
                EcosystemSpec spec = EcosystemLoader.get(VULTURE_ID);
                return (spec != null && spec.woundedPrey != null) ? spec.woundedPrey.range : 16.0D;
            }
        }));
    }
}
