package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.temog.notminelegacy.buildingbridges.compat.EggBlockBridge;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;

/**
 * Caiman counterpart to {@link AMCrocodileNestDefenseGoal} — see that class for the full
 * rationale. Registered at targetSelector priority 4 (confirmed unused: EntityCaiman's own
 * listing occupies 1, 2, 3, 5). {@code CaimanAIMelee} (goalSelector) is fully target-agnostic —
 * it fires standard 2-tick combat for any {@code setTarget()} regardless of source, so this goal
 * needs no changes on the melee side to take effect.
 */
public class AMCaimanNestDefenseGoal extends NearestAttackableTargetGoal<LivingEntity> {

    private static final ResourceLocation CAIMAN_TYPE_ID = new ResourceLocation("alexsmobs", "caiman");

    private final EntityCaiman caiman;
    private int pursuitTicks;

    public AMCaimanNestDefenseGoal(EntityCaiman caiman) {
        super(caiman, LivingEntity.class, 10, true, false, target -> buildingbridges$isValidNestIntruder(caiman, target));
        this.caiman = caiman;
    }

    private static boolean buildingbridges$isValidNestIntruder(EntityCaiman caiman, LivingEntity target) {
        // Wild-only, mirroring the native tag-based predation goal's own !isTame() gate — a tamed
        // caiman's owner-defense goals (native targetSelector priority 2/3) take precedence instead.
        if (caiman.isTame() || target == caiman) return false;
        if (NestDefenseSupport.isExcludedFromNestAggro(target)) return false;
        EcosystemSpec spec = EcosystemLoader.get(CAIMAN_TYPE_ID);
        if (spec != null && spec.isNeutral(target.getType())) return false;
        // Documented nest raiders (naturalist:lizard, alexsmobs:raccoon — see caiman.json) are
        // acquired the instant they enter getFollowDistance() (10 blocks) of the caiman itself,
        // matching AMCrocodileNestDefenseGoal's identical widening — see that class for the full
        // rationale. A raider is now targeted even with no egg anywhere nearby.
        if (spec != null && spec.isNestRaider(target.getType())) return true;
        return EggBlockBridge.isAnyReptileEggNearby(
                caiman.level(), target.blockPosition(), NestDefenseSupport.NEST_PROXIMITY_HALF_EXTENT);
    }

    @Override
    protected double getFollowDistance() {
        return NestDefenseSupport.NEST_SEARCH_RANGE;
    }

    @Override
    public void start() {
        super.start();
        pursuitTicks = 0;
        NestDefenseSupport.captureAnchor(caiman,
                EggBlockBridge.findNearestReptileEgg(caiman.level(), caiman.blockPosition(), NestDefenseSupport.ANCHOR_SEARCH_RADIUS));
    }

    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) return false;
        pursuitTicks++;
        if (pursuitTicks > NestDefenseSupport.MAX_PURSUIT_TICKS) return false;

        LivingEntity target = caiman.getTarget();
        if (target != null && caiman.distanceTo(target) > NestDefenseSupport.MAX_PURSUIT_RANGE) return false;

        BlockPos anchor = NestDefenseSupport.getAnchor(caiman);
        return anchor == null || caiman.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.HOME_LEASH * NestDefenseSupport.HOME_LEASH;
    }
}
