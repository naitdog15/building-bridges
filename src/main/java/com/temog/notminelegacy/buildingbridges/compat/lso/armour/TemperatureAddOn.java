package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Seam between the Armour Temperature bridge and add-ons that contribute to the same temperature maths (today: the Tinkers temperature bridge).
 * LSO-free and Tinkers-free. {@link ArmourTemperatureState#addOn} is null unless an add-on registered itself, so the armour bridge builds and
 * runs on its own (a hotfix of the armour bridge never needs the add-on's code).
 */
public interface TemperatureAddOn {
    /** What the add-on's gear contributes to the temperature maths of this player. Server side, stateless. */
    Contribution contribution(Player player);

    /** True when this stack carries something that REPLACES its Armour Temperature table lean (protection from the table and its penalty and speed are dropped for it). */
    boolean overridesTable(ItemStack stack);

    /** Share (0..1) of the distance to the neutral temperature the body is pulled back per temperature recalculation. 0 = none. */
    float pull(Player player);

    /**
     * @param goodCool       degrees a HOT target is lowered by (never past 20)
     * @param goodWarm       degrees a COLD target is raised by (never past 20)
     * @param badWarmRaw     raw penalty for the hot side, counted in the whole-outfit warm cap
     * @param badCoolThemed  raw penalty for the cold side, counted as themed in the whole-outfit cold cap
     */
    record Contribution(float goodCool, float goodWarm, float badWarmRaw, float badCoolThemed) {
        public static final Contribution NONE = new Contribution(0.0f, 0.0f, 0.0f, 0.0f);

        public boolean isNone() {
            return goodCool <= 0.0f && goodWarm <= 0.0f && badWarmRaw <= 0.0f && badCoolThemed <= 0.0f;
        }
    }
}
