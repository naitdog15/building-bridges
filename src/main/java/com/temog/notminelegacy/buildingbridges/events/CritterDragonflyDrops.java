package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.critters.CritterColours;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * A CAC dragonfly killed by a frog drops Naturalist's matching froglass (one item, added next to CAC's
 * own drops). Mirrors Naturalist's dragonfly loot table: variant 0 azure, 1 verdant, 2 crimson.
 * Registered only when crittersandcompanions AND naturalist are loaded. Server-side only, gated by
 * {@link CrittersBridgeConfig#dragonflyColoursEnabled()} (server authoritative).
 */
public final class CritterDragonflyDrops {

    private static final String[] FROGLASS = {"azure_froglass", "verdant_froglass", "crimson_froglass"};

    private CritterDragonflyDrops() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CritterDragonflyDrops.class);
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        try {
            LivingEntity dragonfly = event.getEntity();
            if (dragonfly.level().isClientSide || !CritterColours.isCacDragonfly(dragonfly)) return;
            if (!CrittersBridgeConfig.dragonflyColoursEnabled()) return;
            if (!dragonfly.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
            Entity killer = event.getSource().getEntity();
            if (killer == null || killer.getType() != EntityType.FROG) return;
            if (EcosystemTameGuard.isProtectedPet(dragonfly)
                    || EcosystemTameGuard.isArmouredCritterDragonfly(dragonfly)) return;
            int variant = CritterColours.getDragonflyVariant(dragonfly);
            if (variant < 0 || variant > 2) return;
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("naturalist", FROGLASS[variant]));
            if (item == null || item == Items.AIR) return;
            event.getDrops().add(new ItemEntity(dragonfly.level(), dragonfly.getX(), dragonfly.getY(),
                    dragonfly.getZ(), new ItemStack(item)));
        } catch (Throwable ignored) {
            // never break death drops
        }
    }
}
