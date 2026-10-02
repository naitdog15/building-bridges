package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * When a Naturalist Bear cub spots a hostile mob or prey animal within range it makes a
 * one-time 50/50 decision each encounter:
 *
 *  RAGE — sets the threat as its attack target (NeutralMob anger timer activates the
 *          existing {@code bear_baby_angry.png} texture; MeleeAttackGoal handles the chase).
 *          Fire-and-forget: releases MOVE immediately so MeleeAttackGoal can claim it.
 *
 *  FLEE — navigates away from the threat for up to FLEE_DURATION ticks, or until safe.
 *
 * Registered at goalSelector priority 2 (preempts foraging at 3+). Vanilla BabyPanicGoal
 * is removed in addTameGoals so this is the sole threat-reaction path for cubs.
 */
public class NaturalistBearCubReactionGoal extends Goal {

    private static final int    SCAN_RADIUS       = 12;
    private static final int    SCAN_INTERVAL     = 25;   // ~1.25 s
    private static final int    FLEE_DURATION     = 100;  // 5 s max per flee
    private static final double FLEE_SAFE_DIST_SQ = 225.0; // stop fleeing at 15 blocks
    private static final double FLEE_SPEED        = 1.5;

    private enum Reaction { RAGE, FLEE }

    private final PathfinderMob bear;

    @Nullable private LivingEntity threat;
    @Nullable private Reaction     reaction;

    private int scanCooldown;
    private int fleeDuration;

    public NaturalistBearCubReactionGoal(PathfinderMob bear) {
        this.bear = bear;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--scanCooldown > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (!bear.isBaby()) return false;
        if (bear.getTarget() != null) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        // Scan for nearby adults of the same species first.
        List<LivingEntity> adults = sl.getEntitiesOfClass(
            LivingEntity.class,
            bear.getBoundingBox().inflate(16.0, 8.0, 16.0),
            e -> !e.isBaby() && e != bear && e.getType() == bear.getType());

        if (!adults.isEmpty()) {
            // Adult present — copy its target if it is actively fighting.
            for (LivingEntity adult : adults) {
                if (adult instanceof PathfinderMob pm) {
                    LivingEntity t = pm.getTarget();
                    if (t != null && t.isAlive()) {
                        threat   = t;
                        reaction = Reaction.RAGE;
                        return true;
                    }
                }
            }
            // Adult nearby but calm — stay calm too.
            return false;
        }

        // No adult present — independent 50/50 decision.
        LivingEntity nearest = findNearestThreat(sl);
        if (nearest == null) return false;
        threat   = nearest;
        reaction = bear.getRandom().nextBoolean() ? Reaction.RAGE : Reaction.FLEE;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        // RAGE is fire-and-forget: release MOVE this tick so MeleeAttackGoal can claim it
        if (reaction == Reaction.RAGE) return false;
        // FLEE: run until safe, timed out, or threat gone
        return fleeDuration-- > 0
            && threat != null && threat.isAlive()
            && bear.distanceToSqr(threat) < FLEE_SAFE_DIST_SQ;
    }

    @Override
    public void start() {
        if (reaction == Reaction.RAGE) {
            bear.setTarget(threat);
            if (bear instanceof NeutralMob neutral) {
                neutral.startPersistentAngerTimer();
                neutral.setPersistentAngerTarget(threat.getUUID());
            }
        } else {
            fleeDuration = FLEE_DURATION;
            flee();
        }
    }

    @Override
    public void tick() {
        // RAGE exits canContinueToUse() immediately, so this only runs for FLEE
        if (bear.getNavigation().isDone()) flee();
    }

    @Override
    public void stop() {
        if (reaction == Reaction.FLEE) bear.getNavigation().stop();
        // RAGE: leave target + anger timer intact — MeleeAttackGoal now owns them
        threat   = null;
        reaction = null;
    }

    // ----------------------------------------------------------------

    private void flee() {
        if (threat == null) return;
        Vec3 pos = DefaultRandomPos.getPosAway(bear, 16, 7, threat.position());
        if (pos != null) bear.getNavigation().moveTo(pos.x, pos.y, pos.z, FLEE_SPEED);
    }

    private @Nullable LivingEntity findNearestThreat(ServerLevel sl) {
        ResourceLocation bearId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        EcosystemSpec spec = bearId != null ? EcosystemLoader.get(bearId) : null;

        List<LivingEntity> candidates = sl.getEntitiesOfClass(
            LivingEntity.class,
            bear.getBoundingBox().inflate(SCAN_RADIUS, 4.0, SCAN_RADIUS),
            e -> e.isAlive() && e != bear && !EcosystemTameGuard.isProtectedPet(e) && isThreat(e, bear, spec));

        LivingEntity nearest  = null;
        double       minDistSq = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < minDistSq) { minDistSq = d; nearest = e; }
        }
        return nearest;
    }

    private static boolean isThreat(LivingEntity e, PathfinderMob cub, @Nullable EcosystemSpec spec) {
        if (e instanceof Player)  return false; // never trigger — taming requires approach
        if (e instanceof Creeper) return false; // excluded (unpredictable — adults ignore them too)
        if (e instanceof EnderMan) return false; // excluded
        if (e.getType() == cub.getType()) return false; // other Naturalist bears — standoff system handles them
        if (e instanceof Monster) return true;
        // Prey: only react to animals at least as wide as the cub — rabbits/chickens/fish are ignored.
        return spec != null && spec.isAnyPrey(e.getType())
                && e.getBbWidth() >= cub.getBbWidth();
    }
}
