package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureMath;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

/**
 * Reads the Tinkers temperature markers off a player's gear through Tinkers' own API. The ONLY class of the bridge that imports Tinkers, so it is never
 * classloaded without Tinkers' Construct (the wiring is gated). Worn armour counts only in its own armour slot, held items only in the two hands; nothing
 * is read from the inventory. A broken tool counts for nothing (as for Tinkers' own modifiers). A piece counts ONCE per marker however many of its parts carry
 * the trait (Tinkers sums trait levels over parts; only presence is used here).
 */
final class TinkersGear {
    static final String NS = "tinkers_temog_core";
    static final ModifierId COOLING = new ModifierId(NS, "cooling");
    static final ModifierId WARMTH = new ModifierId(NS, "warmth");
    static final ModifierId HEAT = new ModifierId(NS, "heat_immunity");
    static final ModifierId FROST = new ModifierId(NS, "frost_immunity");
    static final ModifierId TEMPERATURE = new ModifierId(NS, "temperature_immunity");

    private TinkersGear() {}

    /** Markers on one stack, after the config switches. */
    record Flags(boolean cooling, boolean warmth, boolean heatBlock, boolean coldBlock, boolean temperature) {
        static final Flags NONE = new Flags(false, false, false, false, false);

        boolean any() {
            return cooling || warmth || heatBlock || coldBlock || temperature;
        }
    }

    /** Gear of one player. Shares are LSO slot shares of the worn pieces; counts are worn pieces; "held" = a hand has it. */
    record Gear(float coolShares, boolean coolHeld, float warmShares, boolean warmHeld,
                int heatPieces, boolean heatHeld, int coldPieces, boolean coldHeld, int temperaturePieces, boolean temperatureHeld) {
        static final Gear NONE = new Gear(0.0f, false, 0.0f, false, 0, false, 0, false, 0, false);
    }

    static Flags flags(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(TinkerTags.Items.MODIFIABLE)) {
            return Flags.NONE;
        }
        try {
            ToolStack tool = ToolStack.from(stack);
            if (tool.isBroken()) {
                return Flags.NONE;
            }
            boolean cooling = TinkersTemperatureConfig.coolingOn() && tool.getModifierLevel(COOLING) > 0;
            boolean warmth = TinkersTemperatureConfig.warmthOn() && tool.getModifierLevel(WARMTH) > 0;
            boolean temp = TinkersTemperatureConfig.temperatureOn() && tool.getModifierLevel(TEMPERATURE) > 0;
            boolean heat = temp || (TinkersTemperatureConfig.heatOn() && tool.getModifierLevel(HEAT) > 0);
            boolean cold = temp || (TinkersTemperatureConfig.frostOn() && tool.getModifierLevel(FROST) > 0);
            return new Flags(cooling, warmth, heat, cold, temp);
        } catch (RuntimeException ex) {
            return Flags.NONE; // a stack that is not really a Tinkers tool: nothing to read
        }
    }

    /** True for a worn-in-its-own-slot Tinkers armour piece that carries Cooling or Warmth (the trait then replaces its Armour Temperature table lean). */
    static boolean replacesTable(ItemStack stack) {
        if (!(stack.getItem() instanceof ArmorItem) || !TinkersTemperatureConfig.traitReplacesTable()) {
            return false;
        }
        Flags f = flags(stack);
        return f.cooling() || f.warmth();
    }

    static Gear read(Player player) {
        if (player == null || !TinkersTemperatureConfig.on()) {
            return Gear.NONE;
        }
        float coolShares = 0.0f, warmShares = 0.0f;
        int heat = 0, cold = 0, temp = 0;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) {
                continue;
            }
            Flags f = flags(stack);
            if (!f.any()) {
                continue;
            }
            float share = ArmourTemperatureMath.slotShare(switch (slot) {
                case HEAD -> "head";
                case CHEST -> "chest";
                case LEGS -> "legs";
                default -> "feet";
            });
            if (f.cooling()) {
                coolShares += share;
            }
            if (f.warmth()) {
                warmShares += share;
            }
            if (f.heatBlock()) {
                heat++;
            }
            if (f.coldBlock()) {
                cold++;
            }
            if (f.temperature()) {
                temp++;
            }
        }
        boolean coolHeld = false, warmHeld = false, heatHeld = false, coldHeld = false, tempHeld = false;
        for (EquipmentSlot hand : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = player.getItemBySlot(hand);
            if (stack.getItem() instanceof ArmorItem) {
                continue; // armour in a hand is not worn: it does nothing
            }
            Flags f = flags(stack);
            coolHeld |= f.cooling();
            warmHeld |= f.warmth();
            heatHeld |= f.heatBlock();
            coldHeld |= f.coldBlock();
            tempHeld |= f.temperature();
        }
        return new Gear(coolShares, coolHeld, warmShares, warmHeld, heat, heatHeld, cold, coldHeld, temp, tempHeld);
    }
}
