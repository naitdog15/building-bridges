package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.critters.CritterColours;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Lets a player bucket a Critters and Companions snail into a Naturalist snail bucket (the reverse
 * of {@link LegacyCritterMigration}: releasing that bucket spawns a Naturalist snail which the
 * migration converts back to a CAC snail with the same Variant). No compile dependency on either
 * mod: registry ids and NBT key strings only. Registered only when BOTH mods are loaded.
 *
 * <p>Mirrors Naturalist's own {@code Snail.bucketMobPickup} (vanilla {@code Bucketable} flow):
 * trigger is a right-click with an EMPTY {@code minecraft:bucket} on a living snail, the bucket
 * stack is {@code naturalist:snail_bucket} carrying the vanilla default keys (NoAI, Silent,
 * NoGravity, Glowing, Invulnerable, Health, hover name) plus int {@code Color}; the stack is swapped
 * in with {@code ItemUtils.createFilledResult(.., false)}, the sound is
 * {@code naturalist:item.bucket.fill_snail}, the {@code FILLED_BUCKET} advancement trigger fires and
 * the entity is discarded.
 *
 * <p>Refused (event left untouched, so CAC's own interaction runs): tamed snails (owner/sitting
 * state does not fit in bucket NBT and it would let others steal pets), babies (the bucket stores
 * no age), snails that ride or carry passengers, leashed snails (the lead would be lost on discard), and when {@code bucketCritterSnail} is off.
 *
 * <p>Colour: bucket {@code Color} = {@code bbColourToNatColor(bb_snail_colour)} (undyed -> 12 brown), so a
 * plain Naturalist release shows the matching dye. Two harmless extra keys keep the exact CAC state:
 * {@code bb_cac_colour} (-1 or 0..15, preserves a genuinely brown-dyed CAC snail) and {@code bb_cac_variant}
 * (base Variant 0..2). {@code NaturalistSnailBucketDataMixin} copies both into the released snail's
 * persistent data and {@link LegacyCritterMigration} prefers them over the lossy Color mapping. A third key,
 * {@code bb_cac_slime_harvest_cooldown} (remaining ticks, 1..6000, written only when above 0), is copied the
 * same way and restored as {@code SlimeHarvestCooldown} on conversion, so bucketing cannot reset the cooldown.
 */
public final class CritterSnailBucketBridge {

    private static final ResourceLocation CAC_SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    private static final ResourceLocation NAT_SNAIL_BUCKET = new ResourceLocation("naturalist", "snail_bucket");
    private static final ResourceLocation NAT_FILL_SOUND = new ResourceLocation("naturalist", "item.bucket.fill_snail");

    /** Harmless extra bucket NBT key: the original CAC Variant. */
    private static final String STASH_KEY = "bb_cac_variant";
    /** Harmless extra bucket NBT key: the exact CAC colour (-1 undyed, 0..15). */
    private static final String COLOUR_KEY = "bb_cac_colour";

    /** Harmless extra bucket NBT key: remaining slime harvest cooldown in ticks (1..6000), only when above 0. */
    private static final String COOLDOWN_KEY = "bb_cac_slime_harvest_cooldown";
    private static final int MAX_SLIME_COOLDOWN = 20 * 60 * 5;

    /** Naturalist snail max health, used to scale the CAC health fraction (CAC snail max is 16). */
    private static final float NAT_SNAIL_MAX_HEALTH = 2.0F;

    private CritterSnailBucketBridge() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CritterSnailBucketBridge.class);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        Entity target = event.getTarget();
        if (!(target instanceof LivingEntity snail) || !snail.isAlive()) return;
        if (!CAC_SNAIL.equals(ForgeRegistries.ENTITY_TYPES.getKey(snail.getType()))) return;
        Player player = event.getEntity();
        ItemStack held = player.getItemInHand(event.getHand());
        if (!held.is(Items.BUCKET)) return;
        if (!CrittersBridgeConfig.bridgeEnabled() || !CrittersBridgeConfig.BUCKET_CRITTER_SNAIL.get()) return;
        if (EcosystemTameGuard.isProtectedPet(snail)
                || (snail instanceof TamableAnimal t && t.isTame())
                || snail.isBaby() || snail.isVehicle() || snail.isPassenger()
                || (snail instanceof Mob m && m.isLeashed())) {
            return;
        }
        Item bucketItem = ForgeRegistries.ITEMS.getValue(NAT_SNAIL_BUCKET);
        if (bucketItem == null || bucketItem == Items.AIR) return;

        CompoundTag saved = snail.saveWithoutId(new CompoundTag());
        int variant = Math.floorMod(saved.getInt("Variant"), 3);
        int colour = CritterColours.getSnailColour(snail); // -1 undyed, 0..15

        ItemStack filled = new ItemStack(bucketItem);
        CompoundTag tag = filled.getOrCreateTag();
        if (snail.hasCustomName()) filled.setHoverName(snail.getCustomName());
        if (saved.getBoolean("NoAI")) tag.putBoolean("NoAI", true);
        if (snail.isSilent()) tag.putBoolean("Silent", true);
        if (snail.isNoGravity()) tag.putBoolean("NoGravity", true);
        if (snail.hasGlowingTag()) tag.putBoolean("Glowing", true);
        if (snail.isInvulnerable()) tag.putBoolean("Invulnerable", true);
        float fraction = Math.max(0.0F, Math.min(1.0F, snail.getHealth() / Math.max(1.0F, snail.getMaxHealth())));
        tag.putFloat("Health", Math.max(1.0F, fraction * NAT_SNAIL_MAX_HEALTH));
        tag.putInt("Color", CritterColours.bbColourToNatColor(colour));
        tag.putInt(COLOUR_KEY, colour);
        tag.putInt(STASH_KEY, variant);
        int cooldown = Math.max(0, Math.min(MAX_SLIME_COOLDOWN, saved.getInt("SlimeHarvestCooldown")));
        if (cooldown > 0) tag.putInt(COOLDOWN_KEY, cooldown);

        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(NAT_FILL_SOUND);
        if (sound == null) sound = SoundEvents.BUCKET_FILL;
        snail.level().playSound(null, snail.getX(), snail.getY(), snail.getZ(), sound, SoundSource.NEUTRAL, 1.0F, 1.0F);

        ItemStack result = ItemUtils.createFilledResult(held, player, filled, false);
        player.setItemInHand(event.getHand(), result);
        if (player instanceof ServerPlayer sp) CriteriaTriggers.FILLED_BUCKET.trigger(sp, filled);
        snail.discard();

        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}
