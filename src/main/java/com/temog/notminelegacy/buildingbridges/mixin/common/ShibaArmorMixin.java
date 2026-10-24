package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.blackgear.vanillabackport.common.level.entities.mob.animal.wolf.ModCrackiness;
import com.blackgear.vanillabackport.common.level.items.WolfArmorItem;
import com.temog.notminelegacy.buildingbridges.ShibaWolfArmorData;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import java.util.UUID;

/**
 * Applied to Shiba when both Quark and VanillaBackport are present.
 *
 * <p>Client-side: returns SUCCESS from mobInteract so the hand swings.
 * Actual equip/unequip is handled server-side by ShibaWolfArmorHandler.
 *
 * <p>Syncs wolf armor crackiness to clients via a custom EntityDataAccessor
 * because Minecraft's equipment sync ignores durability-only changes.
 */
@Mixin(value = Shiba.class, remap = false)
public abstract class ShibaArmorMixin implements ShibaWolfArmorData {

    @Unique
    private static final EntityDataAccessor<Integer> buildingbridges$WOLF_ARMOR_CRACK =
            SynchedEntityData.defineId(Shiba.class, EntityDataSerializers.INT);

    @Unique
    private SynchedEntityData buildingbridges$getData() {
        return ((Entity)(Object)this).getEntityData();
    }

    // ── SynchedEntityData registration ───────────────────────────────────
    //
    // NOTE (refmap/SRG fix): defineSynchedData/readAdditionalSaveData/mobInteract below all
    // target genuine vanilla-declared overrides — Quark's own compiled Shiba override ships
    // under each method's real SRG name even in the "deobfuscated" dev jar (confirmed via
    // javap against run/mods_raw/Quark-*.jar), so the literal readable name fails to bind at
    // runtime. See NaturalistAlligatorNestTargetVetoMixin's javadoc for the general background.

    @Inject(method = {"defineSynchedData", "m_8097_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$defineCrackData(CallbackInfo ci) {
        buildingbridges$getData().define(buildingbridges$WOLF_ARMOR_CRACK, 0);
    }

    /** Restore the synced crack level after the entity loads its saved data. */
    @Inject(method = {"addAdditionalSaveData", "m_7380_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$syncCrackOnLoad(CompoundTag tag, CallbackInfo ci) {
        Shiba self = (Shiba) (Object) this;
        if (self.level().isClientSide()) return;
        ItemStack armor = self.getItemBySlot(EquipmentSlot.CHEST);
        int level = (!armor.isEmpty() && armor.getItem() instanceof WolfArmorItem)
                ? ModCrackiness.WOLF_ARMOR.byDamage(armor).ordinal() : 0;
        buildingbridges$setWolfArmorCrack(level);
    }

    // ── ShibaWolfArmorData ───────────────────────────────────────────────

    @Override
    public int buildingbridges$getWolfArmorCrack() {
        return buildingbridges$getData().get(buildingbridges$WOLF_ARMOR_CRACK);
    }

    @Override
    public void buildingbridges$setWolfArmorCrack(int ordinal) {
        buildingbridges$getData().set(buildingbridges$WOLF_ARMOR_CRACK, ordinal);
    }

    // ── Client-side hand-swing (mobInteract HEAD) ────────────────────────

    @Inject(method = {"mobInteract", "m_6071_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void temog$armorInteract(Player player, InteractionHand hand,
                                     CallbackInfoReturnable<InteractionResult> cir) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;
        Shiba shiba = (Shiba) (Object) this;
        if (!shiba.isTame()) return;
        UUID ownerUUID = shiba.getOwnerUUID();
        if (ownerUUID == null || !ownerUUID.equals(player.getUUID())) return;
        if (!shiba.level().isClientSide()) return;

        ItemStack held = player.getItemInHand(hand);
        ItemStack chest = shiba.getItemBySlot(EquipmentSlot.CHEST);
        boolean wouldEquip   = held.getItem() instanceof WolfArmorItem && chest.isEmpty();
        boolean wouldUnequip = held.isEmpty() && !chest.isEmpty() && player.isDiscrete();
        boolean wouldShear   = held.is(Items.SHEARS) && !chest.isEmpty();
        if (wouldEquip || wouldUnequip || wouldShear) {
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }
}
