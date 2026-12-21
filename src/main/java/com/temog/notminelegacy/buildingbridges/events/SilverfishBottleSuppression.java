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
 * Makes Buzzier Bees' "Bottle of Silverfish" unobtainable when Supplementaries is present,
 * so the surviving "silverfish in a jar" is a real Supplementaries jar (caught with an empty
 * Supp jar — enabled via this mod's supplementaries:jar_catchable datapack tag).
 *
 * Buzzier Bees grants the bottle from {@code BBEvents.bottleBug}, which listens on
 * {@link PlayerInteractEvent.EntityInteractSpecific} (right-click a silverfish with a vanilla
 * glass bottle). We subscribe at {@link EventPriority#HIGH} and cancel that interaction for
 * silverfish; because Forge does not deliver cancelled events to default-priority listeners,
 * Buzzier Bees' handler never runs and the bottle is never created.
 *
 * Scope: silverfish only (per current task). Endermite/bee bottles are left untouched for now.
 * When Supplementaries is absent, this does nothing and Buzzier Bees behaves normally.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SilverfishBottleSuppression {

    private SilverfishBottleSuppression() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) return;
        if (!FireflyBridgeCompat.isSupplementariesLoaded()) return;

        ItemStack held = event.getItemStack();
        if (!held.is(Items.GLASS_BOTTLE)) return;

        Entity target = event.getTarget();
        if (target == null || target.getType() != EntityType.SILVERFISH) return;

        // Block Buzzier Bees from turning the glass bottle into a Bottle of Silverfish.
        // The player should use an empty Supplementaries jar to catch the silverfish instead.
        Player player = event.getEntity();
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);
    }
}
