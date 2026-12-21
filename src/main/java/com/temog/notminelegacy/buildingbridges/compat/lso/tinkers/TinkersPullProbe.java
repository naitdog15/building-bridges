package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import java.lang.reflect.Method;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;

import org.slf4j.Logger;

import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;

/**
 * Startup PROOF that the Tinkers pull mixin really acts on LSO's {@code tickTemperature} (Mixin merges a handler even when its injection point was not found,
 * and both injectors are require=0, so a different LSO build would lose the pull silently). Runs once when the server has started: a fake player at the world
 * spawn gets a forced pull through the add-on seam and the REAL LSO function is called with and without it. Seen no effect = loud ERROR and
 * {@link ArmourTemperatureState#pullHookApplied} false (Temperature Immunity's pull claim must then be hidden); could not test = "NOT VERIFIED", nothing switched off.
 */
public final class TinkersPullProbe {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean done;

    private TinkersPullProbe() {}

    public static synchronized void run(MinecraftServer server) {
        if (done) {
            return;
        }
        done = true;
        if (!TinkersTemperatureConfig.on() || !TinkersTemperatureConfig.temperatureOn()) {
            return;
        }
        Boolean acts = observe(server);
        if (acts == null) {
            LOGGER.warn("[BuildingBridges] Tinkers temperature probe: the Temperature Immunity pull NOT VERIFIED (the probe could not run); its claim stays on");
        } else if (acts) {
            ArmourTemperatureState.pullHookApplied = true;
            LOGGER.info("[BuildingBridges] Tinkers temperature probe: the Temperature Immunity pull acts on LSO's TemperatureCapability.tickTemperature");
        } else {
            ArmourTemperatureState.pullHookApplied = false;
            LOGGER.error("[BuildingBridges] Tinkers temperature probe: the Temperature Immunity pull has NO effect on LSO's TemperatureCapability.tickTemperature "
                    + "(different LSO version or the mixin did not apply): the pull is OFF and its tooltip claim must be hidden. Shields, cooling and warmth still work.");
        }
    }

    /** TRUE = the pull moved the body toward 20, FALSE = observed no effect, null = could not be tested. Public so the self-test can call it. */
    public static Boolean observe(MinecraftServer server) {
        float old = TinkersAddOn.forcedPull;
        try {
            if (server == null || server.overworld() == null) {
                return null;
            }
            ServerPlayer p = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.nameUUIDFromBytes("bb-tinkers-probe".getBytes()), "bb-tinkers-probe"));
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            p.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
            TemperatureCapability cap = CapabilityUtil.getTempCapability(p);
            Method step = TemperatureCapability.class.getDeclaredMethod("tickTemperature", float.class, float.class);
            step.setAccessible(true);
            float[] result = new float[2];
            for (int i = 0; i < 2; i++) {
                TinkersAddOn.forcedPull = i == 0 ? 0.0f : 0.5f;
                cap.setTemperatureLevel(8.0f);
                cap.tickUpdate(p, p.level(), TickEvent.Phase.START);
                step.invoke(cap, 8.0f, 8.0f); // destination = current: LSO's own step is nil, only the pull can move the body
                result[i] = cap.getTemperatureLevel();
            }
            cap.setTemperatureLevel(20.0f);
            return result[1] > result[0] + 0.05f;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] Tinkers temperature probe: the pull test threw {}", t.toString());
            return null;
        } finally {
            TinkersAddOn.forcedPull = old;
        }
    }
}
