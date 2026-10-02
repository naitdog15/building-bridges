package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.item.AxeItem;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Neutral-bear reaction to axe-carrying raiders at close range.
 *
 * Temper 1-3 wild adult bears normally ignore illagers on sight. When a mob listed in this
 * bear's ecosystem "threats" (data/buildingbridges/ecosystem/bear.json — pillager, vindicator,
 * evoker) is holding an axe in its main hand and enters REACT_RADIUS (8 blocks), the bear
 * treats this as provocation and targets it — even before being struck. Represents the bear's
 * threat-assessment of an armed assailant entering its personal space.
 *
 * Axe check deliberately excludes players (handled separately by the weapon-proximity temper
 * raise in aiStep) and targets only mob-type threats so player patrols do not inadvertently
 * trigger bear aggression.
 *
 * Temper 4-5 bears are already covered by {@link NaturalistBearThreatTargetGoal} (on-sight aggro
 * at 16 blocks), so this goal is gated off for them to avoid redundant targeting.
 */
public class NaturalistBearArmedRaiderReactGoal extends TargetGoal {

    private static final double REACT_RADIUS   = 8.0;
    private static final int    SCAN_INTERVAL  = 15;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private final ResourceLocation bearTypeId;
    private LivingEntity armedTarget;
    private int scanCooldown;

    public NaturalistBearArmedRaiderReactGoal(PathfinderMob bear) {
        super(bear, true);
        this.bear       = bear;
        this.tame       = (IBearTameCompanion) bear;
        this.bearTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isTame()) return false;
        // Neutral bears only — temper 4-5 is handled by ThreatTargetGoal at greater range.
        if (tame.buildingbridges$getTemper() >= 4) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        // spec may be null if the datapack has no bear ecosystem file — fall back to the
        // original illager-only defaults so behaviour is unchanged in that edge case.
        EcosystemSpec spec = bearTypeId != null ? EcosystemLoader.get(bearTypeId) : null;

        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            bear.getBoundingBox().inflate(REACT_RADIUS, 4.0, REACT_RADIUS),
            e -> e.isAlive() && e != bear
                && !EcosystemTameGuard.isProtectedPet(e)
                && e instanceof Mob
                && isThreatRaider(e, spec)
                && e.getMainHandItem().getItem() instanceof AxeItem);

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }
        armedTarget = nearest;
        return nearest != null;
    }

    @Override
    public boolean canContinueToUse() { return false; } // fire-and-forget; melee goal takes over

    @Override
    public void start() {
        bear.setTarget(armedTarget);
        armedTarget = null;
        super.start();
    }

    /**
     * True when {@code e} is one of this bear's ecosystem "threats" (data-driven — bear.json).
     * Falls back to the pillager/vindicator/evoker defaults when no spec is loaded so behaviour
     * degrades gracefully without an ecosystem file.
     */
    private static boolean isThreatRaider(LivingEntity e, @Nullable EcosystemSpec spec) {
        EntityType<?> t = e.getType();
        if (spec != null) return spec.isThreat(t);
        return t == EntityType.PILLAGER
            || t == EntityType.VINDICATOR
            || t == EntityType.EVOKER;
    }
}
