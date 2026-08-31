package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side store of "entity id → (effect registry int id → ambient flag)", fed by
 * {@code EntityEffectVisualsPacket}. Vanilla only ever syncs individual
 * {@code MobEffectInstance}s to a player's own client (self / on join / mount→rider) — never to
 * observers watching an ordinary mob — so {@code ParticleEffectsMultiEffectParticleMixin} falls
 * back to this cache when {@code LivingEntity#getActiveEffects()} comes back empty for a
 * non-player entity.
 *
 * <h2>Bounding</h2>
 * Mirrors {@code VariantChestClientCache} exactly:
 * <ul>
 *   <li>Server-side ({@code events.EntityEffectVisualSyncTracker}) only holds/sends an entry
 *       while an entity has visible effects. The instant that stops being true it sends one
 *       explicit empty-snapshot clear and drops its own record.</li>
 *   <li>{@link #onEntityLeave} evicts immediately on despawn/death/removal regardless (covers
 *       an entity that stays affected right up to removal, which would otherwise never
 *       receive a clear packet).</li>
 *   <li>{@link #onLoggingOut} clears the whole map on disconnect/world-unload.</li>
 * </ul>
 *
 * <h2>Mod-presence gate</h2>
 * {@link #apply} is a no-op whenever Particle Effects isn't loaded on THIS client. Unlike the
 * server (which cannot reliably know any given connected client's mod list, since
 * {@code particle_effects} is client-side-only and a dedicated server legitimately never has it
 * installed even when players do), a client always knows its own {@link net.minecraftforge.fml.ModList}
 * accurately — so this check is genuinely free and correct, and keeps this map permanently empty
 * on any client that could never read it anyway (the consuming mixin class itself is never mixed
 * into {@code LivingEntity} without the mod present — see {@code BuildingBridgesMixinPlugin}).
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class EntityEffectVisualClientCache {

    private static final Map<Integer, Map<Integer, Boolean>> VISUALS = new ConcurrentHashMap<>();

    private EntityEffectVisualClientCache() {}

    public static void apply(int entityId, Map<MobEffect, Boolean> effects) {
        if (!ParticleEffectsBridge.isParticleEffectsLoaded()) {
            return;
        }
        if (effects == null || effects.isEmpty()) {
            VISUALS.remove(entityId);
            return;
        }

        Map<Integer, Boolean> snapshot = new LinkedHashMap<>(effects.size());
        for (Map.Entry<MobEffect, Boolean> entry : effects.entrySet()) {
            MobEffect effect = entry.getKey();
            int effectId = effect == null ? -1 : BuiltInRegistries.MOB_EFFECT.getId(effect);
            snapshot.put(effectId, entry.getValue());
        }
        VISUALS.put(entityId, Collections.unmodifiableMap(snapshot));
    }

    @Nullable
    public static Map<Integer, Boolean> get(int entityId) {
        return VISUALS.get(entityId);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            VISUALS.remove(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        VISUALS.clear();
    }
}
