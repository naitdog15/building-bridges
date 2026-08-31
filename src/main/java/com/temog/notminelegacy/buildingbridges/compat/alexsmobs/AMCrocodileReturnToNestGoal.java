package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

import java.util.EnumSet;

/**
 * The other half of the nest-defense leash: once {@link AMCrocodileNestDefenseGoal} drops a
 * pursuit (threat gone, out of leash range, or the pursuit timer expired), this goal walks the
 * crocodile back to the nest it was defending instead of leaving it wherever the chase ended.
 * Direct port of {@code AMRhinocerosReturnHomeGoal}'s hysteresis shape, adapted from a moving
 * {@code LivingEntity} anchor to a static {@code BlockPos} nest anchor.
 *
 * <p><b>Runtime-discovered correction:</b> unlike the rhino, {@code EntityCrocodile} does NOT use
 * Citadel's {@code AdvancedPathNavigate} — its {@code updateNavigation()} swaps between its own
 * {@code GroundPathNavigatorWide} and {@code SemiAquaticPathNavigator}, both plain vanilla {@code
 * PathNavigation} subclasses. A {@code runClient} boot smoke-test caught this as a
 * {@code ClassCastException} on spawn before this fix — confirms compiling clean is not the same
 * as a mixin's injected code being correct; the wrong-navigator-type assumption came from copying
 * the rhino bridge's pattern without independently re-verifying Crocodile's own navigator type.
 */
public class AMCrocodileReturnToNestGoal extends Goal {

    private static final double SPEED = 1.15;
    private static final int CANUSE_INTERVAL = 10;
    private static final int REPATH_INTERVAL = 15;

    private final EntityCrocodile crocodile;
    private final PathNavigation navigation;

    private BlockPos home;
    private int canUseCooldown;
    private int repathCooldown;

    public AMCrocodileReturnToNestGoal(EntityCrocodile crocodile) {
        this.crocodile = crocodile;
        this.navigation = crocodile.getNavigation();
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (crocodile.isBaby()) return false;
        if (canUseCooldown-- > 0) return false;
        canUseCooldown = CANUSE_INTERVAL;

        if (crocodile.getTarget() != null) return false;

        BlockPos anchor = NestDefenseSupport.getAnchor(crocodile);
        if (anchor == null) return false;
        if (crocodile.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.RETURN_TRIGGER * NestDefenseSupport.RETURN_TRIGGER) return false;

        this.home = anchor;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (crocodile.getTarget() != null) return false;
        if (this.home == null) return false;
        return crocodile.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5)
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
