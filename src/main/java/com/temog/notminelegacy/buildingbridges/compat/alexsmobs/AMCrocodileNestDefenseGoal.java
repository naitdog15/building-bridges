package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.compat.EggBlockBridge;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;

/**
 * Proactive nest defense for wild crocodiles — AM's own {@code BlockReptileEgg.tryTrample()} only
 * aggros nearby crocodiles reactively, after an egg is actually broken. This goal adds the
 * proximity half the user asked for: anything lingering near a crocodile/caiman/alligator egg
 * gets targeted on sight, not only after damaging one.
 *
 * <p>Registered at targetSelector priority 0 (the only free slot — AM's own listing occupies
 * 1-6) by {@code AMCrocodileNestDefenseMixin}. Wild-only ({@code !isTame()}), matching AM's own
 * wild-adult-only hunting goals. Creeper/Enderman are excluded unconditionally (the vanilla
 * constructor's int parameter is a per-tick <em>check-interval</em> throttle, not a search
 * radius — the real detection range comes from {@link #getFollowDistance()}, overridden below
 * to the nest-defense range instead of the crocodile's default {@code FOLLOW_RANGE} attribute).
 */
public class AMCrocodileNestDefenseGoal extends NearestAttackableTargetGoal<LivingEntity> {

    private static final ResourceLocation CROCODILE_TYPE_ID = new ResourceLocation("alexsmobs", "crocodile");

    private final EntityCrocodile crocodile;
    private int pursuitTicks;

    public AMCrocodileNestDefenseGoal(EntityCrocodile crocodile) {
        super(crocodile, LivingEntity.class, 10, true, false, target -> buildingbridges$isValidNestIntruder(crocodile, target));
        this.crocodile = crocodile;
    }

    private static boolean buildingbridges$isValidNestIntruder(EntityCrocodile crocodile, LivingEntity target) {
        // crocodile.isTame() is already false-gated (this goal is wild-only — a tamed crocodile's
        // owner-defense goals, native targetSelector priority 2/3, take precedence instead), so
        // there is no owner to additionally exclude here.
        if (crocodile.isTame() || target == crocodile) return false;
        if (NestDefenseSupport.isExcludedFromNestAggro(target)) return false;
        EcosystemSpec spec = EcosystemLoader.get(CROCODILE_TYPE_ID);
        if (spec != null && spec.isNeutral(target.getType())) return false;
        // Documented nest raiders (raccoon, lizard, komodo dragon, shoebill, vulture, boar —
        // see crocodile.json) are acquired the instant they enter getFollowDistance() (10
        // blocks) of the crocodile itself, per the EcosystemSpec javadoc's own wording ("acquired
        // preemptively at full range"). This is a deliberate widening from the egg-proximity-only
        // check below: a raccoon merely wandering near a wild crocodile, with no egg anywhere in
        // sight, is now targeted — young_threats can't express egg-block broods, so nest_raiders
        // has to stand on its own instead of being gated behind the box scan.
        if (spec != null && spec.isNestRaider(target.getType())) return true;
        return EggBlockBridge.isAnyReptileEggNearby(
                crocodile.level(), target.blockPosition(), NestDefenseSupport.NEST_PROXIMITY_HALF_EXTENT);
    }

    @Override
    protected double getFollowDistance() {
        return NestDefenseSupport.NEST_SEARCH_RANGE;
    }

    @Override
    public void start() {
        super.start();
        pursuitTicks = 0;
        NestDefenseSupport.captureAnchor(crocodile,
                EggBlockBridge.findNearestReptileEgg(crocodile.level(), crocodile.blockPosition(), NestDefenseSupport.ANCHOR_SEARCH_RADIUS));
    }

    @Override
    public boolean canContinueToUse() {
        if (!super.canContinueToUse()) return false;
        pursuitTicks++;
        if (pursuitTicks > NestDefenseSupport.MAX_PURSUIT_TICKS) return false;

        LivingEntity target = crocodile.getTarget();
        if (target != null && crocodile.distanceTo(target) > NestDefenseSupport.MAX_PURSUIT_RANGE) return false;

        BlockPos anchor = NestDefenseSupport.getAnchor(crocodile);
        return anchor == null || crocodile.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.HOME_LEASH * NestDefenseSupport.HOME_LEASH;
    }
}
