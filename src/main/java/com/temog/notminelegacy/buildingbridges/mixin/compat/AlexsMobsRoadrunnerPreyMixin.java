package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityRoadrunner;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.temog.notminelegacy.buildingbridges.ecosystem.CritterPrey;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.starfish_studios.naturalist.common.entity.Snake;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityRoadrunner} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsRoadrunnerPreyMixin {

    @Unique
    private static final ResourceLocation BUILDINGBRIDGES_RATTLESNAKE_ID =
            new ResourceLocation("naturalist", "rattlesnake");

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityRoadrunner self)) return;
        // FX-07f rivalry re-point: the native target-1 goal is hardcoded to AM's
        // EntityRattlesnake class and went dead when that snake was spawn-suppressed.
        // Same numbers as native (interval 55, mustSee + mustReach), aimed at the
        // canonical naturalist:rattlesnake (rattlesnake only — never the other two
        // Snake-class variants).
        self.targetSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Snake.class, 55, true, true,
                entity -> BUILDINGBRIDGES_RATTLESNAKE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType())))));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Caterpillar.class, 5, true, false, null)));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Snail.class, 5, true, false, null)));
        if (CritterPrey.cacLoaded()) self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Mob.class, 5, true, false,
                e -> CritterPrey.isCritterSnail(e) && !EcosystemTameGuard.isProtectedPet(e))));
    }
}
