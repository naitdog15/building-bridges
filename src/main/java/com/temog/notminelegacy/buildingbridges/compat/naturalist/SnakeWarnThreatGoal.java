package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * FX-07f graft of AM's {@code EntityRattlesnake.WarnPredatorsGoal} onto the Naturalist
 * rattlesnake: hold position and stare down the nearest non-creative/non-spectator player
 * or roadrunner inside the warn radius before any attack happens.
 *
 * <p>Differences from the AM original, both deliberate:
 * <ul>
 *   <li>No curl pose — Naturalist's snake animation set has no curl; the rattle display
 *       (RATTLE anim + 2 s sound cadence + sculk ROAR) comes from the neutralized
 *       {@code canRattle()} reimplementation in {@code NaturalistSnakeCockroachPredationMixin},
 *       which scans the same threat kinds at Nat's signature 4-block radius.</li>
 *   <li>Nearest-threat selection is a proper minimum; AM's loop kept the last
 *       not-strictly-farther candidate.</li>
 * </ul>
 *
 * <p>Registered by {@code NaturalistSnakeCockroachPredationMixin} for the rattlesnake type
 * only, at AM's goal priority 2. AM parity numbers: 1/20 start chance per tick, 5-block
 * warn radius, look speed 30/30.
 */
public class SnakeWarnThreatGoal extends Goal {

    private static final ResourceLocation ROADRUNNER_ID = new ResourceLocation("alexsmobs", "roadrunner");
    private static final int EXECUTION_CHANCE = 20;

    private final PathfinderMob snake;
    private final double warnRange;
    @Nullable
    private LivingEntity threat;

    public SnakeWarnThreatGoal(PathfinderMob snake, double warnRange) {
        this.snake = snake;
        this.warnRange = warnRange;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.snake.getTarget() != null || this.snake.isSleeping()) {
            return false;
        }
        if (this.snake.getRandom().nextInt(EXECUTION_CHANCE) != 0) {
            return false;
        }
        this.threat = this.findNearestThreat();
        return this.threat != null;
    }

    @Override
    public boolean canContinueToUse() {
        return this.threat != null
                && this.threat.isAlive()
                && this.snake.distanceTo(this.threat) < this.warnRange
                && this.snake.getTarget() == null
                && !this.snake.isSleeping();
    }

    @Override
    public void stop() {
        this.threat = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        this.snake.getNavigation().stop();
        this.snake.getLookControl().setLookAt(this.threat, 30.0F, 30.0F);
    }

    @Nullable
    private LivingEntity findNearestThreat() {
        List<LivingEntity> candidates = this.snake.level().getEntitiesOfClass(LivingEntity.class,
                this.snake.getBoundingBox().inflate(this.warnRange, this.warnRange, this.warnRange),
                this::isWarnable);
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double dist = this.snake.distanceToSqr(candidate);
            if (dist < best) {
                best = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private boolean isWarnable(LivingEntity entity) {
        if (!entity.isAlive()) {
            return false;
        }
        if (entity instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return ROADRUNNER_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }
}
