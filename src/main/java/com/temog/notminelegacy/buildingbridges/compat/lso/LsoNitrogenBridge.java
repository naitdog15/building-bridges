package com.temog.notminelegacy.buildingbridges.compat.lso;

import com.temog.notminelegacy.buildingbridges.config.toggle.LsoFreezeNitrogenToggle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.registries.ForgeRegistries;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ITemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.MobEffectRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;

/**
 * Carries Create Nuclear's liquid nitrogen chill into LSO's body-temperature model.
 *
 * <p>Create Nuclear freezes whoever stands in nitrogen by setting vanilla frozen ticks. With LSO's
 * {@code Vanilla Freeze Enabled = false} LSO zeroes a player's vanilla frozen ticks every tick, so
 * the chill never reaches a player (mobs still freeze). This tops up LSO's own freeze timer while a
 * player is in nitrogen, so nitrogen chills through LSO's temperature, hypothermia and overlay
 * rules and adds no damage source of its own. Same shape as {@link LsoFreezingBridge}.
 *
 * <p>Registered by {@link LsoIntegration#init()} only when LSO AND Create Nuclear are present.
 * The nitrogen fluid is looked up by registry id, so no Create Nuclear class is referenced.
 */
public final class LsoNitrogenBridge {

    private static final ResourceLocation NITROGEN_ID = new ResourceLocation("createnuclear", "nitrogen");

    /** LSO's own tick takes 1 off an idle timer; +2 nets +1 per tick, the same pace as vanilla frost. */
    private static final int TIMER_STEP = 2;

    /** Resolved lazily once the registry is filled; null until then or when the fluid does not exist. */
    private FluidType nitrogen;
    private boolean resolved;

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!LsoFreezeNitrogenToggle.on()) return;
        if (Config.Baked.vanillaFreezeEnabled || !Config.Baked.temperatureEnabled) return;

        if (!resolved) {
            resolved = true;
            Fluid fluid = ForgeRegistries.FLUIDS.getValue(NITROGEN_ID);
            nitrogen = fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY ? null : fluid.getFluidType();
        }
        if (nitrogen == null || !player.isInFluidType(nitrogen)) return;
        if (player.hasEffect(MobEffectRegistry.COLD_IMMUNITY.get())
                || player.hasEffect(MobEffectRegistry.TEMPERATURE_IMMUNITY.get())) return;

        ITemperatureCapability cap = CapabilityUtil.getTempCapability(player);
        cap.addFreezeTickTimer(TIMER_STEP);
    }
}
