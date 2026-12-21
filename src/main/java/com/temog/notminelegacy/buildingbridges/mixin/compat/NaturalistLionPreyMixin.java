package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Giraffe;
import com.starfish_studios.naturalist.common.entity.Lion;
import com.starfish_studios.naturalist.common.entity.Moose;
import com.starfish_studios.naturalist.common.entity.Zebra;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistLionCubDefenseGoal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — {@code registerGoals} is declared directly there;
 * injecting into a string-targeted {@code Lion} reference fails at runtime (Mixin's refmap AP
 * does not generate coverage for a vanilla-inherited method reached through a third-party class
 * reference). Confirmed via bytecode that {@code Lion.registerGoals()} unconditionally calls
 * {@code super.registerGoals()} at its very first instruction, so a TAIL inject here still runs
 * after every native goal is registered.
 */
@Mixin(Mob.class)
public abstract class NaturalistLionPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addPreyTargets(CallbackInfo ci) {
        if (!(((Object) this) instanceof Lion self)) return;

        // Cub defense — priority 2, strictly below the prey targets (3/4/5) below it, so it can
        // preempt an in-progress prey chase the instant a young_threats-listed predator or
        // scavenger closes on a nearby cub (an equal-priority reactive goal can never interrupt a
        // RUNNING goal — WrappedGoal.canBeReplacedBy requires a strictly lower priority number).
        // Ties with Naturalist's own lion_hostiles night-hunt goal (also priority 2) — acceptable,
        // matching the same "situational cub-safety tier" AMRhinocerosCalfDefenseGoal sits at
        // relative to that species' always-active threat goal.
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NaturalistLionCubDefenseGoal(self)));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Deer.class, 5, true, false, entity -> !self.isBaby())));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Zebra.class, 5, true, false, entity -> !self.isBaby())));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Boar.class, 5, true, false, entity -> !self.isBaby())));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Moose.class, 5, true, false, entity -> !self.isBaby())));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Giraffe.class, 5, true, false, entity -> !self.isBaby())));
        self.targetSelector.addGoal(5, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Rabbit.class, 5, true, false, entity -> !self.isBaby())));
        if (ModList.get().isLoaded("alexsmobs")) {
            buildingbridges$addAmPrey(self);
        }
    }

    private static void buildingbridges$addAmPrey(Lion self) {
        try {
            @SuppressWarnings("unchecked")
            Class<? extends LivingEntity> gazelleClass = (Class<? extends LivingEntity>)
                Class.forName("com.github.alexthe666.alexsmobs.entity.EntityGazelle");
            self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, gazelleClass, 5, true, false, entity -> !self.isBaby())));
        } catch (ClassNotFoundException ignored) {}
        Class<? extends LivingEntity> amMoose = AlexsMobsPreyClassHelper.getMooseClass();
        if (amMoose != null) {
            self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, amMoose, 5, true, false, entity -> !self.isBaby())));
        }
    }
}
