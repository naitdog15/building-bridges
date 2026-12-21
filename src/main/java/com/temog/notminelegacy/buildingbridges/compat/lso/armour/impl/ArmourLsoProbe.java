package com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl;

import java.lang.reflect.Method;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureTable;
import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;

import org.slf4j.Logger;

import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.registry.AttributeRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;

/**
 * Startup PROOF that the bridge's two mixins really act on LSO (not just that their handler methods exist: Mixin merges a handler even when its
 * injection point was not found). Runs once when the server has started: a fake player wears one piece of a bridge set and the REAL LSO functions are
 * called with the bridge on and off. If a lever changes nothing, a loud ERROR is logged and that lever's tooltip line is switched off. LSO-only code,
 * reached only behind the LSO gate; idempotent. Nothing is saved or left behind (the fake player is a transient object, its attribute pin dies with it).
 */
public final class ArmourLsoProbe {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final UUID PIN = UUID.fromString("5b7d3e1a-0c4f-4f6e-9a21-bb0a2c0e0001");
    private static boolean done;

    private ArmourLsoProbe() {}

    public static synchronized void run(MinecraftServer server) {
        if (done) {
            return;
        }
        done = true;
        ServerPlayer p;
        try {
            if (!LsoArmourTemperatureConfig.on() || server == null || server.overworld() == null) {
                return;
            }
            p = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.nameUUIDFromBytes("bb-armour-probe".getBytes()), "bb-armour-probe"));
            // stay at the world spawn: its chunks are always loaded, so reading blocks and biome there loads nothing
            net.minecraft.core.BlockPos spawn = server.overworld().getSharedSpawnPos();
            p.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] armour temperature probe: NOT VERIFIED (could not make the probe player: {}); the tooltips keep promising both levers", t.toString());
            return;
        }
        // a bridge piece that leans warm (for the target shift) and one that leans cool (for the speed lever), both in their own armour slot
        ArmourTemperatureTable.Entry warm = pick(ArmourTemperatureTable.Lean.WARM);
        ArmourTemperatureTable.Entry cool = pick(ArmourTemperatureTable.Lean.COOL);
        Boolean shift = warm == null ? null : shiftActs(p, warm);
        Boolean speed = cool == null ? null : speedActs(p, cool);
        report("target shift", "LSO's getPlayerTargetTemperature", shift, true);
        report("speed lever", "LSO's TemperatureCapability.tickTemperature", speed, false);
    }

    /** null = could not be tested (never switches a lever off), TRUE = acts, FALSE = observed NO effect (loud, lever's tooltip off). */
    private static void report(String name, String target, Boolean result, boolean isShift) {
        if (result == null) {
            LOGGER.warn("[BuildingBridges] armour temperature probe: {} NOT VERIFIED (no bridge piece of the right kind present, or the probe could not run); its tooltip line stays on", name);
            return;
        }
        if (isShift) {
            ArmourTemperatureState.shiftHookApplied = result;
        } else {
            ArmourTemperatureState.speedHookApplied = result;
        }
        if (result) {
            LOGGER.info("[BuildingBridges] armour temperature probe: the {} acts on {}", name, target);
        } else {
            LOGGER.error("[BuildingBridges] armour temperature probe: the {} has NO effect on {} (different LSO version or the mixin did not apply): that lever is OFF and its tooltip line is hidden. Protection still works.", name, target);
        }
    }

    /** Any active table piece of the wanted lean with the biggest bridge protection (so its penalty is big enough to see). */
    private static ArmourTemperatureTable.Entry pick(ArmourTemperatureTable.Lean lean) {
        ArmourTemperatureTable.Entry best = null;
        for (ArmourTemperatureTable.Entry e : ArmourTemperatureTable.table().values()) {
            if (e.lean() == lean && ArmourTemperatureTable.active(e) && ArmourTemperatureTable.resistance(e) > 0.0f
                    && (best == null || ArmourTemperatureTable.resistance(e) > ArmourTemperatureTable.resistance(best))) {
                best = e;
            }
        }
        return best;
    }

    private static void equip(ServerPlayer p, ArmourTemperatureTable.Entry e) {
        for (EquipmentSlot s : EquipmentSlot.values()) {
            p.setItemSlot(s, ItemStack.EMPTY);
        }
        Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(e.id());
        p.setItemSlot(e.slot(), new ItemStack(item));
    }

    private static void clear(ServerPlayer p) {
        for (EquipmentSlot s : EquipmentSlot.values()) {
            p.setItemSlot(s, ItemStack.EMPTY);
        }
        pin(p, 0.0);
    }

    /** Pins the player's LSO target to a known hot level with a transient heating_temperature attribute (every biome, no saved state). */
    private static void pin(ServerPlayer p, double heating) {
        Attribute a = AttributeRegistry.HEATING_TEMPERATURE.get();
        AttributeInstance inst = p.getAttribute(a);
        if (inst == null) {
            return;
        }
        inst.removeModifier(PIN);
        if (heating != 0.0) {
            inst.addTransientModifier(new AttributeModifier(PIN, "bb-armour-probe", heating, AttributeModifier.Operation.ADDITION));
        }
    }

    private static Boolean shiftActs(ServerPlayer p, ArmourTemperatureTable.Entry warm) {
        boolean off = LsoArmourTemperatureConfig.runtimeOff;
        try {
            equip(p, warm);
            pin(p, 45.0); // far above the comfort band whatever the biome: the shift is at full strength
            LsoArmourTemperatureConfig.runtimeOff = true;
            float bare = TemperatureUtil.getPlayerTargetTemperature(p);
            LsoArmourTemperatureConfig.runtimeOff = off;
            float worn = TemperatureUtil.getPlayerTargetTemperature(p);
            return worn > bare + 0.05f;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] armour temperature probe: the target-shift test threw {}", t.toString());
            return null;
        } finally {
            LsoArmourTemperatureConfig.runtimeOff = off;
            clear(p);
        }
    }

    private static Boolean speedActs(ServerPlayer p, ArmourTemperatureTable.Entry cool) {
        boolean off = LsoArmourTemperatureConfig.runtimeOff;
        try {
            equip(p, cool);
            TemperatureCapability cap = CapabilityUtil.getTempCapability(p);
            Method step = TemperatureCapability.class.getDeclaredMethod("tickTemperature", float.class, float.class);
            step.setAccessible(true);
            LsoArmourTemperatureConfig.runtimeOff = true;
            cap.setTemperatureLevel(12.0f);
            cap.tickUpdate(p, p.level(), TickEvent.Phase.START);
            step.invoke(cap, 12.0f, -10.0f);
            float bare = cap.getTemperatureLevel();
            LsoArmourTemperatureConfig.runtimeOff = off;
            cap.setTemperatureLevel(12.0f);
            cap.tickUpdate(p, p.level(), TickEvent.Phase.START);
            step.invoke(cap, 12.0f, -10.0f);
            float worn = cap.getTemperatureLevel();
            cap.setTemperatureLevel(20.0f);
            return worn < bare - 0.005f;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] armour temperature probe: the speed test threw {}", t.toString());
            return null;
        } finally {
            LsoArmourTemperatureConfig.runtimeOff = off;
            clear(p);
        }
    }
}
