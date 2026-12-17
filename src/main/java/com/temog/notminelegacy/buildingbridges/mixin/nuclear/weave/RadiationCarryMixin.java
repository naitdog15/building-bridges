package com.temog.notminelegacy.buildingbridges.mixin.nuclear.weave;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveCarry;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Carried radiation counts the player's crafting grids and cursor too (weave, config {@code craftingCarry}). Adds the
 * radiation of those stacks, valued by Create Nuclear's own registry, to its item total for a player.
 * {@link InventoryHashCarryMixin} makes Create Nuclear recompute when they change.
 */
@Pseudo
@Mixin(targets = "net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability", remap = false)
public abstract class RadiationCarryMixin {
    @Shadow
    private static double getStackRadiation(ItemStack stack, LivingEntity entity) {
        throw new AssertionError();
    }

    @Inject(method = "computeItemRadiation(Lnet/minecraft/world/entity/player/Player;)D", at = @At("RETURN"),
            cancellable = true, remap = false, require = 0)
    private static void buildingbridges$carry(Player player, CallbackInfoReturnable<Double> cir) {
        if (!WeaveGate.craftingCarry()) {
            return;
        }
        double extra = 0.0D;
        for (ItemStack stack : WeaveCarry.extraStacks(player)) {
            extra += getStackRadiation(stack, player);
        }
        if (extra > 0.0D) {
            cir.setReturnValue(cir.getReturnValue() + extra);
        }
    }
}
