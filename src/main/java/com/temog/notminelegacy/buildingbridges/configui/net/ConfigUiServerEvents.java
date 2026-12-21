package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
import com.temog.notminelegacy.buildingbridges.configui.catalog.BridgeCatalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStores;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ConfigUiServerEvents {
    private ConfigUiServerEvents() {}
    private static final Map<UUID, Long> SNAPSHOTS = new HashMap<>();
    private static final Map<UUID, ArrayDeque<Long>> EDITS = new HashMap<>();
    private static final AtomicBoolean DIRTY = new AtomicBoolean();
    private static ConfigMirrorPacket lastMirror;
    private static long lastBroadcast;
    public static synchronized boolean allowSnapshot(UUID id) {
        long now = System.nanoTime(); Long before = SNAPSHOTS.get(id);
        if (before != null && now - before < 500_000_000L) return false;
        SNAPSHOTS.put(id, now); return true;
    }
    public static synchronized boolean allowEdit(UUID id) {
        long now = System.nanoTime(); var times = EDITS.computeIfAbsent(id, key -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() >= 10_000_000_000L) times.removeFirst();
        if (times.size() >= 10) return false; times.addLast(now); return true;
    }
    public static void markMirrorDirty() { DIRTY.set(true); }
    private static ConfigMirrorPacket mirror() {
        Map<KeyRef, Object> values = new LinkedHashMap<>();
        for (var bridge : BridgeCatalog.get().bridges()) for (var key : bridge.mirrorKeys())
            ConfigStores.get(key.storeId()).filter(store -> store.side() != StoreSide.CLIENT && store.isAvailable()).ifPresent(store -> {
                // An oversized hand-edited value is left out rather than failing the whole broadcast.
                Object value = store.read(key.path()); if (value != null && ConfigValues.encodable(value)) values.put(key, value);
            });
        return new ConfigMirrorPacket(values, BridgeLatches.all());
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            BuildingBridgesNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), mirror());
        }
    }
    @SubscribeEvent public static synchronized void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID(); SNAPSHOTS.remove(id); EDITS.remove(id);
    }
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        RestartTracker.captureServerBaseline(ConfigStores.localValues(), BridgeCatalog.get().schemas()); markMirrorDirty();
    }
    @SubscribeEvent public static synchronized void stopped(ServerStoppedEvent event) {
        RestartTracker.resetServer(); SNAPSHOTS.clear(); EDITS.clear(); lastMirror = null; lastBroadcast = 0; DIRTY.set(false);
    }
    @SubscribeEvent public static void datapacks(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) { RestartTracker.acknowledge(ApplyTiming.DATAPACK_RELOAD, ConfigStores.localValues()); markMirrorDirty(); }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long now = System.nanoTime(); if (now - lastBroadcast < 1_000_000_000L) return;
        // Latches can be recorded after login without a config reload.
        if (!DIRTY.get() && lastMirror != null && lastMirror.latches().equals(BridgeLatches.all())) return;
        if (ServerLifecycleHooks.getCurrentServer() == null) return;
        DIRTY.set(false); lastBroadcast = now; ConfigMirrorPacket next = mirror();
        if (!next.equals(lastMirror)) {
            BuildingBridgesNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), next); lastMirror = next;
        }
    }
}
