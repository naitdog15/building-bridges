package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityKangaroo;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMKangarooJoeyDefenseGoal;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Root bridge mixin for AM's {@code EntityKangaroo}.
 *
 * <p>Wires {@code data/buildingbridges/ecosystem/kangaroo.json}'s {@code young_threats} list
 * to a real joey-defense reaction ({@link AMKangarooJoeyDefenseGoal}, targetSelector priority 4
 * — below native {@code OwnerHurtByTargetGoal}(1)/{@code OwnerHurtTargetGoal}(2)/
 * {@code AnimalAIHurtByTargetNotBaby}(3), so genuine self/owner-defense always wins a tie).
 * Nothing else is needed to make an adult actually box the threat off: AM's own native
 * {@code KangarooAIMelee} (goalSelector priority 1, a plain {@code MeleeAttackGoal} subclass)
 * already handles the approach and ANIMATION_KICK/PUNCH retaliation the instant a target is set.
 *
 * <h3>Guard</h3>
 * Gated on {@code alexsmobs} only in {@code BuildingBridgesMixinPlugin}, same group as the
 * elephant/rhino bridge mixins.
 */
/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityKangaroo} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMKangarooBridgeMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$addJoeyDefenseGoal(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityKangaroo self)) return;
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmMegafaunaToggle::on, new AMKangarooJoeyDefenseGoal(self)));
    }
}
