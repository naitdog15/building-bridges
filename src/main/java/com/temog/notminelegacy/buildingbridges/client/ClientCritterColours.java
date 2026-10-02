package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side store of "entity id -> snail colour / dragonfly variant", fed by
 * CritterColourSyncPacket (entity ForgeData is server-only).
 *
 * <p>Server authoritative, clients render what they receive: nothing here (or in its consumers)
 * reads the colour config, which is COMMON and not synchronised to clients. A value exists on the
 * client only because the server produced and synced it.
 *
 * <p>Two stores per kind. The LIVE map holds values for entities that exist in the client level; it
 * is unbounded (bounded in practice by the loaded entity count) and an entry is removed only on
 * EntityLeaveLevelEvent, logout or login. Values that arrive before their entity exists go to a
 * separate PENDING cache, bounded (256 entries, oldest evicted) with age expiry (600 ticks of
 * client game time) applied lazily on insert/lookup. A pending value is promoted to live when the
 * entity joins the client level (EntityJoinLevelEvent) or lazily on lookup.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class ClientCritterColours {

    private static final int MAX_PENDING = 256;
    private static final long PENDING_TTL_TICKS = 600L;

    private static final class Pending {
        final int value;
        final long tick;

        Pending(int value, long tick) {
            this.value = value;
            this.tick = tick;
        }
    }

    private static final Map<Integer, Integer> SNAIL = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> DRAGONFLY = new ConcurrentHashMap<>();
    /** Each guarded by synchronized on itself. Insertion ordered (oldest first). */
    private static final Map<Integer, Pending> PENDING_SNAIL = new LinkedHashMap<>();
    private static final Map<Integer, Pending> PENDING_DRAGONFLY = new LinkedHashMap<>();

    private ClientCritterColours() {}

    private static Map<Integer, Integer> map(byte kind) {
        return kind == 0 ? SNAIL : kind == 1 ? DRAGONFLY : null;
    }

    private static Map<Integer, Pending> pending(byte kind) {
        return kind == 0 ? PENDING_SNAIL : kind == 1 ? PENDING_DRAGONFLY : null;
    }

    private static long now() {
        try {
            Level level = Minecraft.getInstance().level;
            return level == null ? 0L : level.getGameTime();
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static boolean entityExists(int entityId) {
        try {
            Level level = Minecraft.getInstance().level;
            return level != null && level.getEntity(entityId) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Drops expired entries (oldest first); caller holds the pending lock. */
    private static void expire(Map<Integer, Pending> p, long now) {
        Iterator<Pending> it = p.values().iterator();
        while (it.hasNext()) {
            Pending e = it.next();
            if (now - e.tick > PENDING_TTL_TICKS || e.tick > now) {
                it.remove();
            } else {
                break;
            }
        }
    }

    /** Runs on the client thread (called from enqueueWork). */
    public static void apply(int entityId, byte kind, int value) {
        Map<Integer, Integer> live = map(kind);
        Map<Integer, Pending> pend = pending(kind);
        if (live == null || pend == null) return;
        synchronized (pend) {
            pend.remove(entityId);
        }
        if (value < 0) {
            live.remove(entityId);
            return;
        }
        if (entityExists(entityId)) {
            live.put(entityId, value);
            return;
        }
        long now = now();
        synchronized (pend) {
            expire(pend, now);
            pend.put(entityId, new Pending(value, now));
            Iterator<Integer> it = pend.keySet().iterator();
            while (pend.size() > MAX_PENDING && it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    /** -1 when unknown/unset/default. Promotes a pending value if its entity now exists. */
    public static int get(int entityId, byte kind) {
        Map<Integer, Integer> live = map(kind);
        Map<Integer, Pending> pend = pending(kind);
        if (live == null || pend == null) return -1;
        Integer v = live.get(entityId);
        if (v != null) return v;
        synchronized (pend) {
            if (pend.isEmpty()) return -1;
            expire(pend, now());
            Pending p = pend.get(entityId);
            if (p == null) return -1;
            if (entityExists(entityId)) {
                pend.remove(entityId);
                live.put(entityId, p.value);
            }
            return p.value;
        }
    }

    public static int getSnail(int entityId) {
        return get(entityId, (byte) 0);
    }

    public static int getDragonfly(int entityId) {
        return get(entityId, (byte) 1);
    }

    public static void clear() {
        SNAIL.clear();
        DRAGONFLY.clear();
        synchronized (PENDING_SNAIL) {
            PENDING_SNAIL.clear();
        }
        synchronized (PENDING_DRAGONFLY) {
            PENDING_DRAGONFLY.clear();
        }
    }

    private static void promote(int id, Map<Integer, Integer> live, Map<Integer, Pending> pend) {
        Pending p;
        synchronized (pend) {
            p = pend.remove(id);
            if (p != null && now() - p.tick > PENDING_TTL_TICKS) p = null;
        }
        if (p != null) live.put(id, p.value);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            int id = event.getEntity().getId();
            promote(id, SNAIL, PENDING_SNAIL);
            promote(id, DRAGONFLY, PENDING_DRAGONFLY);
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            int id = event.getEntity().getId();
            SNAIL.remove(id);
            DRAGONFLY.remove(id);
            synchronized (PENDING_SNAIL) {
                PENDING_SNAIL.remove(id);
            }
            synchronized (PENDING_DRAGONFLY) {
                PENDING_DRAGONFLY.remove(id);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
