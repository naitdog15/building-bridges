package com.temog.notminelegacy.buildingbridges.compat.deepaether;

import com.aetherteam.aether.item.EquipmentUtil;
import com.temog.notminelegacy.buildingbridges.config.ReachMergeConfig;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import top.theillusivec4.curios.api.SlotResult;

import java.util.UUID;

/**
 * The worn-gloves half of the merged Reach enchantment, and the combined cap.
 *
 * <p>Overdue Overhauls' Reach already gives a held tool its bonus (an attribute modifier on the
 * tool's own stack). This class adds what only a bridge can see, server-side and per player:
 * <ol>
 *   <li><b>Gloves.</b> Reach on the worn Aether gloves adds its level as block reach — block only,
 *       exactly like Deep Aether's Gloves Block Reach it absorbs. Gloves still carrying the old
 *       {@code deep_aether:gloves_reach} keep the bonus Deep Aether's own mixin gives them; here
 *       they are only <em>counted</em>.</li>
 *   <li><b>Combined cap.</b> The held tool's block-reach bonus (its own reach + Reach) plus the
 *       gloves' bonus is held to {@link ReachMergeConfig#MAX_COMBINED_REACH_BONUS}. The overflow
 *       comes off the gloves' share, never the tool's, through one negative modifier.</li>
 * </ol>
 * Reach on tool and gloves <em>adds</em> (III + III = +6); the cap is what bounds it.
 *
 * <p>Why a reconciler instead of a Curios attribute event: the gloves' share depends on the tool
 * in the main hand, and Curios only re-evaluates a curio when the curio itself changes — a hotbar
 * swap would leave a stale gloves modifier. This re-derives both modifiers from the two stacks on
 * every main-hand change and every {@value #CHECK_INTERVAL_TICKS} ticks (which also covers gloves
 * being equipped, broken, login and respawn — transient modifiers are not saved). The attribute is
 * synced to the client, so the client's pick range agrees.
 */
public final class ReachMergeHandler {

    private static final UUID GLOVES_REACH_UUID = UUID.fromString("fb579916-691a-484d-9f3f-819f6932b450");
    private static final UUID CAP_TRIM_UUID = UUID.fromString("c2871a0c-9a44-4cc0-ae61-2805ad9f8052");
    private static final int CHECK_INTERVAL_TICKS = 10;

    private ReachMergeHandler() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.player instanceof ServerPlayer player)) return;
        if (player.tickCount % CHECK_INTERVAL_TICKS != 0) return;
        reconcile(player);
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getSlot() != EquipmentSlot.MAINHAND) return;
        if (event.getEntity() instanceof ServerPlayer player) reconcile(player);
    }

    private static void reconcile(ServerPlayer player) {
        Attribute blockReach = ForgeMod.BLOCK_REACH.get();
        AttributeInstance instance = player.getAttribute(blockReach);
        if (instance == null) return;

        if (!ReachMergeConfig.ENABLED.get()) {
            apply(instance, GLOVES_REACH_UUID, "Reach gloves", 0.0D);
            apply(instance, CAP_TRIM_UUID, "Reach cap trim", 0.0D);
            return;
        }

        // Enchantments are resolved by id: neither Overdue Overhauls nor Deep Aether is imported.
        Enchantment reach = ForgeRegistries.ENCHANTMENTS.getValue(ReachMergeGate.OO_REACH);
        Enchantment legacyGlovesReach = ForgeRegistries.ENCHANTMENTS.getValue(ReachMergeGate.DEEP_AETHER_GLOVES_REACH);

        SlotResult worn = EquipmentUtil.getGloves(player);
        ItemStack gloves = worn == null ? ItemStack.EMPTY : worn.stack();
        int reachOnGloves = level(reach, gloves);
        int legacyOnGloves = level(legacyGlovesReach, gloves);

        double toolBonus = 0.0D;
        ItemStack held = player.getMainHandItem();
        for (AttributeModifier modifier : held.getAttributeModifiers(EquipmentSlot.MAINHAND).get(blockReach)) {
            if (modifier.getOperation() == AttributeModifier.Operation.ADDITION) {
                toolBonus += modifier.getAmount();
            }
        }

        double glovesBonus = reachOnGloves + legacyOnGloves;
        double overflow = toolBonus + glovesBonus - ReachMergeConfig.MAX_COMBINED_REACH_BONUS.get();
        // Never trim more than the gloves contribute: a tool that alone exceeds the cap is left as is.
        double trim = -Math.min(glovesBonus, Math.max(0.0D, overflow));

        apply(instance, GLOVES_REACH_UUID, "Reach gloves", reachOnGloves);
        apply(instance, CAP_TRIM_UUID, "Reach cap trim", trim);
    }

    private static int level(Enchantment enchantment, ItemStack stack) {
        return enchantment == null || stack.isEmpty() ? 0 : EnchantmentHelper.getTagEnchantmentLevel(enchantment, stack);
    }

    /** Sets {@code id} to exactly {@code amount} (removing it at zero), touching the attribute only on change. */
    private static void apply(AttributeInstance instance, UUID id, String name, double amount) {
        AttributeModifier current = instance.getModifier(id);
        if (amount == 0.0D) {
            if (current != null) instance.removeModifier(id);
            return;
        }
        if (current != null) {
            if (current.getAmount() == amount) return;
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.ADDITION));
    }
}
