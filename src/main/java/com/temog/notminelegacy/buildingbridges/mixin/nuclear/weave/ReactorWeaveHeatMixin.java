package com.temog.notminelegacy.buildingbridges.mixin.nuclear.weave;

import java.util.Map;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ControllerCtx;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.HeatWeave;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;

import net.minecraft.world.item.ItemStack;
import net.nuclearteam.createnuclear.api.multiblock.fluid.ReactorFluidType;
import net.nuclearteam.createnuclear.api.multiblock.rods.RodType;

/**
 * Veyrite's fade and surge and Rimerite's Nitrate synergy, in Create Nuclear's heat calculation. The calculator reads
 * each rod's numbers through the four {@code RodType} supplier calls wrapped here (own base and fuel-to-fuel proximity;
 * the fuel's base and the cooler's proximity in the cooler branch); each wrapper hands back the supplier's value times
 * the weave's factor, so shared rod data is never changed. Locals: {@code slot} (index 15) and the {@code actualRods}
 * map (index 12) of the rod loop, and the reactor fluid type (argument 2). Veyrite is faded by the bound controller's
 * age ({@link ControllerCtx}); outside a controller tick nothing is bound and Veyrite passes through. Integer bases
 * are rounded and the lost fraction is added back inside Create Nuclear's final clamp, together with the controller's surge.
 */
@Pseudo
@Mixin(targets = "net.nuclearteam.createnuclear.content.multiblock.reactorLogic.DefaultHeatCalculator", remap = false)
public abstract class ReactorWeaveHeatMixin {
    private static final String ROD = "Lnet/nuclearteam/createnuclear/api/multiblock/rods/RodType;";
    private static final String BASE = ROD + "baseRodHeat()Ljava/util/function/Supplier;";
    private static final String PROX = ROD + "proximityRodHeat()Ljava/util/function/Supplier;";

    @Inject(method = "computeHeat", at = @At("HEAD"), remap = false, require = 0)
    private void buildingbridges$heatStart(CallbackInfoReturnable<Double> cir) {
        ControllerCtx ctx = ControllerCtx.current();
        if (ctx != null) {
            ctx.heatRemainder = 0.0D;
            ctx.pendingBaseFraction = 0.0D;
        }
    }

    /** The rod's own base heat, added once per rod. */
    @WrapOperation(method = "computeHeat", at = @At(value = "INVOKE", target = BASE, ordinal = 0), remap = false, require = 0)
    private Supplier<Integer> buildingbridges$ownBase(RodType rod, Operation<Supplier<Integer>> original,
            @Local(index = 15) int slot, @Local(index = 12) Map<Integer, ItemStack> rods,
            @Local(index = 2, argsOnly = true) ReactorFluidType fluid) {
        Supplier<Integer> supplier = original.call(rod);
        float factor = factor(rod, slot, rods, fluid);
        if (factor == 1.0F) {
            return supplier;
        }
        double exact = supplier.get() * (double) factor;
        int rounded = (int) Math.round(exact);
        ControllerCtx ctx = ControllerCtx.current();
        if (ctx != null) {
            ctx.heatRemainder += exact - rounded;
        }
        return () -> rounded;
    }

    /** A fuel rod's proximity heat to a fuel neighbour (fuel to fuel). */
    @WrapOperation(method = "computeHeat", at = @At(value = "INVOKE", target = PROX, ordinal = 0), remap = false, require = 0)
    private Supplier<Float> buildingbridges$fuelProximity(RodType rod, Operation<Supplier<Float>> original) {
        Supplier<Float> supplier = original.call(rod);
        ControllerCtx ctx = ControllerCtx.current();
        if (ctx == null || !WeaveGate.active() || !HeatWeave.isVeyrite(rod)) {
            return supplier;
        }
        float scaled = supplier.get() * ctx.fade();
        return () -> scaled;
    }

    /** The base heat of a fuel neighbour, which a cooler turns into its cooling. A Veyrite neighbour has faded. */
    @WrapOperation(method = "computeHeat", at = @At(value = "INVOKE", target = BASE, ordinal = 1), remap = false, require = 0)
    private Supplier<Integer> buildingbridges$neighbourBase(RodType fuel, Operation<Supplier<Integer>> original) {
        Supplier<Integer> supplier = original.call(fuel);
        ControllerCtx ctx = ControllerCtx.current();
        if (ctx == null || !WeaveGate.active() || !HeatWeave.isVeyrite(fuel)) {
            return supplier;
        }
        double exact = supplier.get() * (double) ctx.fade();
        int rounded = (int) Math.round(exact);
        ctx.pendingBaseFraction = exact - rounded;
        return () -> rounded;
    }

    /** The cooler's proximity factor, applied to the neighbour base read just before it. */
    @WrapOperation(method = "computeHeat", at = @At(value = "INVOKE", target = PROX, ordinal = 1), remap = false, require = 0)
    private Supplier<Float> buildingbridges$coolerProximity(RodType cooler, Operation<Supplier<Float>> original,
            @Local(index = 15) int slot, @Local(index = 12) Map<Integer, ItemStack> rods,
            @Local(index = 2, argsOnly = true) ReactorFluidType fluid) {
        Supplier<Float> supplier = original.call(cooler);
        float factor = factor(cooler, slot, rods, fluid);
        ControllerCtx ctx = ControllerCtx.current();
        float value = factor == 1.0F ? supplier.get() : supplier.get() * factor;
        if (ctx != null && ctx.pendingBaseFraction != 0.0D) {
            ctx.heatRemainder += ctx.pendingBaseFraction * value;
            ctx.pendingBaseFraction = 0.0D;
        }
        return factor == 1.0F ? supplier : () -> value;
    }

    /**
     * Adds the controller's surge and the rounding fractions to the sum before Create Nuclear's own final
     * {@code Math.max(0, heat + overHeat)}, so there is one clamp over the exact total.
     */
    @ModifyArg(method = "computeHeat", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"), index = 1,
            remap = false, require = 0)
    private double buildingbridges$heatEnd(double sum) {
        ControllerCtx ctx = ControllerCtx.current();
        if (ctx == null || !WeaveGate.active()) {
            return sum;
        }
        double extra = ctx.heatRemainder + ctx.surgeNow();
        ctx.heatRemainder = 0.0D;
        return sum + extra;
    }

    @org.spongepowered.asm.mixin.Unique
    private static float factor(RodType rod, int slot, Map<Integer, ItemStack> rods, ReactorFluidType fluid) {
        if (!WeaveGate.active()) {
            return 1.0F;
        }
        if (HeatWeave.isVeyrite(rod)) {
            ControllerCtx ctx = ControllerCtx.current();
            return ctx == null ? 1.0F : ctx.fade();
        }
        if (HeatWeave.isRimerite(rod) && HeatWeave.synergy(slot, rods, fluid)) {
            return WeaveGate.nitroMultiplier();
        }
        return 1.0F;
    }
}
