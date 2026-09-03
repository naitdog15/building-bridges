package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.NekomasTrialsConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * BR-02 {@code wildfire-trial-rewards}. Registered from {@code BuildingBridges}' constructor,
 * behind a {@code nekomasfixed} + {@code ntrials} double gate — {@link #register()} is only ever
 * called once both mods are confirmed loaded, so this class never subscribes to the Forge bus on
 * its own.
 *
 * <p>Nekoma's Fixed's {@code NetherFortressPiecesCastleEntranceMixin} places an
 * {@code ntrials:trial_spawner} in the Nether-fortress castle entrance and points its
 * {@code NormalLootTable} / {@code OminousLootTable} NBT at
 * {@code nekomasfixed:spawners/wildfire} / {@code _wildfire_ominous}. As shipped, the normal table
 * is completely empty ({@code {"type":"minecraft:chest","pools":[]}} -- verified against the jar,
 * not assumed) and the ominous table has three rewards but no key. This listener appends one pool
 * of {@code ntrials:trial_key} to the former and one pool of {@code ntrials:ominous_trial_key} to
 * the latter -- additive only, so an NF update that fills its own table just means more loot, not
 * a conflict.
 *
 * <p>Both items are resolved by {@link ResourceLocation} through {@link ForgeRegistries#ITEMS} on
 * every event fire, never cached -- the table reloads on every datapack refresh, and a resolved
 * {@link Item} must never survive past one firing per the standing cross-mod-lookup rule.
 */
public final class NekomasTrialRewardLoot {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation WILDFIRE_SPAWNER_TABLE =
            new ResourceLocation("nekomasfixed", "spawners/wildfire");
    private static final ResourceLocation WILDFIRE_OMINOUS_SPAWNER_TABLE =
            new ResourceLocation("nekomasfixed", "spawners/wildfire_ominous");

    private static final ResourceLocation TRIAL_KEY_ID = new ResourceLocation("ntrials", "trial_key");
    private static final ResourceLocation OMINOUS_TRIAL_KEY_ID =
            new ResourceLocation("ntrials", "ominous_trial_key");

    private static boolean warnedMissingTrialKey = false;
    private static boolean warnedMissingOminousTrialKey = false;

    private NekomasTrialRewardLoot() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NekomasTrialRewardLoot.class);
    }

    @SubscribeEvent
    public static void onLootTableLoad(LootTableLoadEvent event) {
        if (!NekomasTrialsConfig.ENABLE_TRIAL_KEY_REWARDS.get()) return;

        ResourceLocation name = event.getName();
        if (name.equals(WILDFIRE_SPAWNER_TABLE)) {
            appendKeyPool(event, TRIAL_KEY_ID, NekomasTrialsConfig.TRIAL_KEY_COUNT.get(), true);
        } else if (name.equals(WILDFIRE_OMINOUS_SPAWNER_TABLE)) {
            appendKeyPool(event, OMINOUS_TRIAL_KEY_ID, NekomasTrialsConfig.OMINOUS_TRIAL_KEY_COUNT.get(), false);
        }
    }

    private static void appendKeyPool(LootTableLoadEvent event, ResourceLocation itemId, int count, boolean normal) {
        Item key = ForgeRegistries.ITEMS.getValue(itemId);
        if (key == null || key == Items.AIR) {
            // ntrials is loaded (this listener only ever runs behind the double gate) but the item
            // id resolved to nothing -- warn once so a version mismatch is visible instead of the
            // arena just silently paying out less than expected.
            if (normal && !warnedMissingTrialKey) {
                warnedMissingTrialKey = true;
                LOGGER.warn("[buildingbridges] Could not resolve {} -- skipping wildfire trial-key reward", itemId);
            } else if (!normal && !warnedMissingOminousTrialKey) {
                warnedMissingOminousTrialKey = true;
                LOGGER.warn("[buildingbridges] Could not resolve {} -- skipping ominous wildfire trial-key reward", itemId);
            }
            return;
        }

        LootPool pool = LootPool.lootPool()
                .add(LootItem.lootTableItem(key)
                        .apply(SetItemCountFunction.setCount(ConstantValue.exactly(count))))
                .build();
        event.getTable().addPool(pool);
    }
}
