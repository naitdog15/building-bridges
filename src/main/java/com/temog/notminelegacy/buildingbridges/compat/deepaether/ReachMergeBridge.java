package com.temog.notminelegacy.buildingbridges.compat.deepaether;

import com.aetherteam.aether.item.accessories.gloves.GlovesItem;

import com.temog.notminelegacy.buildingbridges.config.ReachMergeConfig;
import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;

import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;

import java.util.function.Predicate;

/**
 * Wiring for the Deep Aether x Overdue Overhauls Reach merge: one enchantment, Overdue
 * Overhauls' {@code overdueoverhauls:reach}, that works on tools and on Aether gloves and absorbs
 * Deep Aether's {@code deep_aether:gloves_reach}.
 *
 * <p>Touched only behind {@link ReachMergeGate#isOpen()} — this class and {@link
 * ReachMergeHandler} import Aether directly. It tells Overdue Overhauls two things over
 * InterModComms, by string method name and JDK/vanilla payload types, so neither module ever
 * imports the other:
 * <ul>
 *   <li>Aether gloves are valid Reach targets (table, anvil, books);</li>
 *   <li>Deep Aether's Gloves Block Reach cannot share a stack with Reach.</li>
 * </ul>
 * What Reach then <em>does</em> on gloves is {@link ReachMergeHandler}; the Brass Dungeon book is
 * swapped by {@code DeepAetherReachLootMixin}.
 */
public final class ReachMergeBridge {

    // Mirrors overdueoverhauls' ReachEnchantHooks#IMC_* as literals — never an import.
    private static final String IMC_EXTRA_TARGET = "reach_extra_target";
    private static final String IMC_EXCLUSIVE_ENCHANT = "reach_exclusive_enchant";

    private ReachMergeBridge() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ReachMergeBridge::onInterModEnqueue);
        MinecraftForge.EVENT_BUS.register(ReachMergeHandler.class);
    }

    private static void onInterModEnqueue(InterModEnqueueEvent event) {
        // Master off (fail-open until the spec has loaded): send nothing, so Overdue Overhauls keeps
        // its own glove targeting. Latched for this launch; changing it needs a restart.
        boolean sent = BridgeFlags.isOn(ReachMergeConfig.SPEC, ReachMergeConfig.ENABLED);
        BridgeLatches.record("deep-aether-overdue-overhauls-reach", sent);
        if (!sent) return;
        Predicate<Item> aetherGloves = item -> item instanceof GlovesItem;
        InterModComms.sendTo(ReachMergeGate.OO_MODID, IMC_EXTRA_TARGET, () -> aetherGloves);
        InterModComms.sendTo(ReachMergeGate.OO_MODID, IMC_EXCLUSIVE_ENCHANT,
                () -> ReachMergeGate.DEEP_AETHER_GLOVES_REACH);
    }
}
