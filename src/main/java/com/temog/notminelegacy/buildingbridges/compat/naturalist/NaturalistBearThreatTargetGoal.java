package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.starfish_studios.naturalist.common.entity.Bear;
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
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * HOSTILE / FERAL (temper 4-5) wild adult bears are indiscriminately aggressive — they aggro
 * on sight against essentially every living thing nearby, not a small "threat" whitelist.
 *
 * The bear targets any {@link Mob} or survival {@link Player} in range EXCEPT the species in
 * its ecosystem "neutral" set (data/buildingbridges/ecosystem/bear.json), which holds:
 *   - all bears (naturalist bear, polar bear, grizzly, dropbear, sea bear) — never attacked;
 *     two eligible wild bears stage a scripted {@link NaturalistBearStandoffGoal} instead.
 *   - creepers and endermen — the two vanilla mobs a tempered bear leaves well alone.
 *
 * Tamed bears (temper capped at 3) never reach this goal. Like the other bear target goals it
 * is a proper {@link TargetGoal} subclass so all cheap pre-checks (temper, tame, sleeping,
 * existing target) run BEFORE the entity scan — the vast majority of bears skip the scan
 * entirely. Fire-and-forget: sets the target once, then BearMeleeAttackGoal takes over.
 */
public class NaturalistBearThreatTargetGoal extends TargetGoal {

    private static final double SCAN_RADIUS   = 16.0;
    private static final int    SCAN_INTERVAL = 30;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private final ResourceLocation bearTypeId;
    private LivingEntity threatTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public NaturalistBearThreatTargetGoal(PathfinderMob bear) {
        super(bear, true);
        this.bear       = bear;
        this.tame       = (IBearTameCompanion) bear;
        this.bearTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        // All cheap pre-checks before any entity scan.
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isTame()) return false;                 // wild bears only
        if (tame.buildingbridges$getTemper() < 4) return false;          // HOSTILE / FERAL only
        if (bear.getTarget() != null) return false;                      // already fighting — don't thrash targets
        if (tame.buildingbridges$isForagingBreakoff()) return false;     // broke off to eat — don't re-aggro yet
        Bear natBear = (Bear) (Object) bear;
        if (natBear.isSleeping() || natBear.isEating()) return false;    // asleep / mid-meal — no on-sight aggro
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        // spec may be null if the datapack has no bear ecosystem file — then nothing is spared
        // except the hardcoded player/armor-stand rules below.
        EcosystemSpec spec = bearTypeId != null ? EcosystemLoader.get(bearTypeId) : null;

        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            bear.getBoundingBox().inflate(SCAN_RADIUS, 4.0, SCAN_RADIUS),
            e -> e.isAlive() && e != bear && isHostileToward(e, spec));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        threatTarget = nearest;
        return nearest != null;
    }

    /**
     * A tempered bear attacks everything it can see EXCEPT:
     *   - species in its ecosystem "neutral" set (all bears → standoff, plus creepers/endermen)
     *   - creative / spectator players
     *   - living entities that are neither a mob nor a player (e.g. armor stands)
     */
    private boolean isHostileToward(LivingEntity e, @Nullable EcosystemSpec spec) {
        if (EcosystemTameGuard.isProtectedPet(e)) return false;  // never aggro a tamed CAC pet
        EntityType<?> type = e.getType();
        if (spec != null && spec.isNeutral(type)) return false;   // bears (→ standoff), creepers, endermen
        if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
        return e instanceof Mob;                                  // any other mob; excludes armor stands etc.
    }

    @Override
    public boolean canContinueToUse() {
        return false; // fire-and-forget
    }

    @Override
    public void start() {
        bear.setTarget(threatTarget);
        threatTarget = null;
        super.start();
    }
}
