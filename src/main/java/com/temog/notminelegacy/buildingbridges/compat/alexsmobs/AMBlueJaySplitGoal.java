package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Makes a raccoon-bonded jay independently fly around nearby instead of following/perching —
 * either ambiently ("occasionally leaves and flies nearby, but always comes back") or as a brief
 * flight reaction to non-attacker ("natural") damage. Purely reactive to a timer owned by
 * {@code IAMBlueJayBridge}; see {@code AMBlueJayBridgeMixin}'s team-tick section for what starts
 * the timer.
 *
 * <p>Registered at goal priority 4 — lower than {@code AIFollowFeederOrRaccoon} (5), so it
 * preempts the follow/perch behaviour while the timer is running. Once it expires, this goal's
 * {@code canUse()} goes false and the native follow goal regains control, bringing the jay back.
 * Claims only MOVE (not LOOK) so look-around goals aren't blocked while wandering.
 */
public class AMBlueJaySplitGoal extends Goal {

    private final PathfinderMob jay;
    private final EntityBlueJay amJay;
    private final IAMBlueJayBridge bridge;
    private int repathTicks;

    public AMBlueJaySplitGoal(PathfinderMob jay) {
        this.jay = jay;
        this.amJay = (EntityBlueJay) jay;
        this.bridge = (IAMBlueJayBridge) jay;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return bridge.buildingbridges$isSplitting() && jay.getTarget() == null && !jay.isVehicle();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        if (amJay.isPassenger()) {
            amJay.stopRiding();
        }
        amJay.setFlying(true);
        this.repathTicks = 0;
    }

    @Override
    public void tick() {
        if (--repathTicks > 0) {
            return;
        }
        Vec3 next = amJay.getBlockInViewAway(anchorPosition(), 0);
        if (next == null) {
            return;
        }
        this.repathTicks = 40 + jay.getRandom().nextInt(40);
        jay.getMoveControl().setWantedPosition(next.x, next.y, next.z, 1F);
    }

    @Override
    public void stop() {
        jay.getNavigation().stop();
    }

    private Vec3 anchorPosition() {
        Entity raccoon = amJay.getRaccoon();
        return raccoon != null ? raccoon.position() : amJay.position();
    }
}
