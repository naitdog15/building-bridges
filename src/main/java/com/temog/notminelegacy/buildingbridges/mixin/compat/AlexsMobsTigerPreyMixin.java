package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Moose;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemYoungThreatTargetGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityTiger")
public abstract class AlexsMobsTigerPreyMixin extends Animal {

    protected AlexsMobsTigerPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // Cub defense — priority 2 (a tigress drives rivals off her cubs): strictly below the
        // routine hunt goals below (3/4) and AM's native tiger_targets (4), so it can preempt an
        // in-progress hunt the instant a young_threats predator/scavenger closes on a nearby cub
        // (see the pitfall-1 write-up on EcosystemYoungThreatTargetGoal's targetSelector siblings
        // — equal priority can never interrupt a RUNNING goal, only a strictly lower number can).
        // Ties with AM's native AngerGoal (2, provoked retaliation) benignly — different triggers.
        this.targetSelector.addGoal(2, new EcosystemYoungThreatTargetGoal(this, 24, 20.0D));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Deer.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !AlexsMobsTigerPreyMixin.this.isBaby() && super.canUse();
            }
        });
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Moose.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !AlexsMobsTigerPreyMixin.this.isBaby() && super.canUse();
            }
        });
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Boar.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !AlexsMobsTigerPreyMixin.this.isBaby() && super.canUse();
            }
        });
        Class<? extends LivingEntity> amMoose = AlexsMobsPreyClassHelper.getMooseClass();
        if (amMoose != null) {
            this.targetSelector.addGoal(3, new NearestAttackableTargetGoal(this, amMoose, 5, true, false, null) {
                @Override
                public boolean canUse() {
                    return !AlexsMobsTigerPreyMixin.this.isBaby() && super.canUse();
                }
            });
        }
    }
}
