package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTargetShift;

import net.minecraft.world.entity.player.Player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Target-shift side of the Armour Temperature bridge. LSO ends {@code getPlayerTargetTemperature} with {@code return MathUtil.round(sum, 1)};
 * this adds the shift to that {@code sum} ARGUMENT. It deliberately does NOT cancel or set a return value: LSO Lite's Block Heat Ceiling is a
 * cancellable injector at the RETURN of the same method, and whichever cancellable RETURN handler runs first would make the method return and
 * skip the other. Changing an argument mid-method conflicts with nothing: the ceiling then sees the shifted total (and counts the shift as part
 * of the non-block influences), exactly as for any other warm term.
 *
 * <p>The player comes from a non-cancelling HEAD handler (thread-local, consumed by the argument handler). {@code @Pseudo} with a target string:
 * without LSO this is skipped silently; a different LSO version leaves it unattached, which the startup probe ({@code impl.ArmourLsoProbe})
 * reports loudly.
 */
@Pseudo
@Mixin(targets = "sfiomn.legendarysurvivaloverhaul.util.internal.TemperatureUtilInternal", remap = false)
public abstract class LsoArmourTargetMixin {
    @Inject(method = "getPlayerTargetTemperature(Lnet/minecraft/world/entity/player/Player;)F", at = @At("HEAD"), remap = false, require = 0)
    private void buildingbridges$armourShiftCapture(Player player, CallbackInfoReturnable<Float> cir) {
        ArmourTargetShift.CURRENT.set(player);
    }

    @ModifyArg(method = "getPlayerTargetTemperature(Lnet/minecraft/world/entity/player/Player;)F",
            at = @At(value = "INVOKE", target = "Lsfiomn/legendarysurvivaloverhaul/util/MathUtil;round(FI)F", remap = false),
            index = 0, remap = false, require = 0)
    private float buildingbridges$armourShiftApply(float sum) {
        Player player = ArmourTargetShift.CURRENT.get();
        ArmourTargetShift.CURRENT.remove();
        return sum + ArmourTargetShift.shiftFor(player, sum);
    }
}
