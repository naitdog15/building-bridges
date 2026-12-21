package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;

import net.minecraft.world.effect.MobEffect;

/**
 * BuildingBridges network channel. Carries the variant mounted-chest sync (S2C — entity
 * persistent NBT is never synced by vanilla/Forge, so the client needs to be told which variant
 * chest a donkey/mule/capybara is wearing), the crocodilian grip-struggle attack (C2S — see
 * {@link GripStruggleAttackPacket}), the entity-effect visual sync (S2C — visible effect
 * registry identities plus ambience for observers of ordinary mobs, enabling client-local
 * Particle Effects/generated-swirl selection; see {@link EntityEffectVisualsPacket}).
 */
public final class BuildingBridgesNetwork {

    private static final String VERSION = "8";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(BuildingBridges.MODID, "sync"),
            () -> VERSION,
            VERSION::equals,
            VERSION::equals
    );

    private BuildingBridgesNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(VariantChestSyncPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(VariantChestSyncPacket::decode)
                .encoder(VariantChestSyncPacket::encode)
                .consumerMainThread(VariantChestSyncPacket::handle)
                .add();

        CHANNEL.messageBuilder(GripStruggleAttackPacket.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .decoder(GripStruggleAttackPacket::decode)
                .encoder(GripStruggleAttackPacket::encode)
                .consumerMainThread(GripStruggleAttackPacket::handle)
                .add();

        CHANNEL.messageBuilder(EntityEffectVisualsPacket.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(EntityEffectVisualsPacket::decode)
                .encoder(EntityEffectVisualsPacket::encode)
                .consumerMainThread(EntityEffectVisualsPacket::handle)
                .add();

        CHANNEL.messageBuilder(CritterColourSyncPacket.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(CritterColourSyncPacket::decode)
                .encoder(CritterColourSyncPacket::encode)
                .consumerMainThread(CritterColourSyncPacket::handle)
                .add();

        CHANNEL.messageBuilder(CacSleepStatePacket.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(CacSleepStatePacket::decode)
                .encoder(CacSleepStatePacket::encode)
                .consumerMainThread(CacSleepStatePacket::handle)
                .add();

        CHANNEL.messageBuilder(NuclearStatePacket.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .decoder(NuclearStatePacket::decode)
                .encoder(NuclearStatePacket::encode)
                .consumerMainThread(NuclearStatePacket::handle)
                .add();

        com.temog.notminelegacy.buildingbridges.configui.net.ConfigUiNetwork.register(CHANNEL);

    }

    /** Sends the variant key ("" clears) to every player currently tracking the entity. */
    public static void sendVariantToTracking(Entity entity, String variantKey) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity),
                new VariantChestSyncPacket(entity.getId(), variantKey));
    }

    /** Sends the variant key to a single player (used when they start tracking the entity). */
    public static void sendVariantToPlayer(ServerPlayer player, int entityId, String variantKey) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new VariantChestSyncPacket(entityId, variantKey));
    }

    /**
     * Sends the entity's current visible effect identity/ambience snapshot (or an empty map to
     * clear) to every player currently tracking it. See
     * {@code events.EntityEffectVisualSyncTracker} for change detection.
     */
    public static void sendEffectVisualsToTracking(
            Entity entity, Map<MobEffect, Boolean> effects) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity),
                new EntityEffectVisualsPacket(entity.getId(), effects));
    }

    /** Catch-up sync to a single player who just started tracking an already-affected entity. */
    public static void sendEffectVisualsToPlayer(
            ServerPlayer player, int entityId, Map<MobEffect, Boolean> effects) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new EntityEffectVisualsPacket(entityId, effects));
    }

    /** Sends a CAC snail colour (kind 0) / dragonfly variant (kind 1) to everyone tracking the entity. */
    public static void sendCritterColourToTracking(Entity entity, byte kind, int value) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity),
                new CritterColourSyncPacket(entity.getId(), kind, value));
    }

    /** Catch-up sync of a CAC snail colour / dragonfly variant to one player (StartTracking). */
    public static void sendCritterColourToPlayer(ServerPlayer player, int entityId, byte kind, int value) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new CritterColourSyncPacket(entityId, kind, value));
    }
}
