package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A world that ran True Ending and is later switched to the standard fight, or loses the True Ending
 * jar, can still hold things
 * True Ending left behind: a dragon saved in the middle of an attack (frozen, invulnerable or silent),
 * decoy dragons, guard phantoms and markers. True Ending's own functions would clear them, but they
 * are no longer run. They are tidied up as they load; nothing happens if no entity carries a
 * True Ending tag.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class TrueEndingLeftovers {
    private static final String PREFIX = "trueEnding_";

    private TrueEndingLeftovers() {}

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide()
                || entity.getTags().stream().noneMatch(tag -> tag.startsWith(PREFIX))
                || (EndDragonFightConfig.trueEnding() && EndDragonFightConfig.trueEndingPresent(event.getLevel()))) {
            return;
        }
        if (entity instanceof EnderDragon dragon) {
            if (dragon.getTags().contains("trueEnding_mirrordragon")) {
                event.setCanceled(true);
                return;
            }
            dragon.setNoAi(false);
            dragon.setInvulnerable(false);
            dragon.setSilent(false);
            AttributeInstance maxHealth = dragon.getAttribute(Attributes.MAX_HEALTH);
            if (maxHealth != null) {
                maxHealth.setBaseValue(200.0D);
            }
            dragon.setHealth(Math.min(dragon.getHealth(), 200.0F));
            AttributeInstance knockback = dragon.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
            if (knockback != null) {
                knockback.setBaseValue(0.0D);
            }
            if (dragon.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.TOTEM_OF_UNDYING)) {
                dragon.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
            dragon.getTags().stream().filter(tag -> tag.startsWith(PREFIX)).toList().forEach(dragon::removeTag);
        } else if (entity instanceof Phantom || entity instanceof Marker) {
            event.setCanceled(true);
        }
    }
}
