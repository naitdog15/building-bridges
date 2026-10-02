package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.critters.CritterColours;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;

/**
 * Colour handling for Critters and Companions snails (Naturalist parity): dye to colour, water bottle
 * to wash, inheritance on breeding, and the StartTracking catch-up sync for snails and dragonflies.
 * Registered only when crittersandcompanions AND naturalist are loaded. Server-side interaction is
 * gated by {@link CrittersBridgeConfig#snailColoursEnabled()}. Server authoritative, clients render
 * what they receive: the client never reads that config (COMMON configs are not synced), its
 * interaction branch only predicts from the synced colour copy.
 */
public final class CritterSnailColourEvents {

    private CritterSnailColourEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CritterSnailColourEvents.class);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        try {
            Entity target = event.getTarget();
            if (!(target instanceof Mob) || !CritterColours.isCacSnail(target)) return;
            boolean client = event.getLevel().isClientSide();
            // Server authoritative: only the server reads the (unsynced COMMON) config; the client
            // predicts from its synced colour copy and stays harmless if the server then refuses.
            if (!client && !CrittersBridgeConfig.snailColoursEnabled()) return;
            Player player = event.getEntity();
            ItemStack held = player.getItemInHand(event.getHand());
            if (held.isEmpty()) return;
            int current = CritterColours.getSnailColour(target);

            if (held.getItem() instanceof DyeItem dye) {
                int wanted = dye.getDyeColor().getId();
                if (wanted == current) return;
                if (!client) {
                    CritterColours.setSnailColour(target, wanted);
                    if (!player.getAbilities().instabuild) held.shrink(1);
                    target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                            SoundEvents.DYE_USE, SoundSource.PLAYERS, 1.0F, 1.0F);
                    spawnDyeParticles(target, dye.getDyeColor());
                }
                consume(event, client);
                return;
            }

            if (held.is(Items.POTION) && PotionUtils.getPotion(held) == Potions.WATER) {
                if (current == -1) return;
                if (!client) {
                    CritterColours.setSnailColour(target, -1);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                        if (held.isEmpty()) {
                            player.setItemInHand(event.getHand(), bottle);
                        } else if (!player.getInventory().add(bottle)) {
                            player.drop(bottle, false);
                        }
                    }
                    target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                            SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1.0F, 1.0F);
                }
                consume(event, client);
            }
        } catch (Throwable ignored) {
            // cosmetic feature: never break interaction
        }
    }

    private static void consume(PlayerInteractEvent.EntityInteract event, boolean client) {
        event.setCancellationResult(InteractionResult.sidedSuccess(client));
        event.setCanceled(true);
    }

    private static void spawnDyeParticles(Entity target, DyeColor colour) {
        if (!(target.level() instanceof ServerLevel level)) return;
        float[] rgb = colour.getTextureDiffuseColors();
        level.sendParticles(new DustParticleOptions(new Vector3f(rgb[0], rgb[1], rgb[2]), 1.0F),
                target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                12, target.getBbWidth() * 0.4, target.getBbHeight() * 0.3, target.getBbWidth() * 0.4, 0.02);
    }

    /** Child inherits one parent's colour 50/50 (including undyed); other creation paths stay -1. */
    @SubscribeEvent
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        try {
            Mob a = event.getParentA();
            Mob b = event.getParentB();
            Entity child = event.getChild();
            if (child == null || !CritterColours.isCacSnail(child)
                    || !CritterColours.isCacSnail(a) || !CritterColours.isCacSnail(b)) return;
            Mob source = child.level().getRandom().nextBoolean() ? a : b;
            CritterColours.setSnailColour(child, CritterColours.getSnailColour(source));
        } catch (Throwable ignored) {
            // never break breeding
        }
    }

    /** Catch-up sync for CAC snails (colour) and dragonflies (variant) entering a player's tracking range. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CritterColours.sync(event.getTarget(), player);
        }
    }
}
