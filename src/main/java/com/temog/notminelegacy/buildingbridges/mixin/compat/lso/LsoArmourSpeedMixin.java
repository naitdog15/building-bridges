package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourOutfit;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureMath;
import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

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
 * Speed side of the Armour Temperature bridge. LSO moves the body temperature toward the target once per recalculation in the
 * private {@code tickTemperature(FF)V}; this scales that step by the worn armour's multiplier while the body moves toward the armour's bad
 * side and is already outside 15..25 (cool and metal armour: body below 15 and falling; warm armour: body at 25 and above and rising).
 * Steps toward comfort are untouched. The result is clamped at the destination, so Frostbite and heat stroke still land.
 *
 * <p>Priority 1500 puts it after LSO Lite's Cold Damping (default 1000) on the same RETURN: damping slows the step, this multiplies the
 * damped step. Both work on the delta from the BEFORE value, so the product is the same in either order, and the bridge needs no
 * Lite classes. Server side only: the player is captured at {@code tickUpdate} HEAD.
 *
 * <p>{@code @Pseudo} with a target STRING: without LSO the mixin is skipped silently (no plugin gate needed), and every injector is
 * {@code require = 0}, so a different LSO version that lacks these methods simply leaves the lever unattached.
 */
@Pseudo
@Mixin(targets = "sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability", remap = false, priority = 1500)
public abstract class LsoArmourSpeedMixin {
    @Unique
    private Player buildingbridges$armourPlayer;

    @Inject(method = "tickUpdate(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraftforge/event/TickEvent$Phase;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void buildingbridges$armourCapture(Player player, Level level, TickEvent.Phase phase, CallbackInfo ci) {
        buildingbridges$armourPlayer = level != null && !level.isClientSide() ? player : null;
    }

    @Inject(method = "tickTemperature(FF)V", at = @At("RETURN"), remap = false, require = 0)
    private void buildingbridges$armourSpeed(float currentTemp, float destination, CallbackInfo ci) {
        Player player = buildingbridges$armourPlayer;
        if (player == null || !LsoArmourTemperatureConfig.on() || !LsoArmourTemperatureConfig.speedOn()) {
            return;
        }
        ArmourOutfit outfit = ArmourOutfit.of(player);
        if (outfit.heatSpeed() <= 1.0f && outfit.coldSpeed() <= 1.0f) {
            return;
        }
        TemperatureCapability self = (TemperatureCapability) (Object) this;
        float current = self.getTemperatureLevel();
        float adjusted = ArmourTemperatureMath.adjustStep(currentTemp, current, destination, outfit.heatSpeed(), outfit.coldSpeed());
        if (adjusted != current) {
            self.setTemperatureLevel(adjusted);
        }
    }
}
