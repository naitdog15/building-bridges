package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityGeladaMonkey;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemFearAvoidGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemYoungThreatTargetGoal;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wires AM's {@code EntityGeladaMonkey} up to the two ecosystem relationship lists that were
 * dead data in {@code data/buildingbridges/ecosystem/gelada_monkey.json} — 10 {@code fears}
 * entries and 5 {@code young_threats} entries with no consumer anywhere in the codebase (grepping
 * the buildingbridges java tree for "Gelada"/"gelada_monkey" previously returned zero matches).
 *
 * <p>Both consumers are the existing species-agnostic goal classes — gelada needs none of the
 * extra machinery (charge state, sleep cycle, trusted-player lists) the elephant/rhino bridges
 * carry, so {@link EcosystemFearAvoidGoal} and {@link EcosystemYoungThreatTargetGoal} apply
 * directly, exactly like {@code AlexsMobsTigerPreyMixin} already does for tiger's young_threats.
 *
 * <h3>Priorities (see {@code EntityGeladaMonkey.registerGoals()})</h3>
 * Native goalSelector: 0=Float, 1=Melee (self-species only, revenge-gated), 2=AIClearGrass
 * (grazing), 3=AnimalAIHerdPanic, 4=FollowParent, 5=Breed, 6=Tempt, 7=Groom, 8=Stroll,
 * 9=LookAtPlayer, 10=LookAround. Native targetSelector: 1=HurtByTarget (self-species, alerts
 * others), 2=leader-vs-leader dominance duel (self-species only).
 * <ul>
 *   <li>{@link EcosystemFearAvoidGoal} — goalSelector priority 1. Must be strictly below 2
 *       (grazing) so it can interrupt a mid-run AIClearGrass the instant a feared predator gets
 *       close — equal priority can never preempt an already-running goal (see the pitfall-1
 *       write-up on {@code EcosystemFearAvoidGoal}/{@code EcosystemThreatTargetGoal}). It also
 *       then sits strictly below HerdPanic (3), FollowParent (4), etc., so it can interrupt those
 *       too. Ties benignly with native Melee (1): melee only ever acquires a same-species target
 *       (HurtByTargetGoal/leaderFightGoal are both self-species-only), so the two never actually
 *       compete for the same candidate.</li>
 *   <li>{@link EcosystemYoungThreatTargetGoal} — targetSelector priority 1, strictly below the
 *       native leader duel (2) so defending an infant preempts an in-progress dominance fight.
 *       Ties benignly with native HurtByTarget (1): different triggers (an active attacker vs. a
 *       young_threats species merely loitering near a baby gelada).</li>
 * </ul>
 */
/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityGeladaMonkey} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMGeladaMonkeyBridgeMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$addEcosystemGoals(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityGeladaMonkey self)) return;
        // Flee radius/speeds match the size of an open-highland flight response; sprint modifier
        // mirrors AnimalAIHerdPanic's own 1.5D speed multiplier already used natively by this
        // entity, so a fear-triggered flee reads at the same pace as a hurt-triggered panic.
        self.goalSelector.addGoal(1, new EcosystemFearAvoidGoal(self, 12.0D, 1.2D, 1.5D));
        // scanRange 24 / calfScanRadius 20 mirror AMRhinocerosCalfDefenseGoal's own
        // CALF_DEFENSE_RADIUS/CALF_SCAN_RADIUS (and AlexsMobsTigerPreyMixin's identical call).
        self.targetSelector.addGoal(1, new EcosystemYoungThreatTargetGoal(self, 24, 20.0D));
    }
}
