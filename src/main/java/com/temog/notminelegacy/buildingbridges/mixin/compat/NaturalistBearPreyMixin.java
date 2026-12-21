package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearThreatTargetGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

/**
 * Adds ecosystem-driven prey and threat targeting to Naturalist Bear.
 *
 * Two target goals:
 *
 *   Priority 3 — PREY (wild adults, temper-gated by size):
 *     Temper 1-2 (GENTLE/CALM)  → small_prey only (fish, rabbit, small animals)
 *     Temper 3+  (NEUTRAL/HOSTILE/FERAL) → any prey (small + large)
 *     Blocked during hunt cooldown (set in NaturalistBearTamingMixin after a kill).
 *
 *   Priority 2 — THREATS (wild adults, temper 4-5 only):
 *     Sight-aggro on entities listed in bear.json "threats".
 *     No hunt cooldown — threats are not food.
 *
 * Prey sets are read from data/buildingbridges/ecosystem/bear.json at goal evaluation
 * time (O(1) HashSet.contains) — fully data-pack extensible, no hardcoded entity types,
 * no per-candidate size calculation.
 *
 * Uses the static-predicate factory pattern from NaturalistBearFoodRaidTargetGoal:
 * bearId and tame are resolved once per goal instance and captured as finals, so the
 * predicate lambda never holds a live reference to the mixin's dynamic 'this'.
 */
/**
 * Dispatch mixin onto vanilla {@code Mob} — {@code registerGoals} is declared directly there;
 * injecting into a string-targeted {@code Bear} reference fails at runtime because Mixin's
 * refmap AP does not generate coverage for a vanilla-inherited method reached through a
 * third-party class reference (see {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc).
 * Confirmed via bytecode that {@code Bear.registerGoals()} unconditionally calls
 * {@code super.registerGoals()} at its very first instruction, so a TAIL inject here still runs
 * after every native goal is registered.
 */
@Mixin(Mob.class)
public abstract class NaturalistBearPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addPreyTargets(CallbackInfo ci) {
        if (!(((Object) this) instanceof Bear bear)) return;
        // Same switch the taming mixin latches at registerGoals; off installs no prey/threat targeting.
        if (!com.temog.notminelegacy.buildingbridges.config.BearConfig.bridgeEnabled()) return;
        PathfinderMob self = bear;
        IBearTameCompanion tame = (IBearTameCompanion) bear;

        // randomInterval=10 → ~10-tick average scan cadence, same as NaturalistBearFoodRaidTargetGoal.
        // am-nat-predation master switch (config menu): live, the goal simply never starts while it is off.
        self.targetSelector.addGoal(3, com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal.on(
            com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle::on,
            new NearestAttackableTargetGoal<>(
                self, LivingEntity.class, 10, true, false,
                makeWildPreyPredicate(self, tame)
            )));

        // Threat goal uses a custom TargetGoal subclass so temper (4-5 only) is checked BEFORE
        // any entity scan — spares the scan entirely for temper 1-3 bears. Deliberately
        // indiscriminate rather than "threats"-list-driven: a HOSTILE/FERAL bear aggros anything
        // not in spec "neutral" (see NaturalistBearThreatTargetGoal's own javadoc). The
        // "threats" list itself is consumed by NaturalistBearArmedRaiderReactGoal instead
        // (temper 1-3 axe-wielding-illager reaction).
        self.targetSelector.addGoal(2, com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal.on(
            com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle::on,
            new NaturalistBearThreatTargetGoal(self)));
    }

    // ------------------------------------------------------------------ //

    @SuppressWarnings("removal")
    private static Predicate<LivingEntity> makeWildPreyPredicate(PathfinderMob bear, IBearTameCompanion tame) {
        // bearId resolved once at goal registration; bear.getType() is invariant.
        final ResourceLocation bearId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        return target -> {
            if (EcosystemTameGuard.isProtectedPet(target)) return false;
            if (bear.isBaby()) return false;
            if (tame.buildingbridges$isTame()) return false;      // tamed bears have NaturalistBearWanderPreyTargetGoal
            if (tame.buildingbridges$getHuntCooldown() > 0) return false;
            EcosystemSpec spec = bearId != null ? EcosystemLoader.get(bearId) : null;
            if (spec == null || spec.hasNoPrey()) return false;
            if (spec.isNeutral(target.getType())) return false;    // never hunt allied species
            if (target.isInWater()) return false;  // in-water prey is the dive goal's domain (NaturalistBearFishHuntGoal)
            int temper = tame.buildingbridges$getTemper();
            // Temper 1-2: timid — only small prey (fish, rabbit-sized animals).
            // Temper 3+:  confident — full prey list.
            return temper <= 2 ? spec.isSmallPrey(target.getType())
                               : spec.isAnyPrey(target.getType());
        };
    }

}
