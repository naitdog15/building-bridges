package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.client.EntityEffectVisualClientCache;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.network.NetworkEvent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * S2C: "entity N currently shows these visible status effects" — each entry carries the
 * effect's synchronized registry integer id plus bit 0 of a flags byte for ambience. The client
 * derives colour from its own {@link MobEffect#getColor()} and classifies generated-swirl
 * coverage locally. An empty snapshot clears the client-side entry.
 *
 * <p>Registry ids are encoded with {@link FriendlyByteBuf#writeId} and decoded with
 * {@link FriendlyByteBuf#readById}; no {@code ResourceLocation}, colour, duration, or amplifier
 * is transmitted. Forge's PLAY-state registry handshake guarantees matching ids for a connected
 * client/server pair.
 *
 * <p>The client-only cache class is referenced solely inside the enqueued lambda, so it is
 * never classloaded on a dedicated server (this packet is PLAY_TO_CLIENT and the lambda body
 * only executes on the client) — mirrors {@link VariantChestSyncPacket}.
 */
public class EntityEffectVisualsPacket {

    private final int entityId;
    private final Map<MobEffect, Boolean> effects;

    public EntityEffectVisualsPacket(int entityId, Map<MobEffect, Boolean> effects) {
        this.entityId = entityId;
        this.effects = Collections.unmodifiableMap(new LinkedHashMap<>(effects));
    }

    public static void encode(EntityEffectVisualsPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeVarInt(msg.effects.size());
        for (Map.Entry<MobEffect, Boolean> entry : msg.effects.entrySet()) {
            buf.writeId(BuiltInRegistries.MOB_EFFECT, entry.getKey());
            buf.writeByte(entry.getValue() ? 0x01 : 0x00);
        }
    }

    public static EntityEffectVisualsPacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        int count = buf.readVarInt();
        Map<MobEffect, Boolean> effects = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            MobEffect effect = buf.readById(BuiltInRegistries.MOB_EFFECT);
            int flags = buf.readUnsignedByte();
            effects.put(effect, (flags & 0x01) != 0);
        }
        return new EntityEffectVisualsPacket(entityId, effects);
    }

    public static void handle(EntityEffectVisualsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> EntityEffectVisualClientCache.apply(msg.entityId, msg.effects));
        ctx.get().setPacketHandled(true);
    }
}
