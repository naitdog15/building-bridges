package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.temog.notminelegacy.buildingbridges.ecosystem.CritterPrey;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemSmallPreyTargetGoal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityBlueJay} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsBluejayPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityBlueJay self)) return;
        // BlueJayAIMelee already registered — just add targets
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Caterpillar.class, 5, true, false, null)));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Butterfly.class, 5, true, false, null)));
        self.targetSelector.addGoal(5, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Snail.class, 5, true, false, null)));
        if (CritterPrey.cacLoaded()) self.targetSelector.addGoal(5, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Mob.class, 5, true, false,
                e -> CritterPrey.isCritterSnail(e) && !EcosystemTameGuard.isProtectedPet(e))));
        // data/buildingbridges/ecosystem/blue_jay.json's small_prey (fly/dragonfly/cockroach/
        // leafcutter_ant) alongside — not replacing — the hardcoded goals above, so editing that
        // JSON actually changes hunt behaviour.
        self.targetSelector.addGoal(6, SwitchedGoal.on(AmNatPredationToggle::on, new EcosystemSmallPreyTargetGoal(self, 5)));
    }
}
