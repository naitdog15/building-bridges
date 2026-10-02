package com.temog.notminelegacy.buildingbridges.mixin.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carries the exact Critters and Companions colour/variant through a Naturalist snail bucket.
 *
 * <p>{@code CritterSnailBucketBridge} writes the harmless extra keys {@code bb_cac_colour} (-1 or 0..15)
 * and {@code bb_cac_variant} (0..2) into the Naturalist bucket NBT. When the bucket is released Naturalist
 * calls {@code Snail.loadFromBucketTag(CompoundTag)} on the new snail; this TAIL injection copies the two
 * keys into the snail's persistent data, where {@code LegacyCritterMigration} prefers them over the lossy
 * {@code Color} mapping (so a genuinely brown-dyed CAC snail stays brown-dyed and the base variant survives).
 * It also copies {@code bb_cac_slime_harvest_cooldown} (1..6000 ticks) and {@code bb_no_convert}. The latter is
 * WRITTEN by a second injection into Naturalist's bucket save method ({@code Bucketable.saveToBucketTag(ItemStack)},
 * SRG {@code m_6872_}) when the snail carries the marker (set by the reverse command), so the restored
 * Naturalist snail is not auto-converted again after a bucket round trip.
 * Nothing else is touched; values are range-validated and absent keys are ignored.
 *
 * <p>Naturalist ships SRG names, so the target is a string with {@code remap = false} and the literal
 * SRG name {@code m_142278_} ({@code Bucketable.loadFromBucketTag}); {@code require = 0} keeps a
 * signature change from crashing the game. Gated by the plugin on BOTH crittersandcompanions and naturalist.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Snail", remap = false)
public abstract class NaturalistSnailBucketDataMixin {

    @Inject(method = "m_142278_", at = @At("TAIL"), remap = false, require = 0)
    private void buildingbridges$copyCacBucketKeys(CompoundTag tag, CallbackInfo ci) {
        if (tag == null || !((Object) this instanceof Entity self)) return;
        CompoundTag pd = self.getPersistentData();
        if (tag.contains("bb_cac_colour", Tag.TAG_ANY_NUMERIC)) {
            int c = tag.getInt("bb_cac_colour");
            if (c >= -1 && c <= 15) pd.putInt("bb_cac_colour", c);
        }
        if (tag.contains("bb_cac_variant", Tag.TAG_ANY_NUMERIC)) {
            int v = tag.getInt("bb_cac_variant");
            if (v >= 0 && v <= 2) pd.putInt("bb_cac_variant", v);
        }
        if (tag.contains("bb_cac_slime_harvest_cooldown", Tag.TAG_ANY_NUMERIC)) {
            int cd = tag.getInt("bb_cac_slime_harvest_cooldown");
            if (cd > 0 && cd <= 6000) pd.putInt("bb_cac_slime_harvest_cooldown", cd);
        }
        if (tag.getBoolean("bb_no_convert")) pd.putBoolean("bb_no_convert", true);
    }

    /** Bucket SAVE side: keeps the reverse-command marker on the bucket so release does not auto-convert. */
    @Inject(method = "m_6872_", at = @At("TAIL"), remap = false, require = 0)
    private void buildingbridges$saveNoConvert(ItemStack stack, CallbackInfo ci) {
        if (stack == null || !((Object) this instanceof Entity self)) return;
        if (self.getPersistentData().getBoolean("bb_no_convert")) stack.getOrCreateTag().putBoolean("bb_no_convert", true);
    }
}
