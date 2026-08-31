package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMKangarooJoeyDefenseGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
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
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityKangaroo", remap = false)
public abstract class AMKangarooBridgeMixin extends TamableAnimal {

    protected AMKangarooBridgeMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void bb$addJoeyDefenseGoal(CallbackInfo ci) {
        this.targetSelector.addGoal(4, new AMKangarooJoeyDefenseGoal(this));
    }
}
