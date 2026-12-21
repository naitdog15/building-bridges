package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.TemperatureAddOn;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** The Tinkers bridge's contribution to the armour bridge's temperature maths (see {@link TemperatureAddOn}). Server side, stateless. */
public final class TinkersAddOn implements TemperatureAddOn {
    @Override
    public Contribution contribution(Player player) {
        if (player == null || player.level().isClientSide() || !TinkersTemperatureConfig.on()) {
            return Contribution.NONE;
        }
        TinkersGear.Gear g = TinkersGear.read(player);
        float held = TinkersTemperatureConfig.heldFraction();
        float coolWeight = TinkersTemperatureMath.weight(g.coolShares(), g.coolHeld(), held);
        float warmWeight = TinkersTemperatureMath.weight(g.warmShares(), g.warmHeld(), held);
        float goodFull = TinkersTemperatureConfig.goodFullSet();
        float cap = TinkersTemperatureConfig.goodCap();
        float badFull = TinkersTemperatureConfig.badFullSet();
        float badCap = TinkersTemperatureConfig.badCap();
        return new Contribution(
                TinkersTemperatureMath.good(coolWeight, goodFull, cap),
                TinkersTemperatureMath.good(warmWeight, goodFull, cap),
                TinkersTemperatureMath.bad(warmWeight, badFull, badCap),
                TinkersTemperatureMath.bad(coolWeight, badFull, badCap));
    }

    @Override
    public boolean overridesTable(ItemStack stack) {
        return TinkersTemperatureConfig.on() && TinkersGear.replacesTable(stack);
    }

    /** The startup probe sets this (0..1) to force a pull on whoever it is testing; negative = off. Only touched on the server thread at start-up. */
    static volatile float forcedPull = -1.0f;

    @Override
    public float pull(Player player) {
        if (forcedPull >= 0.0f) {
            return forcedPull;
        }
        if (player == null || player.level().isClientSide() || !TinkersTemperatureConfig.temperatureOn()) {
            return 0.0f;
        }
        TinkersGear.Gear g = TinkersGear.read(player);
        return TinkersTemperatureMath.pull(g.temperaturePieces(), g.temperatureHeld(), TinkersTemperatureConfig.pullArmour(), TinkersTemperatureConfig.pullTool());
    }

    /** Hook for tests and the wiring. */
    public static void install() {
        ArmourTemperatureState.addOn = new TinkersAddOn();
    }
}
