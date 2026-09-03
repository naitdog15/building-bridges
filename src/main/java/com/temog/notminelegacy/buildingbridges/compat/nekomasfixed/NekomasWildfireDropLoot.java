package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.NekomasTrialsConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithLootingCondition;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * BR-03 {@code wildfire-breeze-drops}. Own class, own config toggle, own activation log line --
 * deliberately kept separate from {@link NekomasTrialRewardLoot} even though both share
 * {@link NekomasTrialsConfig} and both react to the same event type. Registered from
 * {@code BuildingBridges}' constructor behind the same {@code nekomasfixed} + {@code ntrials}
 * double gate as BR-02; {@link #register()} is only ever called once both mods are confirmed
 * loaded.
 *
 * <p>Nekoma's Fixed's Wildfire already borrows ntrials' breeze sound events for its own voice
 * slots and is the only wind-mob that spawns outside a Trial Chamber. ntrials gates
 * {@code breeze_rod} -- and with it the Mace and its three enchantments -- behind finding a
 * chamber. This listener appends one conditional pool of {@code ntrials:breeze_rod} to
 * {@code nekomasfixed:entities/wildfire}, giving the fortress Wildfire a second, rarer source for
 * it. Additive only -- NF's own two-entry pool (nether heart, jewel armor trim template) is left
 * exactly as shipped.
 */
public final class NekomasWildfireDropLoot {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation WILDFIRE_ENTITY_TABLE =
            new ResourceLocation("nekomasfixed", "entities/wildfire");
    private static final ResourceLocation BREEZE_ROD_ID = new ResourceLocation("ntrials", "breeze_rod");

    private static boolean warnedMissingBreezeRod = false;

    private NekomasWildfireDropLoot() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NekomasWildfireDropLoot.class);
    }

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        if (!NekomasTrialsConfig.ENABLE_BREEZE_ROD.get()) return;
        if (!event.getName().equals(WILDFIRE_ENTITY_TABLE)) return;

        // Resolved fresh on every fire -- never cached, per the standing cross-mod-lookup rule.
        Item breezeRod = ForgeRegistries.ITEMS.getValue(BREEZE_ROD_ID);
        if (breezeRod == null || breezeRod == Items.AIR) {
            if (!warnedMissingBreezeRod) {
                warnedMissingBreezeRod = true;
                LOGGER.warn("[buildingbridges] Could not resolve {} -- skipping wildfire breeze-rod drop", BREEZE_ROD_ID);
            }
            return;
        }

        float chance = NekomasTrialsConfig.BREEZE_ROD_CHANCE.get().floatValue();
        float lootingBoost = NekomasTrialsConfig.BREEZE_ROD_LOOTING_BOOST.get().floatValue();

        LootPool pool = LootPool.lootPool()
                .add(LootItem.lootTableItem(breezeRod))
                .when(LootItemKilledByPlayerCondition.killedByPlayer())
                .when(LootItemRandomChanceWithLootingCondition.randomChanceAndLootingBoost(chance, lootingBoost))
                .build();
        event.getTable().addPool(pool);
    }
}
