package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Server-side driver behind {@code ParticleEffectsMultiEffectParticleMixin}'s client-side
 * fallback for ordinary mobs. Vanilla only ever syncs individual {@code MobEffectInstance}s to
 * a {@code ServerPlayer}'s own client (self, on join, mount→rider) — never to observers watching
 * an ordinary mob — so for everything else the client only has the single blended
 * {@code DATA_EFFECT_COLOR_ID}, which is exactly the "2+ effects collapse to one swirl" bug the
 * mixin fixes for self/mount but not for mobs. This class pushes every visible effect's identity
 * and ambience ({@code EntityEffectVisualsPacket}), allowing each client to classify covered
 * effects locally and derive colours from its own registry.
 *
 * <h2>Why change-detection lives on updateInvisibilityStatus, not tickEffects</h2>
 * {@code LivingEntity#updateInvisibilityStatus()} is declared directly on {@code LivingEntity}
 * and runs once from the dirty-effects branch after mutations have settled. A TAIL hook therefore
 * sees additions, updates, ordinary removals, {@code removeAllEffects()}, and NBT-loaded effects
 * without polling every affected entity every tick.
 *
 * <h2>Why {@code particle_effects} presence is NOT checked here</h2>
 * {@code particle_effects} is a client-side-only mod. A dedicated server legitimately never has
 * it installed even when connected players do — so a server-side {@code ModList} check here
 * would be actively wrong: gating on it would disable this feature for every player on every
 * dedicated server, including the ones who do have the client mod, while telling us nothing
 * useful in the one case (singleplayer/integrated server) where the server's own ModList happens
 * to match the client's. A capability-handshake packet (client announces on join) was considered
 * and rejected: the payload this class produces is already minimal and rare thanks to the four
 * gates below, so the bytes saved wouldn't justify another packet type plus per-player state.
 * The client side of this bridge (see {@code EntityEffectVisualClientCache}) still gates on the
 * mod correctly, because a client's own {@code ModList} IS reliable for itself.
 *
 * <h2>The four cost gates actually enforced</h2>
 * <ol>
 *   <li>Never for {@link Player} entities (a player's own effects are already real client-side
 *       data; remote-player identities are deliberately excluded for privacy).</li>
 *   <li>Only visible effects are relayed; empty snapshots clear the client entry.</li>
 *   <li>Only sent when the identity/ambience snapshot differs from the last one sent for that
 *       entity (see {@link #LAST_SENT}).</li>
 *   <li>Sent via {@code PacketDistributor.TRACKING_ENTITY} (see
 *       {@link BuildingBridgesNetwork#sendEffectVisualsToTracking}), never dimension/world-wide.</li>
 * </ol>
 */
public final class EntityEffectVisualSyncTracker {

    /**
     * entityId -&gt; last visible effect identity/ambience snapshot sent. Map equality is
     * iteration-order independent, so the unspecified iteration order of
     * {@code LivingEntity#getActiveEffects()} cannot cause false-positive re-sends.
     *
     * <p>Only holds entries for entities currently showing at least one visible effect. The
     * moment the snapshot becomes empty, one clear packet is sent and the entry is removed.
     * {@link #onEntityLeave} additionally evicts on despawn/death/removal.
     */
    private static final Map<Integer, Map<MobEffect, Boolean>> LAST_SENT = new HashMap<>();

    private EntityEffectVisualSyncTracker() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(EntityEffectVisualSyncTracker.class);
    }

    /** Called from {@code mixin.common.MultiEffectSyncMixin}'s updateInvisibilityStatus inject. */
    public static void onEffectsChanged(LivingEntity entity) {
        if (entity.level().isClientSide) return;
        if (entity instanceof Player) return;

        int entityId = entity.getId();
        Map<MobEffect, Boolean> visuals = visibleVisuals(entity);

        if (visuals.isEmpty()) {
            if (LAST_SENT.remove(entityId) != null) {
                BuildingBridgesNetwork.sendEffectVisualsToTracking(entity, Map.of());
            }
            return;
        }

        Map<MobEffect, Boolean> previous = LAST_SENT.get(entityId);
        if (visuals.equals(previous)) return;

        LAST_SENT.put(entityId, visuals);
        BuildingBridgesNetwork.sendEffectVisualsToTracking(entity, visuals);
    }

    private static Map<MobEffect, Boolean> visibleVisuals(LivingEntity entity) {
        Collection<MobEffectInstance> active = entity.getActiveEffects();
        if (active.isEmpty()) return Map.of();

        Map<MobEffect, Boolean> visuals = new HashMap<>(active.size());
        for (MobEffectInstance instance : active) {
            MobEffect effect = instance.getEffect();
            if (!instance.isVisible() || effect == null) continue;
            visuals.put(effect, instance.isAmbient());
        }
        return visuals.isEmpty() ? Map.of() : Map.copyOf(visuals);
    }

    /**
     * Catch-up sync for a player who just started tracking an already-affected entity — without
     * this, a player walking into render distance after the last effect change would never learn
     * the entity's visuals. The snapshot is deliberately recomputed from the target instead of
     * trusting {@link #LAST_SENT}. Mirrors {@code VariantChestEvents#onStartTracking}.
     */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity target = event.getTarget();
        if (!(target instanceof LivingEntity living) || target instanceof Player) return;

        Map<MobEffect, Boolean> visuals = visibleVisuals(living);
        if (!visuals.isEmpty()) {
            BuildingBridgesNetwork.sendEffectVisualsToPlayer(
                    player, target.getId(), visuals);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        LAST_SENT.remove(event.getEntity().getId());
    }

    /** Also clears on integrated-server stop (singleplayer world unload happens in the same JVM
     *  as the client, so stale entries would otherwise persist into the next world loaded). */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_SENT.clear();
    }
}
