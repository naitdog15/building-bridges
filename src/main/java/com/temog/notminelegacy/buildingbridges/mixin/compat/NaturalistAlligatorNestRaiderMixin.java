package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorNestRaiderPreemptGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds {@link AlligatorNestRaiderPreemptGoal} to Alligator's targetSelector — a dedicated mixin
 * rather than folding into the already-crowded {@code NaturalistAlligatorTargetOverhaulMixin} TAIL
 * inject, which is one of four soft-target mixins on this exact class ({@code
 * NaturalistAlligatorBridgeMixin}, {@code NaturalistAlligatorSwimMixin}, {@code
 * NaturalistAlligatorCombatMixin}, {@code NaturalistAlligatorTargetOverhaulMixin}) and already
 * does a goal-removal-by-reflection dance; a fifth inject body sharing that TAIL point risks
 * Mixin merge-order surprises for no benefit, since this addition has zero interaction with any
 * of that mixin's own goal replacements. Parallels {@code AMCrocodileNestDefenseMixin} /
 * {@code AMCaimanNestDefenseMixin}'s own one-goal-per-mixin pattern.
 *
 * <p>Registered at targetSelector priority 0 — tied with {@code AlligatorOwnerDefenseGoal}
 * (added by {@code NaturalistAlligatorBridgeMixin}, also priority 0). See
 * {@link AlligatorNestRaiderPreemptGoal}'s javadoc for why the tie is safe: both goals claim
 * {@code Goal.Flag.TARGET}, but they are mutually exclusive by tame-state (wild-only vs
 * tamed-only), so they never compete for the flag on the same entity; priority ties are also an
 * established pattern on this exact native class (its own {@code registerGoals()} ties
 * {@code BabyHurtByTargetGoal} and its egg-box nest-defense goal at priority 1).
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator")
public abstract class NaturalistAlligatorNestRaiderMixin extends Animal {

    protected NaturalistAlligatorNestRaiderMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNestRaiderPreempt(CallbackInfo ci) {
        Alligator self = (Alligator) (Object) this;
        this.targetSelector.addGoal(0, new AlligatorNestRaiderPreemptGoal(self));
    }
}
