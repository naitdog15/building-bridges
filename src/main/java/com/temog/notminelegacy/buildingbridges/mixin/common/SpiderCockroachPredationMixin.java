package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderHolder;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderPredation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(Spider.class)
public abstract class SpiderCockroachPredationMixin extends Monster implements CockroachSpiderHolder {
    @Unique
    private LivingEntity buildingbridges$heldCockroach;

    protected SpiderCockroachPredationMixin(EntityType<? extends Monster> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$targetCockroaches(CallbackInfo ci) {
        Class<? extends LivingEntity> cockroachClass = CockroachSpiderPredation.getCockroachClass();
        if (cockroachClass != null) {
            this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(
                    this,
                    cockroachClass,
                    5,
                    true,
                    false,
                    entity -> CockroachSpiderPredation.isCockroach(entity)
                            && !buildingbridges$isCockroachHeld(entity)
            ));
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void buildingbridges$tickCockroachPredation(CallbackInfo ci) {
        if (this.level().isClientSide || !this.isAlive()) {
            return;
        }

        if (this.buildingbridges$heldCockroach != null) {
            this.buildingbridges$tickHeldCockroach();
            return;
        }

        LivingEntity target = this.getTarget();
        if (target != null && CockroachSpiderPredation.isCockroach(target) && this.distanceToSqr(target) <= 1.45D) {
            this.buildingbridges$holdCockroach(target);
            return;
        }

        AABB grabBox = this.getBoundingBox().inflate(0.35D, 0.2D, 0.35D);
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
        if (!cockroach.isAlive() || cockroach.level() != this.level()) {
            this.buildingbridges$dropCockroach(false);
            return;
        }

        if (this.horizontalCollision || this.onClimbable()) {
            this.buildingbridges$dropCockroach(true);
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
            Vec3 look = this.getLookAngle().multiply(0.28D, 0.0D, 0.28D);
            cockroach.setDeltaMovement(look.x, 0.18D, look.z);
            cockroach.hurtMarked = true;
        }
    }

    @Unique
    private Vec3 buildingbridges$getMouthPosition() {
        Vec3 look = this.getLookAngle().multiply(0.42D, 0.0D, 0.42D);
        return new Vec3(this.getX() + look.x, this.getY() + this.getBbHeight() * 0.45D, this.getZ() + look.z);
    }

    @Unique
    private static boolean buildingbridges$isCockroachHeld(LivingEntity entity) {
        return entity instanceof CockroachHeldState heldState && heldState.buildingbridges$isHeldBySpider();
    }
}
