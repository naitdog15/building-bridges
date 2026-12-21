package com.temog.notminelegacy.buildingbridges.compat.lso.armour.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureTable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * Adds one short line to the tooltip of an armour piece that takes part in the Armour Temperature bridge, stating only the
 * trade-off ("Runs warm: overheats faster (+0.5 in the heat)"). LSO already prints the resistances, so nothing else is added.
 *
 * <p>Client only: subscribed under {@code Dist.CLIENT}, so the dedicated server never loads this class. It reads the table
 * and the config through {@link ArmourTemperatureTable} alone (no LSO class, no armour-mod class), which is loaded from the
 * jar on both sides and already honours the master switch, the per-mod switch and the group switch. A piece that is not in
 * a table, or whose bridge is off, or whose penalty works out to 0 (no LSO data to derive it from) gets no line.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
@OnlyIn(Dist.CLIENT)
public final class ArmourTemperatureTooltip {

    public static final String KEY_WARM = "tooltip.buildingbridges.lso_armour.warm";
    public static final String KEY_COOL = "tooltip.buildingbridges.lso_armour.cool";

    private ArmourTemperatureTooltip() {}

    /** LOW priority so the line lands after LSO's own resistance lines instead of between them. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || !ArmourTemperatureTable.active(stack.getItem())) {
            return;
        }
        ArmourTemperatureTable.Description d = ArmourTemperatureTable.describe(stack);
        if (d == null || d.penaltyDegrees() <= 0.0049) {
            return;
        }
        String degrees = String.format(Locale.ROOT, "%.1f", d.penaltyDegrees());
        String key = d.lean() == ArmourTemperatureTable.Lean.WARM ? KEY_WARM : KEY_COOL;
        event.getToolTip().add(Component.translatable(key, degrees).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
