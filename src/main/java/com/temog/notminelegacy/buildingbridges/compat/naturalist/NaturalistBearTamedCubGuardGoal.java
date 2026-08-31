package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Bear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.List;

/**
 * Proactive cub-defense for TAMED adult bears — the tamed-bear counterpart to
 * {@link NaturalistBearGuardCubGoal} (wild-only, raiders/villagers).
 *
 * <p>A wild bear's proactive coverage against players comes for free once its temper escalates
 * to Protective/Enraged (temper 4-5, via {@code setCubProtective()}/{@code lockTemper()}):
 * {@link NaturalistBearThreatTargetGoal} then makes it indiscriminately hostile to everyone
 * nearby. Tamed bears never reach that temper ceiling (capped at 3, "Wary"), so without this
 * goal a tamed bear only reacts to a cub-threatening stranger AFTER the cub is actually hurt
 * ({@link NaturalistBearProtectCubGoal}, purely reactive). This goal fires pre-emptively: once
 * a cub is nearby, an untrusted player nearby too is targeted immediately — no hit required.
 *
 * <p>Uses the shared {@link com.temog.notminelegacy.buildingbridges.compat.IPlayerTrustBridge}
 * check: a nearby player who ISN'T this bear's tamed owner is treated as a threat. The owner is
 * never targeted here — they only ever become a target via the cub-hurt exception already
 * handled in {@link NaturalistBearProtectCubGoal}; this goal doesn't touch that path.
 *
 * <p>Temper gate: ≥ 3 (Wary) — matches {@code NaturalistBearProtectCubGoal}'s reactive floor,
 * so "notices a stranger near the cub" and "retaliates once the cub is hurt" kick in together.
 */
public class NaturalistBearTamedCubGuardGoal extends TargetGoal {

    private static final double CUB_RADIUS    = 16.0;
    private static final double SCAN_RADIUS   = 20.0;
    private static final int    SCAN_INTERVAL = 20;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity strangerTarget;
    private int scanCooldown;

    public NaturalistBearTamedCubGuardGoal(PathfinderMob bear) {
        super(bear, true);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false;
        if (!tame.buildingbridges$isTame()) return false;                 // wild bears use GuardCubGoal instead
        if (tame.buildingbridges$getTemper() < 3) return false;           // Wary+ only
        if (bear.getTarget() != null) return false;                       // already fighting — don't thrash targets
        if (tame.buildingbridges$isForagingBreakoff()) return false;      // broke off to eat — don't re-aggro yet
        if (!(bear.level() instanceof ServerLevel sl)) return false;
        if (bear instanceof Bear natBear && (natBear.isSleeping() || natBear.isEating())) return false;

        // Cubs-nearby check first — skip the player scan if no cubs present.
        boolean hasCub = !sl.getEntitiesOfClass(
            Bear.class,
            bear.getBoundingBox().inflate(CUB_RADIUS, 8.0, CUB_RADIUS),
            e -> e.isBaby() && e != bear
        ).isEmpty();
        if (!hasCub) return false;

        List<Player> candidates = sl.getEntitiesOfClass(Player.class,
            bear.getBoundingBox().inflate(SCAN_RADIUS, 8.0, SCAN_RADIUS),
            p -> p.isAlive() && !p.isCreative() && !p.isSpectator()
                && !tame.buildingbridges$isTrustedPlayer(p));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (Player p : candidates) {
            double d = bear.distanceToSqr(p);
            if (d < nearestDist && this.canAttack(p, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = p;
            }
        }
        strangerTarget = nearest;
        return nearest != null;
    }

    @Override
    public boolean canContinueToUse() { return false; } // fire-and-forget; melee goal takes over

    @Override
    public void start() {
        bear.setTarget(strangerTarget);
        strangerTarget = null;
        super.start();
    }
}
