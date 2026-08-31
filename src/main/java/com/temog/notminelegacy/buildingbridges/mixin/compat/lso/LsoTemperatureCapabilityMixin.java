package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;

import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.config.Config;

/**
 * Per-player staggering of LSO's temperature tick. Upstream every player's tick timer starts at 0,
 * so on a populated server they all reach {@code tempTickTime} — and with it the expensive branch
 * that drives {@code TemperatureUtil.getPlayerTargetTemperature} and the block-influence BFS — on
 * the same absolute tick. Seeding each player's timer with a deterministic offset spreads those
 * recalculations across the interval. The interval itself is untouched: a player still recalculates
 * every {@code tempTickTime} ticks, only the phase differs, so at most the first calculation after
 * joining moves (earlier, by up to one interval).
 *
 * <p>Seeding only ever applies to a timer that was NOT restored from NBT — otherwise every relog
 * would re-seed and the phase would jump around. That restore is itself broken upstream:
 * {@code writeNBT} stores {@code "ticktimer"} while {@code readNBT} reads {@code "tickTimer"}, so
 * the timer is silently lost on every save/load and every dimension change. Both halves are fixed
 * here the way the Legendary Survival Lite fork fixes them — write the camel-case key, drop the
 * legacy one, and read camel-case first with the lowercase key as a migration fallback.
 *
 * <p>{@code remap = false} — LSO's own methods keep their source names in the shipped jar.
 * {@code tickUpdate}, {@code init}, {@code writeNBT} and {@code readNBT} are all declared on
 * {@link TemperatureCapability} itself.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6, and at runtime on
 * {@code performance.tickStaggering}. {@code tickUpdate} is server-only (LSO's
 * {@code ModCapabilities.onPlayerTick} calls {@code tickClient} on the client), but
 * {@code readNBT}/{@code writeNBT} also carry the client sync packet, hence the key handling runs
 * on both sides.
 */
@Mixin(value = TemperatureCapability.class, remap = false)
public abstract class LsoTemperatureCapabilityMixin {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Unique
    private static final String buildingbridges$TICK_TIMER_KEY = "tickTimer";

    @Unique
    private static final String buildingbridges$LEGACY_TICK_TIMER_KEY = "ticktimer";

    /** Transient, per-session only — neither of these is ever written to NBT. */
    @Unique
    private boolean buildingbridges$tickTimerRestored;

    @Unique
    private boolean buildingbridges$tickTimerSeeded;

    @Inject(
            method = "tickUpdate(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraftforge/event/TickEvent$Phase;)V",
            at = @At("HEAD"),
            remap = false,
            require = 1)
    private void buildingbridges$seedTemperatureTickPhase(Player player, Level level, TickEvent.Phase phase, CallbackInfo ci) {
        if (buildingbridges$tickTimerSeeded) {
            return;
        }
        buildingbridges$tickTimerSeeded = true;
        if (buildingbridges$tickTimerRestored || !LsoBridgeConfig.PERF_TICK_STAGGERING.get()) {
            return;
        }
        int interval = Math.max(1, Config.Baked.tempTickTime);
        int offset = Math.floorMod(player.getUUID().hashCode(), interval);
        ((TemperatureCapability) (Object) this).setTemperatureTickTimer(offset);
        LOGGER.debug("[BuildingBridges] LSO temperature tick staggered for {}: offset {} of {}",
                player.getGameProfile().getName(), offset, interval);
    }

    @Inject(method = "init()V", at = @At("RETURN"), remap = false, require = 1)
    private void buildingbridges$clearTickTimerRestored(CallbackInfo ci) {
        buildingbridges$tickTimerRestored = false;
    }

    @Inject(method = "writeNBT()Lnet/minecraft/nbt/CompoundTag;", at = @At("RETURN"), remap = false, require = 1)
    private void buildingbridges$writeTickTimerKey(CallbackInfoReturnable<CompoundTag> cir) {
        if (!LsoBridgeConfig.PERF_TICK_STAGGERING.get()) {
            return;
        }
        CompoundTag compound = cir.getReturnValue();
        if (compound == null) {
            return;
        }
        compound.putInt(buildingbridges$TICK_TIMER_KEY,
                ((TemperatureCapability) (Object) this).getTemperatureTickTimer());
        compound.remove(buildingbridges$LEGACY_TICK_TIMER_KEY);
    }

    @Inject(method = "readNBT(Lnet/minecraft/nbt/CompoundTag;)V", at = @At("RETURN"), remap = false, require = 1)
    private void buildingbridges$readTickTimerKey(CompoundTag compound, CallbackInfo ci) {
        if (compound == null || !LsoBridgeConfig.PERF_TICK_STAGGERING.get()) {
            return;
        }
        if (compound.contains(buildingbridges$TICK_TIMER_KEY)) {
            // Upstream readNBT already applied this key; only the "don't re-seed" flag is ours.
            buildingbridges$tickTimerRestored = true;
        } else if (compound.contains(buildingbridges$LEGACY_TICK_TIMER_KEY)) {
            ((TemperatureCapability) (Object) this)
                    .setTemperatureTickTimer(compound.getInt(buildingbridges$LEGACY_TICK_TIMER_KEY));
            buildingbridges$tickTimerRestored = true;
        }
    }
}
