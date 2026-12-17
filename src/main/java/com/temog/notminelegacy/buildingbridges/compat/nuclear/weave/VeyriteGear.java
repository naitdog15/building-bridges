package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Veyrite gear in the weave: Oh No, More Meteors!' Radiation Shell and Radiant Wound give Create Nuclear radiation in
 * place of Poison and a stack count. The ONMM events are read through method handles, so there is no compile
 * dependency. Veyrite armour's attunement (see {@link WeaveDose}) counts the pieces here.
 */
final class VeyriteGear {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");
    private static final Set<String> ARMOUR = Set.of("veyrite_helmet", "veyrite_chestplate", "veyrite_leggings", "veyrite_boots");
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Radiation Shell: the dose is 5 x strength, at most 20, for 5 seconds. */
    static final double SHELL_PER_STRENGTH = 5.0D;
    static final double SHELL_CAP = 20.0D;
    static final int SHELL_TICKS = 100;
    /** Radiant Wound: stacks above 2 give 3 x stacks, at most 15, for 5 seconds. */
    static final int WOUND_FROM_STACKS = 3;
    static final double WOUND_PER_STACK = 3.0D;
    static final double WOUND_CAP = 15.0D;
    static final int WOUND_TICKS = 100;

    private static MethodHandle shellAttacker;
    private static MethodHandle shellStrength;
    private static MethodHandle woundTarget;
    private static MethodHandle woundStacks;
    private static boolean broken;

    private VeyriteGear() {}

    /** How many Veyrite armour pieces the entity wears (0..4). */
    static int wornPieces(LivingEntity entity) {
        int worn = 0;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id != null && WeaveGate.ONMM.equals(id.getNamespace()) && ARMOUR.contains(id.getPath())) {
                worn++;
            }
        }
        return worn;
    }

    /** A Radiation Shell proc: the Poison is cancelled and the attacker takes a Veyrite-sourced dose instead. */
    static void onShellProc(Event event) {
        if (!WeaveGate.active()) {
            return;
        }
        try {
            if (shellAttacker == null) {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> type = event.getClass();
                shellAttacker = lookup.findVirtual(type, "getAttacker", MethodType.methodType(LivingEntity.class));
                shellStrength = lookup.findVirtual(type, "getStrength", MethodType.methodType(double.class));
            }
            LivingEntity attacker = (LivingEntity) shellAttacker.invoke(event);
            double strength = (double) shellStrength.invoke(event);
            event.setCanceled(true);
            WeaveDose.contagion(attacker, Math.min(SHELL_CAP, SHELL_PER_STRENGTH * strength), SHELL_TICKS, WeaveDose.Source.VEYRITE);
        } catch (Throwable t) {
            logFailure(t);
        }
    }

    /** A Radiant Wound stack: from the third stack on, the target takes a Veyrite-sourced dose. */
    static void onWoundStack(Event event) {
        if (!WeaveGate.active()) {
            return;
        }
        try {
            if (woundTarget == null) {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> type = event.getClass();
                woundTarget = lookup.findVirtual(type, "getTarget", MethodType.methodType(LivingEntity.class));
                woundStacks = lookup.findVirtual(type, "getStacks", MethodType.methodType(int.class));
            }
            int stacks = (int) woundStacks.invoke(event);
            if (stacks < WOUND_FROM_STACKS) {
                return;
            }
            LivingEntity target = (LivingEntity) woundTarget.invoke(event);
            WeaveDose.contagion(target, Math.min(WOUND_CAP, WOUND_PER_STACK * stacks), WOUND_TICKS, WeaveDose.Source.VEYRITE);
        } catch (Throwable t) {
            logFailure(t);
        }
    }

    private static void logFailure(Throwable t) {
        if (!broken) {
            broken = true;
            LOGGER.warn("Veyrite gear event could not be handled; its Radiation Shell and Radiant Wound doses may be missing: {}", t.toString());
        }
    }
}
