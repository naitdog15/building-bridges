package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.EggBlockBridge;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

import java.util.EnumSet;

/**
 * The leash half of Alligator's nest defense. Native Naturalist code has proximity-based
 * aggression (targetSelector priority 1) but nothing at all bringing the alligator back once the
 * threat is gone — this goal closes that gap, walking back to the nearest egg once idle and far
 * from it. Alligator uses a custom {@code MMPathNavigatorGround} but it's a standard vanilla-style
 * {@code PathNavigation} subclass (no Citadel quirk), so plain {@code moveTo(x,y,z,speed)} works.
 */
public class AlligatorReturnToNestGoal extends Goal {

    private static final double SPEED = 1.15;
    private static final int CANUSE_INTERVAL = 10;
    private static final int REPATH_INTERVAL = 15;

    private final Alligator alligator;
    private final PathNavigation navigation;

    private BlockPos home;
    private int canUseCooldown;
    private int repathCooldown;

    public AlligatorReturnToNestGoal(Alligator alligator) {
        this.alligator = alligator;
        this.navigation = alligator.getNavigation();
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (alligator.isBaby()) return false;
        if (canUseCooldown-- > 0) return false;
        canUseCooldown = CANUSE_INTERVAL;

        if (alligator.getTarget() != null) return false;

        // Prefer the anchor captured when nest defense started (the egg the alligator was
        // actually guarding) — the crocodile/caiman return goals' semantics. The fresh area
        // scan is only the fallback for an alligator that wandered off without ever having
        // defended (native proximity aggro needs no BB goal, so no anchor was captured).
        BlockPos anchor = NestDefenseSupport.getAnchor(alligator);
        if (anchor == null) {
            anchor = EggBlockBridge.findNearestReptileEgg(
                    alligator.level(), alligator.blockPosition(), NestDefenseSupport.ANCHOR_SEARCH_RADIUS);
        }
        if (anchor == null) return false;
        if (alligator.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.RETURN_TRIGGER * NestDefenseSupport.RETURN_TRIGGER) return false;

        this.home = anchor;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (alligator.getTarget() != null) return false;
        if (this.home == null) return false;
        return alligator.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5)
                > NestDefenseSupport.RETURN_SETTLE * NestDefenseSupport.RETURN_SETTLE;
    }

    @Override
    public void start() {
        this.repathCooldown = 0;
    }

    @Override
    public void tick() {
        if (this.home == null) return;
        if (--repathCooldown <= 0) {
            repathCooldown = REPATH_INTERVAL;
            navigation.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, SPEED);
        }
    }

    @Override
    public void stop() {
        this.home = null;
        navigation.stop();
    }
}
