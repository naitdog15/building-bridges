package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import com.temog.notminelegacy.buildingbridges.network.CacSleepStatePacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side record of which mobs are currently asleep under BB's sleep goal (set by the goal on
 * start/stop) plus the S2C sync of that state to clients for the "full treatment" mobs: the five CAC
 * mobs and the {@link NativeSleepCatalog} GOAL rows (Naturalist deer and lizard, wave B1; AM raccoon and tasmanian
 * devil, wave B2). The packet
 * payload is mob-agnostic (entity id + boolean), so widening the list needs no network version bump.
 *
 * <p>Dedicated-server safe: this class imports nothing from {@code net.minecraft.client} or
 * GeckoLib. The client store ({@code client.sleep.CacSleepClientCache}) is reached only from the
 * packet's enqueued client lambda.
 *
 * <h2>Leak analysis</h2>
 * The record holds boxed entity ids only, never an {@link Entity} reference. Entity ids come from a
 * JVM-global increasing counter, so an id is not reused by another entity in the same session.
 * Entries are removed on {@link #set(Mob, boolean) set(.., false)}, on {@link LivingDeathEvent}, on
 * {@link EntityLeaveLevelEvent} (despawn, unload, dimension change, removal), and the whole set is
 * cleared on {@link ServerStoppingEvent}. A mob that unloads while asleep is re-registered by the
 * goal when it restarts after reload.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CacSleepSync {

    private static final String CAC_NAMESPACE = "crittersandcompanions";

    /** Entity-type paths (namespace {@link #CAC_NAMESPACE}) that receive the BB sleep animation/sound sync. */
    private static final Set<String> FULL_TREATMENT_PATHS =
            Set.of("ferret", "otter", "red_panda", "shima_enaga", "snail");

    /** Ids of entities currently asleep. Ids only; no entity references are retained. */
    private static final Set<Integer> ASLEEP = ConcurrentHashMap.newKeySet();

    private CacSleepSync() {}

    /**
     * Called by the sleep goal on start/stop. No-op on a client or for a non-server level. Sends a
     * state change to everyone tracking the mob when it is one of the five full-treatment mobs.
     */
    public static void set(Mob mob, boolean asleep) {
        if (mob == null || mob.level().isClientSide || !(mob.level() instanceof ServerLevel)) return;
        int id = mob.getId();
        boolean changed = asleep ? ASLEEP.add(id) : ASLEEP.remove(id);
        if (!changed) return;
        if (isFullTreatment(mob)) {
            send(mob, asleep);
        }
    }

    /** True when the server believes this (server-side) entity is asleep. Always false for a client-level entity. */
    public static boolean isAsleep(Entity e) {
        if (e == null || e.level().isClientSide) return false;
        return ASLEEP.contains(e.getId());
    }

    /**
     * True for crittersandcompanions:ferret, otter, red_panda, shima_enaga, snail, and for the
     * {@link NativeSleepCatalog} GOAL rows (naturalist:deer, naturalist:lizard, alexsmobs:raccoon,
     * alexsmobs:tasmanian_devil).
     */
    private static boolean isFullTreatment(Entity e) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (key == null) return false;
        if (CAC_NAMESPACE.equals(key.getNamespace())) {
            return FULL_TREATMENT_PATHS.contains(key.getPath());
        }
        return NativeSleepCatalog.isGoalDriven(key.toString());
    }

    private static void send(Mob mob, boolean asleep) {
        try {
            BuildingBridgesNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY.with(() -> mob),
                    new CacSleepStatePacket(mob.getId(), asleep));
        } catch (Throwable t) {
            // Sync is cosmetic; never let a network problem break the goal.
        }
    }

    /** Catch-up for a player walking into range of a sleeping mob. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity target = event.getTarget();
        if (!(target instanceof Mob) || !ASLEEP.contains(target.getId())) return;
        if (!isFullTreatment(target)) return;
        try {
            BuildingBridgesNetwork.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new CacSleepStatePacket(target.getId(), true));
        } catch (Throwable t) {
            // cosmetic
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide || !(e instanceof Mob mob)) return;
        if (ASLEEP.remove(mob.getId()) && isFullTreatment(mob)) {
            send(mob, false);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        ASLEEP.remove(event.getEntity().getId());
    }

    /** Integrated-server stop shares a JVM with the client: do not carry entries into the next world. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ASLEEP.clear();
    }
}
