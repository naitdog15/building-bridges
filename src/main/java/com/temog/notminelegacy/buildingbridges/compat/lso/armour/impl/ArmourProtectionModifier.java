package com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureTable;
import net.minecraft.world.item.ItemStack;

import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureResistance;
import sfiomn.legendarysurvivaloverhaul.api.temperature.AttributeModifierBase;

/**
 * The protection side of the Armour Temperature bridge, through LSO's own extension point for item resistance (the registry
 * LSO's coat modifier lives in): the table's per-piece cold resistance (warm sets) or heat resistance (cool sets). LSO adds it to
 * the item's own data and turns it into the usual attributes on equip, so its clamp, its tooltip lines and coats all apply as
 * for LSO's own armour. Returns nothing when the bridge or the item's switch is off.
 */
public final class ArmourProtectionModifier extends AttributeModifierBase {
    @Override
    public JsonTemperatureResistance getItemAttributes(ItemStack stack) {
        ArmourTemperatureTable.Entry e = ArmourTemperatureTable.lookup(stack.getItem());
        if (e == null || (e.protection() <= 0.0f && !e.replacesLso()) || !ArmourTemperatureTable.active(e)) {
            return new JsonTemperatureResistance();
        }
        com.temog.notminelegacy.buildingbridges.compat.lso.armour.TemperatureAddOn addOn =
                com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState.addOn;
        if (addOn != null && addOn.overridesTable(stack)) {
            return new JsonTemperatureResistance(); // a trait on this piece replaces what the table would add (LSO's own data and coats stay)
        }
        if (e.replacesLso()) {
            // LSO sums the contributions of all its item-attribute modifiers (its own data included) into one value per kind BEFORE it makes
            // attributes, so a negative delta cancels LSO's shipped number for this item: the set ends at exactly the bridge's numbers.
            float[] lso = com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState.lsoResistance(e.id());
            float target = e.protection() * com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig.protectionMultiplier();
            boolean warm = e.lean() == ArmourTemperatureTable.Lean.WARM;
            float coldDelta = (warm ? target : 0.0f) - lso[0];
            float heatDelta = (warm ? 0.0f : target) - lso[1];
            return new JsonTemperatureResistance(0.0f, heatDelta, coldDelta, 0.0f);
        }
        // only what LSO's own data for this item does not already give, so the same numbers installed twice (the staged datapack) never double
        float v = ArmourTemperatureTable.protectionShortfall(e);
        if (v <= 0.0f) {
            return new JsonTemperatureResistance();
        }
        // (temperature, heat resistance, cold resistance, thermal resistance)
        return e.lean() == ArmourTemperatureTable.Lean.WARM
                ? new JsonTemperatureResistance(0.0f, 0.0f, v, 0.0f)
                : new JsonTemperatureResistance(0.0f, v, 0.0f, 0.0f);
    }
}
