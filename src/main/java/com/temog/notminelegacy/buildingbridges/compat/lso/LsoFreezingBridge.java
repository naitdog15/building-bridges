package com.temog.notminelegacy.buildingbridges.compat.lso;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ITemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.MobEffectRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;

/**
 * Carries Mixed Blessings' Freezing effect into LSO's body-temperature model.
 *
 * <p>With LSO's default {@code Vanilla Freeze Enabled = false}, LSO zeroes a player's vanilla
 * frozen ticks every tick, so the frost Freezing builds never shows and the effect does nothing to
 * a player. LSO has its own freeze channel instead: {@code freezeTickTimer} drives its
 * {@code FreezeModifier}, which pulls the body-temperature target down. While a player has the
 * effect, this tops that timer up so Freezing chills the player through LSO's own temperature,
 * hypothermia and overlay rules, with no extra damage source (no doubling).
 *
 * <p>Only reached behind the LSO gate (see {@link LsoIntegration#init()}); Mixed Blessings is
 * looked up by registry id, so it stays an optional companion.
 */
public final class LsoFreezingBridge {

    private static final ResourceLocation FREEZING_ID = new ResourceLocation("mixedblessings", "freezing");

    /** LSO's own tick takes 1 off an idle timer; +2 nets +1 per tick, the same pace as vanilla frost. */
    private static final int TIMER_STEP = 2;

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (Config.Baked.vanillaFreezeEnabled || !Config.Baked.temperatureEnabled) return;

        MobEffect freezing = ForgeRegistries.MOB_EFFECTS.getValue(FREEZING_ID);
        if (freezing == null || !player.hasEffect(freezing)) return;
        if (player.hasEffect(MobEffectRegistry.COLD_IMMUNITY.get())
                || player.hasEffect(MobEffectRegistry.TEMPERATURE_IMMUNITY.get())) return;

        ITemperatureCapability cap = CapabilityUtil.getTempCapability(player);
        cap.addFreezeTickTimer(TIMER_STEP);
    }
}
