package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;

import net.minecraftforge.event.level.LevelEvent;

import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import sfiomn.legendarysurvivaloverhaul.common.events.CommonForgeEvents;

/**
 * Config opt-out for LSO overwriting the vanilla {@code naturalRegeneration} gamerule on every
 * level load. LSO writes its own {@code Config.Baked.naturalRegenerationEnabled} (LSO default:
 * false) into the rule, discarding whatever the world or the server owner set — it does not
 * merely force regeneration on. Cancelling the handler outright means LSO never touches the rule.
 *
 * <p>{@code remap = false} — LSO's own methods keep their source names in the shipped jar.
 * {@code onLevelLoad} is a static method declared on {@link CommonForgeEvents} itself.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6.
 */
@Mixin(value = CommonForgeEvents.class, remap = false)
public abstract class LsoGameruleMixin {

    private static final Logger LOGGER = LogUtils.getLogger();

    @Unique
    private static boolean buildingbridges$loggedGameruleOptOut;

    @Inject(
            method = "onLevelLoad(Lnet/minecraftforge/event/level/LevelEvent$Load;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 1)
    private static void buildingbridges$optOutOfNaturalRegenerationOverwrite(LevelEvent.Load event, CallbackInfo ci) {
        // Bridge master off: LSO runs unmodified, exactly as if this mixin were absent.
        if (!LsoBridgeConfig.bridgeEnabled() || LsoBridgeConfig.GAMERULE_MANAGE_NATURAL_REGENERATION.get()) {
            return;
        }
        ci.cancel();
        if (!buildingbridges$loggedGameruleOptOut) {
            buildingbridges$loggedGameruleOptOut = true;
            LOGGER.info("[BuildingBridges] gamerules.manageNaturalRegenerationGamerule is false — Legendary Survival "
                    + "Overhaul will not write the naturalRegeneration gamerule, and its own \"Natural Regeneration "
                    + "Enabled\" setting has no effect.");
        }
    }
}
