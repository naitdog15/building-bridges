package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

import java.util.EnumSet;

/**
 * Caiman counterpart to {@link AMCrocodileReturnToNestGoal}. Unlike Crocodile, {@code
 * EntityCaiman} does not override {@code createNavigation()} with AM's Citadel {@code
 * AdvancedPathNavigate} — it uses whatever vanilla {@code Mob.createNavigation()} default
 * applies, so a plain vanilla {@link PathNavigation#moveTo(double, double, double, double)} call
 * works here (no {@code moveToXYZ} workaround needed).
 *
 * <p>Registered at goalSelector priority 9, tied with the native {@code
 * SemiAquaticAIRandomSwimming} goal — ties at one priority number are already an established
 * pattern in {@code EntityCaiman}'s own {@code registerGoals()} (priority 1, 7, and 11 each
 * already hold two goals).
 */
public class AMCaimanReturnToNestGoal extends Goal {

    private static final double SPEED = 1.1;
    private static final int CANUSE_INTERVAL = 10;
    private static final int REPATH_INTERVAL = 15;

    private final EntityCaiman caiman;
    private final PathNavigation navigation;

    private BlockPos home;
    private int canUseCooldown;
    private int repathCooldown;

    public AMCaimanReturnToNestGoal(EntityCaiman caiman) {
        this.caiman = caiman;
        this.navigation = caiman.getNavigation();
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (caiman.isBaby()) return false;
        if (canUseCooldown-- > 0) return false;
        canUseCooldown = CANUSE_INTERVAL;

        if (caiman.getTarget() != null) return false;

        BlockPos anchor = NestDefenseSupport.getAnchor(caiman);
        if (anchor == null) return false;
        if (caiman.distanceToSqr(anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5)
                <= NestDefenseSupport.RETURN_TRIGGER * NestDefenseSupport.RETURN_TRIGGER) return false;

        this.home = anchor;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (caiman.getTarget() != null) return false;
        if (this.home == null) return false;
        return caiman.distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5)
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
