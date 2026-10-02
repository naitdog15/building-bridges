package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDevourHoneyGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Tamed bears in wander mode (not sitting) occasionally hunt small prey.
 * Temper 1-2 hunt rarely (20 %); temper 3 hunts eagerly (70 %).
 *
 * Prey set is read from {@code data/buildingbridges/ecosystem/bear.json} via
 * {@link EcosystemLoader} — O(1) HashSet lookup, no tag-registry indirection.
 * Fire-and-forget: sets the target once then exits; BearMeleeAttackGoal handles the chase.
 */
public class NaturalistBearWanderPreyTargetGoal extends TargetGoal {

    private final ResourceLocation bearTypeId;

    private static final double SCAN_RADIUS   = 14.0;
    private static final int    SCAN_INTERVAL = 40;   // 2 s between scans

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity preyTarget;
    private int scanCooldown;

    public NaturalistBearWanderPreyTargetGoal(PathfinderMob bear) {
        super(bear, true);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
        this.bearTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (!tame.buildingbridges$isTame()) return false;
        if (tame.buildingbridges$isOrderedToSit()) return false; // not while sitting
        if (bear.isBaby()) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        if (tame.buildingbridges$getHuntCooldown() > 0) return false;

        // Honey on the ground is a stronger draw than prey — don't queue prey targeting
        // while honey is available nearby so the bear always prefers the honey first.
        if (NaturalistBearDevourHoneyGoal.hasHoneyNearby(bear)) return false;

        EcosystemSpec spec = EcosystemLoader.get(bearTypeId);
        if (spec == null || spec.hasNoPrey()) return false;

        int temper = tame.buildingbridges$getTemper();
        int chancePct = temper >= 3 ? BearConfig.AGGRESSIVE_HUNT_PERCENT.get() : BearConfig.GENTLE_HUNT_PERCENT.get();
        if (bear.getRandom().nextInt(100) >= chancePct) return false;

        // Temper 1-2: only small prey. Temper 3+: any prey.
        final boolean smallOnly = temper <= 2;
        double scanR = BearConfig.PREY_SCAN_RADIUS.get();
        // Exclude in-water prey: fish (and anything else) in water is handled by the dedicated
        // dive goal (NaturalistBearFishHuntGoal). Targeting it here would only make the native
        // ground-path melee goal float uselessly at the surface trying to reach it.
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            bear.getBoundingBox().inflate(scanR, 4.0, scanR),
            e -> e.isAlive() && !e.isInWater() && !EcosystemTameGuard.isProtectedPet(e)
                && (smallOnly ? spec.isSmallPrey(e.getType()) : spec.isAnyPrey(e.getType())));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        preyTarget = nearest;
        return nearest != null;
    }

    @Override
    public boolean canContinueToUse() {
        return false; // fire-and-forget
    }

    @Override
    public void start() {
        bear.setTarget(preyTarget);
        preyTarget = null;
        super.start();
    }
}
