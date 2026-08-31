package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.EggBlockBridge;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;

/**
 * Alligator counterpart to {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileNestDefenseGoal}
 * for the one relationship set the native egg-proximity goal cannot express: {@code nest_raiders}.
 *
 * <p>Unlike Crocodile/Caiman, Naturalist's own {@code Alligator.registerGoals()} ALREADY runs a
 * proximity nest-defense predicate at targetSelector priority 1 (a 5x5x5 box scan around each
 * candidate for {@code NaturalistRegistry.ALLIGATOR_EGG}) — that native code is compiled Naturalist
 * source and can't be edited in place the way {@code AMCrocodileNestDefenseGoal}'s own predicate
 * method can. This goal is therefore a brand-new addition rather than a one-line predicate patch:
 * it exists solely to grant documented nest raiders (see {@code alligator.json}) the same
 * full-range preemptive acquisition the crocodile/caiman goals now have, without touching or
 * duplicating the native egg-box scan itself.
 *
 * <p>Registered at targetSelector priority 0 by {@code NaturalistAlligatorNestRaiderMixin} — tied
 * with {@code AlligatorOwnerDefenseGoal} (added by {@code NaturalistAlligatorBridgeMixin}'s own
 * TAIL inject on the same priority number). Both goals DO claim {@code Goal.Flag.TARGET}
 * (vanilla {@code NearestAttackableTargetGoal}'s constructor sets it, and
 * {@code AlligatorOwnerDefenseGoal} sets it explicitly) — the tie is safe for a different
 * reason: the two are mutually exclusive by tame-state (this goal hard-rejects when
 * {@code buildingbridges$isTame()}, the owner-defense goal requires it), so they never actually
 * compete for the flag on the same entity. If a tamed alligator ever also needs nest defense,
 * this tie must be revisited. Ties at a single priority number are otherwise an established
 * pattern on this exact class — native {@code Alligator.registerGoals()} itself puts
 * {@code BabyHurtByTargetGoal} and its own egg-box goal both at priority 1.
 *
 * <p>Wild-only: a tamed Alligator's own {@code AlligatorOwnerDefenseGoal} covers its defense
 * instead, mirroring the wild-only gating already used by the Crocodile/Caiman nest goals. Reuses
 * {@link NestDefenseSupport#captureAnchor} / {@link NestDefenseSupport#getAnchor} for the same
 * pursuit-leash behaviour as those two goals, so a raider chase still gives up once the alligator
 * strays too far from its own nest.
 */
public class AlligatorNestRaiderPreemptGoal extends NearestAttackableTargetGoal<LivingEntity> {

    private static final ResourceLocation ALLIGATOR_TYPE_ID = new ResourceLocation("naturalist", "alligator");

    private final Alligator alligator;
    private int pursuitTicks;

    public AlligatorNestRaiderPreemptGoal(Alligator alligator) {
        super(alligator, LivingEntity.class, 10, true, false,
                target -> buildingbridges$isValidNestIntruder(alligator, target));
        this.alligator = alligator;
    }

    private static boolean buildingbridges$isValidNestIntruder(Alligator alligator, LivingEntity target) {
        // BB's own taming bridge, not native Naturalist state — Alligator has zero native
        // tame/owner infrastructure of its own (see INaturalistAlligatorBridge's javadoc); a
        // tamed alligator's AlligatorOwnerDefenseGoal (also targetSelector priority 0) takes
        // precedence over preemptive raider acquisition instead.
        if (target == alligator) return false;
        if (((INaturalistAlligatorBridge) alligator).buildingbridges$isTame()) return false;
        if (alligator.isBaby()) return false;
        if (NestDefenseSupport.isExcludedFromNestAggro(target)) return false;
        EcosystemSpec spec = EcosystemLoader.get(ALLIGATOR_TYPE_ID);
        if (spec == null) return false;
        // Neutral veto BEFORE the raider check, matching the crocodile/caiman predicates: a
        // species listed in both neutral and nest_raiders must never be attacked — neutral is
        // the stronger promise. No such overlap exists in alligator.json today; this guards
        // against a future data edit silently flipping an ally into a target.
        if (spec.isNeutral(target.getType())) return false;
        return spec.isNestRaider(target.getType());
    }

    @Override
    protected double getFollowDistance() {
        return NestDefenseSupport.NEST_SEARCH_RANGE;
    }

    @Override
    public void start() {
        super.start();
        pursuitTicks = 0;
        NestDefenseSupport.captureAnchor(alligator,
                EggBlockBridge.findNearestReptileEgg(alligator.level(), alligator.blockPosition(), NestDefenseSupport.ANCHOR_SEARCH_RADIUS));
    }

    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) return false;
        pursuitTicks++;
        if (pursuitTicks > NestDefenseSupport.MAX_PURSUIT_TICKS) return false;

        LivingEntity target = alligator.getTarget();
        if (target != null && alligator.distanceTo(target) > NestDefenseSupport.MAX_PURSUIT_RANGE) return false;

        BlockPos anchor = NestDefenseSupport.getAnchor(alligator);
        return anchor == null || alligator.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.HOME_LEASH * NestDefenseSupport.HOME_LEASH;
    }
}
