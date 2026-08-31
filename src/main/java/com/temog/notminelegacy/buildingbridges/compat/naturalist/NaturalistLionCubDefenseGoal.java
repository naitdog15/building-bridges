package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Lion;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * A lioness drives {@code young_threats}-listed predators/scavengers off her cubs.
 *
 * <p>Mirrors {@code AMElephantCalfDefenseGoal}/{@code AMRhinocerosCalfDefenseGoal}'s two-stage
 * scan, minus the AM bridges' untrusted-player check — Naturalist's {@code Lion} has no owner
 * concept ({@code isFood()} hard-returns false; it is neither tameable nor breedable), so only
 * the {@code data/buildingbridges/ecosystem/lion.json} {@code young_threats} roster (tiger, snow
 * leopard, crocodilians, komodo dragon, anaconda, dropbear, wolf, maned wolf, tasmanian devil,
 * vulture, bear/grizzly) is consulted.
 *
 * <ol>
 *   <li>Check if any baby {@code naturalist:lion} is within {@link #CUB_SCAN_RADIUS}. If none,
 *       return false immediately — no expensive second scan.</li>
 *   <li>Scan {@link #CUB_DEFENSE_RADIUS} for entities on the {@code young_threats} list.</li>
 * </ol>
 *
 * <p>Fire-and-forget: sets the target once; Lion's own native {@code MeleeAttackGoal}
 * (goalSelector priority 1) handles the rest.
 */
public class NaturalistLionCubDefenseGoal extends TargetGoal {

    private static final double CUB_SCAN_RADIUS    = 20.0;
    private static final double CUB_DEFENSE_RADIUS = 24.0;
    private static final int    SCAN_INTERVAL      = 20;

    private final Lion lion;
    private final ResourceLocation lionTypeId;

    private LivingEntity defenseTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public NaturalistLionCubDefenseGoal(Lion lion) {
        super(lion, true);
        this.lion       = lion;
        this.lionTypeId = ForgeRegistries.ENTITY_TYPES.getKey(lion.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        if (lion.isBaby()) return false; // cubs don't defend other cubs
        if (!(lion.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = lionTypeId != null ? EcosystemLoader.get(lionTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        // Stage 1 — is there a cub nearby to protect?
        EntityType<?> ownType = lion.getType();
        boolean cubNearby = !sl.getEntitiesOfClass(Lion.class,
            lion.getBoundingBox().inflate(CUB_SCAN_RADIUS, 6.0, CUB_SCAN_RADIUS),
            cub -> cub.isBaby() && cub.getType() == ownType
        ).isEmpty();
        if (!cubNearby) return false;

        // Stage 2 — is there a cub-threat nearby?
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            lion.getBoundingBox().inflate(CUB_DEFENSE_RADIUS, 5.0, CUB_DEFENSE_RADIUS),
            e -> e.isAlive() && e != lion && spec.isYoungThreat(e.getType()));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = lion.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        defenseTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — we inherit
    // TargetGoal.canContinueToUse() so the acquired cub-threat persists through the pursuit
    // instead of being nulled a couple of ticks after start() by TargetGoal.stop().

    @Override
    public void start() {
        lion.setTarget(defenseTarget);
        defenseTarget = null;
        super.start();
    }
}
