package com.temog.notminelegacy.buildingbridges.compat.lso;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.temog.notminelegacy.buildingbridges.config.toggle.LsoFreezeNitrogenToggle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import sfiomn.legendarysurvivaloverhaul.api.ModDamageTypes;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ITemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.MobEffectRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;
import sfiomn.legendarysurvivaloverhaul.util.DifficultyUtil;

/**
 * Carries Mixed Blessings' Freezing effect into LSO's body-temperature model.
 *
 * <p>With LSO's default {@code Vanilla Freeze Enabled = false}, LSO zeroes a player's vanilla
 * frozen ticks every tick, so the frost Freezing builds never shows and the effect does nothing to
 * a player. LSO has its own freeze channel instead: {@code freezeTickTimer} drives its
 * {@code FreezeModifier}, which pulls the body-temperature target down. While a player has the
 * effect, this tops that timer up so Freezing chills the player through LSO's own temperature,
 * hypothermia and overlay rules.
 *
 * <p>That nudge alone never costs hearts (LSO's Frostbite only lands at the coldest band), so the
 * effect also deals LSO hypothermia damage on the pace of {@link FreezingDamagePolicy}. It follows
 * LSO's difficulty mode and health floor and the cold/temperature immunities, and stands down while
 * LSO's own Frostbite effect is hurting the player so the two never stack.
 *
 * <p>Only reached behind the LSO gate (see {@link LsoIntegration#init()}); Mixed Blessings is
 * looked up by registry id, so it stays an optional companion.
 */
public final class LsoFreezingBridge {

    private static final ResourceLocation FREEZING_ID = new ResourceLocation("mixedblessings", "freezing");

    /** LSO's own tick takes 1 off an idle timer; +2 nets +1 per tick, the same pace as vanilla frost. */
    private static final int TIMER_STEP = 2;

    /** Consecutive not-cold ticks per player while they carry the effect. */
    private static final Map<UUID, Integer> WARM_STREAK = new ConcurrentHashMap<>();

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!LsoFreezeNitrogenToggle.on()) {
            WARM_STREAK.clear();
            return;
        }
        if (!Config.Baked.temperatureEnabled) return;

        MobEffect freezing = ForgeRegistries.MOB_EFFECTS.getValue(FREEZING_ID);
        if (freezing == null) return;
        MobEffectInstance instance = player.getEffect(freezing);
        if (instance == null) {
            WARM_STREAK.remove(player.getUUID());
            return;
        }

        ITemperatureCapability cap = CapabilityUtil.getTempCapability(player);

        // LSO says the player is warm (body and target both NORMAL or hotter): after a grace the effect ends and its frost thaws,
        // so the powder-snow outline cannot outlive a warm reading.
        boolean notCold = FreezingWarmPolicy.isWarm(cap.getTemperatureLevel(), cap.getTargetTemperatureLevel());
        int streak = FreezingWarmPolicy.nextStreak(WARM_STREAK.getOrDefault(player.getUUID(), 0), notCold);
        if (FreezingWarmPolicy.shouldEnd(streak)) {
            WARM_STREAK.remove(player.getUUID());
            player.removeEffect(freezing);
            player.setTicksFrozen(0);
            return;
        }
        WARM_STREAK.put(player.getUUID(), streak);

        // LSO zeroes vanilla frost itself when its vanilla freeze is off; keep the client's value
        // consistent (0) whatever order the two tick in.
        if (!Config.Baked.vanillaFreezeEnabled && player.getTicksFrozen() > 0) player.setTicksFrozen(0);
        if (Config.Baked.vanillaFreezeEnabled) return;

        boolean immune = player.hasEffect(MobEffectRegistry.COLD_IMMUNITY.get())
                || player.hasEffect(MobEffectRegistry.TEMPERATURE_IMMUNITY.get());
        if (immune) return;

        cap.addFreezeTickTimer(TIMER_STEP);

        if (FreezingDamagePolicy.shouldHurt(
                DifficultyUtil.isModDangerous(),
                DifficultyUtil.healthAboveDifficulty(player),
                immune,
                player.isSleeping(),
                player.hasEffect(MobEffectRegistry.FROSTBITE.get()),
                instance.isInfiniteDuration() ? player.tickCount : instance.getDuration(),
                instance.getAmplifier())) {
            ModDamageTypes.hypothermia(player, FreezingDamagePolicy.DAMAGE);
        }
    }
}
