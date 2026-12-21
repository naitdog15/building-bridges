package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What a player's worn armour asks of the temperature maths, recomputed on demand (stateless, so taking armour off clears it).
 * Only items in the bridge table with their switch on count, and only in their own armour slot. Penalty comes from the table
 * entry plus LSO's item data, never from attribute totals, so coats and rings add no penalty. LSO-free.
 *
 * @param warmPenalty whole-outfit warm penalty, degrees (heat side), capped at 2.0
 * @param coolPenalty whole-outfit cool penalty, degrees (cold side), capped at min(2.0, themed + min(1.0, metal))
 * @param heatSpeed   speed multiplier for steps that heat the body (warm armour)
 * @param coldSpeed   speed multiplier for steps that cool the body (cool and metal armour)
 */
public record ArmourOutfit(float warmPenalty, float coolPenalty, float heatSpeed, float coldSpeed) {
    public static final ArmourOutfit NONE = new ArmourOutfit(0.0f, 0.0f, 1.0f, 1.0f);
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static ArmourOutfit of(Player player) {
        TemperatureAddOn addOn = ArmourTemperatureState.addOn;
        return of(player, addOn == null || player == null ? TemperatureAddOn.Contribution.NONE : addOn.contribution(player));
    }

    /** As {@link #of(Player)} with an add-on contribution the caller already computed (so it is read once per target calculation). */
    public static ArmourOutfit of(Player player, TemperatureAddOn.Contribution extra) {
        if (player == null) {
            return NONE;
        }
        boolean table = LsoArmourTemperatureConfig.on();
        float warm = 0.0f, themed = 0.0f, metal = 0.0f, heatBonus = 0.0f, coldBonus = 0.0f;
        TemperatureAddOn addOn = ArmourTemperatureState.addOn;
        for (EquipmentSlot slot : SLOTS) {
            if (!table) {
                break;
            }
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ArmourTemperatureTable.Entry e = ArmourTemperatureTable.lookup(stack.getItem());
            if (e == null || e.slot() != slot || !ArmourTemperatureTable.active(e)) {
                continue;
            }
            if (addOn != null && addOn.overridesTable(stack)) {
                continue; // a trait on this piece replaces its table lean: its penalty and speed are the add-on's
            }
            float resistance = ArmourTemperatureTable.resistance(e);
            if (resistance <= 0.0f) {
                continue;
            }
            float pen = resistance / ArmourTemperatureMath.PENALTY_DIVISOR;
            float bonus = e.slotShare() * (e.kind() == ArmourTemperatureTable.Kind.THEMED
                    ? ArmourTemperatureMath.THEMED_SPEED_BONUS : ArmourTemperatureMath.METAL_SPEED_BONUS);
            if (e.lean() == ArmourTemperatureTable.Lean.WARM) {
                warm += pen;
                heatBonus += bonus;
            } else {
                if (e.kind() == ArmourTemperatureTable.Kind.METAL) {
                    metal += pen;
                } else {
                    themed += pen;
                }
                coldBonus += bonus;
            }
        }
        boolean shift = table && LsoArmourTemperatureConfig.targetShiftOn();
        boolean speed = table && LsoArmourTemperatureConfig.speedOn();
        float warmP = shift ? ArmourTemperatureMath.warmPenaltyPlus(warm, LsoArmourTemperatureConfig.warmStrength(), extra.badWarmRaw())
                : ArmourTemperatureMath.warmPenaltyPlus(0.0f, 1.0f, extra.badWarmRaw());
        float coolP = shift ? ArmourTemperatureMath.coolPenaltyPlus(themed, metal, LsoArmourTemperatureConfig.coolStrength(), extra.badCoolThemed())
                : ArmourTemperatureMath.coolPenaltyPlus(0.0f, 0.0f, 1.0f, extra.badCoolThemed());
        float strength = LsoArmourTemperatureConfig.speedStrength();
        float mHeat = speed ? ArmourTemperatureMath.speedMultiplier(heatBonus, strength) : 1.0f;
        float mCold = speed ? ArmourTemperatureMath.speedMultiplier(coldBonus, strength) : 1.0f;
        return new ArmourOutfit(warmP, coolP, mHeat, mCold);
    }
}
