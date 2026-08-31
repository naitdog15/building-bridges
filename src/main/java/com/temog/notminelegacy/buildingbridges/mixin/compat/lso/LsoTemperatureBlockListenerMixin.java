package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import java.util.List;
import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.lso.scan.LsoBlockScanEngine;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.PacketDistributor;

import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureBlock;
import sfiomn.legendarysurvivaloverhaul.common.listeners.TemperatureBlockListener;

/**
 * Reload invalidation for {@link LsoBlockScanEngine}'s persistent Block to temperature-data cache
 * and its temperature-bearing block set. Without this a {@code /reload} that changes temperature
 * block data keeps serving the pre-reload values for the rest of the session — and, worse, the
 * pre-rejector would keep rejecting scans around a block that has just become a heat source.
 *
 * <p>Both hooks are on LSO-owned methods, so {@code remap = false} applies to both and no vanilla
 * name is involved. They cover the two paths by which {@code TEMPERATURE_BLOCKS} becomes current:
 * <ul>
 *   <li>{@code sendDataToClient} — called from LSO's {@code OnDatapackSyncEvent} handler, which
 *       Forge fires after every {@code /reload} completes and again on each player login. This is
 *       the server-side application point. The vanilla-named {@code apply} override was
 *       deliberately NOT used: this module generates no mixin refmap, so a {@code remap = true}
 *       selector is the one kind that can fail outside dev, and {@code apply} is strictly earlier
 *       than a hook that is guaranteed to run before any player can be ticked anyway.</li>
 *   <li>{@code acceptServerTemperatureBlocks} — the client's sync-packet receipt.</li>
 * </ul>
 *
 * <p>Invalidation is intentionally NOT gated on {@code performance.blockScanCache}: it is a
 * correctness hook, and the pre-rejection set it also clears is derived from the same data.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6.
 */
@Mixin(value = TemperatureBlockListener.class, remap = false)
public abstract class LsoTemperatureBlockListenerMixin {

    @Shadow @Final private static Map<ResourceLocation, List<JsonTemperatureBlock>> TEMPERATURE_BLOCKS;

    @Inject(method = "sendDataToClient", at = @At("HEAD"), require = 1)
    private static void buildingbridges$invalidateOnDatapackSync(PacketDistributor.PacketTarget packetTarget, CallbackInfo ci) {
        LsoBlockScanEngine.onTemperatureBlockDataChanged(TEMPERATURE_BLOCKS.keySet());
    }

    @Inject(method = "acceptServerTemperatureBlocks", at = @At("TAIL"), require = 1)
    private static void buildingbridges$invalidateOnClientSync(Map<ResourceLocation, List<JsonTemperatureBlock>> temperatureBlocks, CallbackInfo ci) {
        LsoBlockScanEngine.onTemperatureBlockDataChanged(TEMPERATURE_BLOCKS.keySet());
    }
}
