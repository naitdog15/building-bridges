package com.temog.notminelegacy.buildingbridges;

import com.blackgear.vanillabackport.common.level.entities.mob.animal.wolf.ModCrackiness;
import com.blackgear.vanillabackport.common.level.items.WolfArmorItem;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import com.temog.notminelegacy.buildingbridges.ShibaWolfArmorData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import java.util.UUID;

/**
 * Applies wolf armor enchantment runtime effects to Quark Shiba dogs.
 *
 * <p>Mirrors 1.21.1 wolf armor behavior: armor absorbs ALL non-bypassing damage
 * (Shiba takes 0 HP), durability decreases instead. Also handles Curse of
 * Vanishing on death. Mending is structurally separate: Building Bridges registers either its
 * standalone fallback subscriber or Overdue Overhauls' target provider, never both.
 *
 * <p>Equip/unequip is handled by {@link #onShibaInteract} via {@code PlayerInteractEvent.EntityInteract}.
 * {@link com.temog.notminelegacy.buildingbridges.mixin.common.ShibaArmorMixin} handles the client-side
 * hand-swing animation only.
 *
 * <p>Registered manually from {@link BuildingBridges} only when both Quark and
 * VanillaBackport are loaded.
 */
public final class ShibaWolfArmorHandler {

    private ShibaWolfArmorHandler() {}

    private static final ResourceLocation WOLF_ARMOR_DAMAGE_SOUND = new ResourceLocation("minecraft", "item.wolf_armor.damage");
    private static final ResourceLocation WOLF_ARMOR_CRACK_SOUND  = new ResourceLocation("minecraft", "item.wolf_armor.crack");

    public static void register() {
        MinecraftForge.EVENT_BUS.register(ShibaWolfArmorHandler.class);
    }

    // ── PlayerInteractEvent.EntityInteract — Equip / Unequip ─────────────

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onShibaInteract(PlayerInteractEvent.EntityInteract event) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;
        if (!(event.getTarget() instanceof Shiba shiba)) return;
        if (event.getEntity().level().isClientSide()) return;
        if (!shiba.isTame()) return;
        UUID ownerUUID = shiba.getOwnerUUID();
        Player player = event.getEntity();
        if (ownerUUID == null || !ownerUUID.equals(player.getUUID())) return;

        InteractionHand hand = event.getHand();
        ItemStack held = player.getItemInHand(hand);
        ItemStack currentArmor = shiba.getItemBySlot(EquipmentSlot.CHEST);

        // Shears — matching VanillaBackport's wolf: damage shears 1, drop armor at Shiba
        if (held.is(Items.SHEARS) && !currentArmor.isEmpty()) {
            if (EnchantmentHelper.hasBindingCurse(currentArmor)) return;
            ItemStack removed = currentArmor.copy();
            shiba.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            syncCrackLevel(shiba, 0);
            held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
            shiba.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, 1.0f, 0.8f);
            shiba.spawnAtLocation(removed);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
            return;
        }

        if (held.getItem() instanceof WolfArmorItem && currentArmor.isEmpty()) {
            ItemStack toEquip = held.copy();
            toEquip.setCount(1);
            shiba.setItemSlot(EquipmentSlot.CHEST, toEquip);
            shiba.setDropChance(EquipmentSlot.CHEST, 2.0f);
            syncCrackLevel(shiba, 0);
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            shiba.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, 1.0f, 1.0f);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
            return;
        }

        if (held.isEmpty() && !currentArmor.isEmpty() && player.isDiscrete()) {
            if (EnchantmentHelper.hasBindingCurse(currentArmor)) return;
            if (!player.addItem(currentArmor.copy())) {
                shiba.spawnAtLocation(currentArmor.copy());
            }
            shiba.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            syncCrackLevel(shiba, 0);
            shiba.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, 1.0f, 0.8f);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    // ── LivingHurtEvent — Resistance + Protection + Thorns ───────────────

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onShibaHurt(LivingHurtEvent event) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;
        if (!(event.getEntity() instanceof Shiba shiba)) return;
        if (shiba.level().isClientSide()) return;

        ItemStack armor = shiba.getItemBySlot(EquipmentSlot.CHEST);
        if (armor.isEmpty() || !(armor.getItem() instanceof WolfArmorItem)) return;

        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return;

        float amount = event.getAmount();
        int armorDamage = Mth.ceil(amount);

        // Damage armor durability; armor absorbs the entire hit (matches 1.21.1 Shiba.actuallyHurt)
        ModCrackiness.Level oldCrack = ModCrackiness.WOLF_ARMOR.byDamage(armor);
        armor.hurtAndBreak(armorDamage, shiba, h -> h.broadcastBreakEvent(EquipmentSlot.CHEST));

        if (armor.isEmpty()) {
            syncCrackLevel(shiba, 0);
        } else {
            ModCrackiness.Level newCrack = ModCrackiness.WOLF_ARMOR.byDamage(armor);
            syncCrackLevel(shiba, newCrack.ordinal());
            if (newCrack != oldCrack) {
                SoundEvent crackSound = ForgeRegistries.SOUND_EVENTS.getValue(WOLF_ARMOR_CRACK_SOUND);
                if (crackSound != null) shiba.playSound(crackSound, 1.0f, 1.0f);
            }
            SoundEvent damageSound = ForgeRegistries.SOUND_EVENTS.getValue(WOLF_ARMOR_DAMAGE_SOUND);
            if (damageSound != null) shiba.playSound(damageSound, 1.0f, 1.0f);
        }

        // Shiba takes zero HP damage — hurt animation + knockback still fire from hurt() after return
        event.setAmount(0.0f);
    }

    // ── LivingDeathEvent — Curse of Vanishing ────────────────────────────

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onShibaDeath(LivingDeathEvent event) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;
        if (!(event.getEntity() instanceof Shiba shiba)) return;
        if (shiba.level().isClientSide()) return;
        if (shiba.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;

        ItemStack armor = shiba.getItemBySlot(EquipmentSlot.CHEST);
        if (!armor.isEmpty() && EnchantmentHelper.hasVanishingCurse(armor)) {
            armor.setCount(0);
        }
    }

    static boolean isMendableArmor(ItemStack stack) {
        return !stack.isEmpty()
                && stack.isDamaged()
                && stack.getItem() instanceof WolfArmorItem
                && EnchantmentHelper.getItemEnchantmentLevel(Enchantments.MENDING, stack) > 0;
    }

    static void syncCrackLevel(Shiba shiba, int ordinal) {
        if (shiba instanceof ShibaWolfArmorData data) {
            data.buildingbridges$setWolfArmorCrack(ordinal);
        }
    }

}
