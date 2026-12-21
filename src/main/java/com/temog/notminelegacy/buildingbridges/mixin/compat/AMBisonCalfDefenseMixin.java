package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityBison;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMBisonCalfDefenseGoal;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the calf-defense targeting goal to AM's Bison — see {@link AMBisonCalfDefenseGoal} for
 * the full rationale. AM's own {@code EntityBison.registerGoals} occupies {@code targetSelector}
 * priorities 1 ({@code AIAttackNearPlayers}) and 2 ({@code AnimalAIHurtByTargetNotBaby}),
 * confirmed by direct source read, so priority 3 is free — the same slot
 * {@code AMRhinocerosCalfDefenseGoal}/{@code AMElephantCalfDefenseGoal} use below their own
 * species' primary threat goal.
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityBison} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMBisonCalfDefenseMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addCalfDefense(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityBison self)) return;
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMBisonCalfDefenseGoal(self)));
    }
}
