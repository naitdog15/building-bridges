package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderHolder;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderPredation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Kept targeting {@code Lizard} directly (unlike the other Naturalist compat mixins fixed in
 * this pass) — every method here (registerGoals-via-{@code <init>}, and the
 * {@code buildingbridges$tickCockroachPredation} interface method called from a small dispatch
 * mixin onto vanilla {@code Mob}) needs direct access to this class's own {@code @Unique} state
 * (held cockroach, search/repath cooldowns), so splitting the STATE off to a shared vanilla
 * ancestor was never an option — see {@code NaturalistLizardCockroachTickMixin} for the aiStep
 * dispatch half.
 *
 * <p>{@code registerGoals} uses a {@code <init>} TAIL inject rather than a {@code registerGoals}
 * inject: confirmed via bytecode that Lizard's own {@code registerGoals()} never calls
 * {@code super.registerGoals()} at all (it fully replaces the native goal set), so an inject on
 * ANY vanilla ancestor would never fire. {@code <init>} is a JVM-reserved method name (like
 * {@code <clinit>}), never SRG-remapped, so it needs no refmap coverage at all — and by the time
 * Lizard's own constructor body (anything after its {@code super(...)} call) runs, the Mob
 * constructor further up the chain has already called {@code registerGoals()} internally, so a
 * TAIL inject here reaches the goalSelector/targetSelector after every native goal is registered
 * — functionally identical to the original TAIL-on-registerGoals design.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Lizard", remap = false)
public abstract class NaturalistLizardCockroachPredationMixin extends TamableAnimal implements CockroachSpiderHolder {
    @Unique
    private LivingEntity buildingbridges$heldCockroach;

    @Unique
    private static final double BUILDINGBRIDGES_COCKROACH_TARGET_RANGE = 10.0D;

    @Unique
    private static final int BUILDINGBRIDGES_COCKROACH_TARGET_INTERVAL = 20;

    @Unique
    private static final int BUILDINGBRIDGES_COCKROACH_REPATH_INTERVAL = 10;

    @Unique
    private int buildingbridges$targetSearchCooldown;

    @Unique
    private int buildingbridges$repathCooldown;

    protected NaturalistLizardCockroachPredationMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void buildingbridges$targetCockroaches(EntityType<? extends TamableAnimal> entityType, Level level, CallbackInfo ci) {
        Class<? extends LivingEntity> cockroachClass = CockroachSpiderPredation.getCockroachClass();
        if (cockroachClass == null) {
            return;
        }

        this.goalSelector.addGoal(5, new MeleeAttackGoal(this, 1.2D, true));
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(
                this,
                cockroachClass,
                5,
                true,
                false,
                entity -> CockroachSpiderPredation.isCockroach(entity)
                        && !buildingbridges$isCockroachHeld(entity)
                        && !this.isOrderedToSit()
        ));
    }

    @Override
    public void buildingbridges$tickCockroachPredation() {
        if (this.level().isClientSide || !this.isAlive() || this.isOrderedToSit()) {
            return;
        }

        if (this.buildingbridges$heldCockroach != null) {
            this.buildingbridges$tickHeldCockroach();
            return;
        }

        this.buildingbridges$updateCockroachTarget();

        LivingEntity target = this.getTarget();
        if (target != null && CockroachSpiderPredation.isCockroach(target) && this.distanceToSqr(target) <= 1.25D) {
            this.buildingbridges$holdCockroach(target);
            return;
        }

        AABB grabBox = this.getBoundingBox().inflate(0.3D, 0.15D, 0.3D);
        List<LivingEntity> nearbyCockroaches = this.level().getEntitiesOfClass(
                LivingEntity.class,
                grabBox,
                entity -> entity.isAlive()
                        && CockroachSpiderPredation.isCockroach(entity)
                        && !buildingbridges$isCockroachHeld(entity)
        );
        if (!nearbyCockroaches.isEmpty()) {
            this.buildingbridges$holdCockroach(nearbyCockroaches.get(0));
        }
    }

    @Override
    public void buildingbridges$onSpiderHurt() {
        if (!this.level().isClientSide && this.buildingbridges$heldCockroach != null) {
            this.buildingbridges$dropCockroach(true);
        }
    }

    @Unique
    private void buildingbridges$tickHeldCockroach() {
        LivingEntity cockroach = this.buildingbridges$heldCockroach;
        if (!cockroach.isAlive() || cockroach.level() != this.level() || this.isOrderedToSit()) {
            this.buildingbridges$dropCockroach(false);
            return;
        }

        this.getNavigation().stop();
        this.setTarget(cockroach);
        cockroach.stopRiding();
        if (cockroach instanceof Mob cockroachMob) {
            cockroachMob.getNavigation().stop();
        }
        cockroach.setPos(this.buildingbridges$getMouthPosition());
        cockroach.setDeltaMovement(Vec3.ZERO);
        cockroach.setYRot(this.getYRot());
        cockroach.setXRot(this.getXRot());
        cockroach.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0, false, true));

        if (this.tickCount % 20 == 0) {
            cockroach.hurt(this.damageSources().mobAttack(this), 1.0F);
        }
    }

    @Unique
    private void buildingbridges$holdCockroach(LivingEntity cockroach) {
        this.buildingbridges$heldCockroach = cockroach;
        this.getNavigation().stop();
        this.setTarget(cockroach);
        if (cockroach instanceof CockroachHeldState heldState) {
            heldState.buildingbridges$setHeldBySpider(this);
        }
    }

    @Unique
    private void buildingbridges$dropCockroach(boolean throwCockroach) {
        LivingEntity cockroach = this.buildingbridges$heldCockroach;
        this.buildingbridges$heldCockroach = null;
        if (cockroach == null) {
            return;
        }

        if (cockroach instanceof CockroachHeldState heldState) {
            heldState.buildingbridges$setHeldBySpider(null);
        }
        if (throwCockroach && cockroach.isAlive()) {
            Vec3 look = this.getLookAngle().multiply(0.22D, 0.0D, 0.22D);
            cockroach.setDeltaMovement(look.x, 0.12D, look.z);
            cockroach.hurtMarked = true;
        }
    }

    @Unique
    private Vec3 buildingbridges$getMouthPosition() {
        Vec3 look = this.getLookAngle().multiply(0.32D, 0.0D, 0.32D);
        return new Vec3(this.getX() + look.x, this.getY() + this.getBbHeight() * 0.35D, this.getZ() + look.z);
    }

    @Unique
    private void buildingbridges$updateCockroachTarget() {
        LivingEntity currentTarget = this.getTarget();
        if (!buildingbridges$isValidCockroachTarget(currentTarget)) {
            this.setTarget(null);
            if (this.buildingbridges$targetSearchCooldown > 0) {
                this.buildingbridges$targetSearchCooldown--;
                return;
            }
            this.buildingbridges$targetSearchCooldown = BUILDINGBRIDGES_COCKROACH_TARGET_INTERVAL;
            currentTarget = this.buildingbridges$findNearestCockroachTarget();
            if (currentTarget != null) {
                this.setTarget(currentTarget);
                this.buildingbridges$repathCooldown = 0;
            }
        }

        if (currentTarget == null) {
            return;
        }
        if (this.buildingbridges$repathCooldown > 0) {
            this.buildingbridges$repathCooldown--;
            return;
        }
        this.buildingbridges$repathCooldown = BUILDINGBRIDGES_COCKROACH_REPATH_INTERVAL;
        this.getNavigation().moveTo(currentTarget, 1.2D);
    }

    @Unique
    private LivingEntity buildingbridges$findNearestCockroachTarget() {
        AABB searchBox = this.getBoundingBox().inflate(BUILDINGBRIDGES_COCKROACH_TARGET_RANGE, 4.0D,
                BUILDINGBRIDGES_COCKROACH_TARGET_RANGE);
        LivingEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, searchBox,
                NaturalistLizardCockroachPredationMixin::buildingbridges$isValidCockroachTarget)) {
            double distance = this.distanceToSqr(entity);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = entity;
            }
        }
        return nearest;
    }

    @Unique
    private static boolean buildingbridges$isValidCockroachTarget(LivingEntity entity) {
        return entity != null
                && entity.isAlive()
                && CockroachSpiderPredation.isCockroach(entity)
                && !buildingbridges$isCockroachHeld(entity);
    }

    @Unique
    private static boolean buildingbridges$isCockroachHeld(LivingEntity entity) {
        return entity instanceof CockroachHeldState heldState && heldState.buildingbridges$isHeldBySpider();
    }
}
