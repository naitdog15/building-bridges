package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistVultureBeakFood;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Strips the beak-food NBT marker from a Vulture's mainhand before its death-loot equipment-slot
 * spawn loop runs — see {@code NaturalistVultureBeakGuardMixin}'s own javadoc for the full
 * "canHoldItem" defect this pairs with.
 *
 * <p>Dispatch mixin onto vanilla {@code LivingEntity} rather than the string-targeted
 * {@code Vulture} — {@code dropAllDeathLoot} is declared there (per this project's TSRG mapping),
 * not on Vulture/PathfinderMob/Mob, and Mixin's refmap AP does not cover a vanilla-inherited
 * method reached through a third-party class reference (see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). Confirmed via bytecode that
 * Vulture's own {@code dropAllDeathLoot()} unconditionally calls
 * {@code super.dropAllDeathLoot()} as its very first instruction, so a HEAD inject on
 * {@code LivingEntity} still runs before Naturalist's own equipment-slot spawn loop.
 */
@Mixin(LivingEntity.class)
public abstract class NaturalistVultureDeathDropMixin {

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"))
    private void bb$stripBeakMarkerBeforeDeathDrop(DamageSource damageSource, CallbackInfo ci) {
        if (!(((Object) this) instanceof Vulture self)) return;
        NaturalistVultureBeakFood.stripBeakMarker(self.getMainHandItem());
    }
}
