package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityTiger;
import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Moose;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemYoungThreatTargetGoal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityTiger} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsTigerPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityTiger self)) return;
        // Cub defense — priority 2 (a tigress drives rivals off her cubs): strictly below the
        // routine hunt goals below (3/4) and AM's native tiger_targets (4), so it can preempt an
        // in-progress hunt the instant a young_threats predator/scavenger closes on a nearby cub
        // (see the pitfall-1 write-up on EcosystemYoungThreatTargetGoal's targetSelector siblings
        // — equal priority can never interrupt a RUNNING goal, only a strictly lower number can).
        // Ties with AM's native AngerGoal (2, provoked retaliation) benignly — different triggers.
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new EcosystemYoungThreatTargetGoal(self, 24, 20.0D)));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Deer.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !self.isBaby() && super.canUse();
            }
        }));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Moose.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !self.isBaby() && super.canUse();
            }
        }));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Boar.class, 5, true, false, null) {
            @Override
            public boolean canUse() {
                return !self.isBaby() && super.canUse();
            }
        }));
        Class<? extends LivingEntity> amMoose = AlexsMobsPreyClassHelper.getMooseClass();
        if (amMoose != null) {
            self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal(self, amMoose, 5, true, false, null) {
                @Override
                public boolean canUse() {
                    return !self.isBaby() && super.canUse();
                }
            }));
        }
    }
}
