package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Prevents Buzzier Bees from handing out its glass-bottle bee and endermite bottles when
 * Supplementaries is present, so players use an empty Supp jar to catch those mobs instead.
 *
 * Buzzier Bees' {@code BBEvents.bottleBug} (endermite) and {@code BBEvents.bottleBee} (bee)
 * both subscribe to {@link PlayerInteractEvent.EntityInteractSpecific} at DEFAULT priority.
 * We cancel at HIGH priority so Forge never delivers the event to BB's handlers.
 *
 * Scope: bee and endermite only. Silverfish is handled by {@link SilverfishBottleSuppression}.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BuzzierBugBottleSuppression {

    private BuzzierBugBottleSuppression() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) return;
        if (!FireflyBridgeCompat.isSupplementariesLoaded()) return;
        if (!FireflyBridgeCompat.isBuzzierBeesLoaded()) return;

        ItemStack held = event.getItemStack();
        if (!held.is(Items.GLASS_BOTTLE)) return;

        Entity target = event.getTarget();
        if (target == null) return;

        EntityType<?> type = target.getType();
        if (type != EntityType.BEE && type != EntityType.ENDERMITE) return;

        Player player = event.getEntity();
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);
    }
}
