package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.TemperatureAddOn;
import com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersTemperatureMath;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;

/**
 * Temperature Immunity's pull toward the middle, applied at the RETURN of LSO's {@code tickTemperature(FF)V} with priority 2000: after LSO Lite's Cold Damping
 * (1000) and the armour speed lever (1500), so the pull has the last word on the recalculation's step. Moves the body toward 20 by the add-on's share of the
 * distance, never past 20. Needs no Tinkers class (only the add-on seam), server side only (the player is captured at {@code tickUpdate} HEAD), inert when no
 * add-on is installed.
 */
@Pseudo
@Mixin(targets = "sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability", remap = false, priority = 2000)
public abstract class LsoTinkersPullMixin {
    @Unique
    private Player buildingbridges$pullPlayer;

    @Inject(method = "tickUpdate(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraftforge/event/TickEvent$Phase;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void buildingbridges$pullCapture(Player player, Level level, TickEvent.Phase phase, CallbackInfo ci) {
        buildingbridges$pullPlayer = level != null && !level.isClientSide() ? player : null;
    }

    @Inject(method = "tickTemperature(FF)V", at = @At("RETURN"), remap = false, require = 0)
    private void buildingbridges$pull(float currentTemp, float destination, CallbackInfo ci) {
        TemperatureAddOn addOn = ArmourTemperatureState.addOn;
        Player player = buildingbridges$pullPlayer;
        if (addOn == null || player == null) {
            return;
        }
        float k = addOn.pull(player);
        if (k <= 0.0f) {
            return;
        }
        TemperatureCapability self = (TemperatureCapability) (Object) this;
        float now = self.getTemperatureLevel();
        float pulled = TinkersTemperatureMath.applyPull(now, k);
        if (pulled != now) {
            self.setTemperatureLevel(pulled);
        }
    }
}
