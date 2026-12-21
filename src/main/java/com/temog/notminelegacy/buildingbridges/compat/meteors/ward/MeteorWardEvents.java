package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Forge event wiring of the Sky Ward meteor hooks: the join veto (LOWEST, after every variant and size handler),
 * the in-flight sweep, and the pending chest store. Registered on the Forge bus by {@link MeteorWardBridge}.
 * Statics only; the meteor sets are server-thread only and cleared when the server stops.
 */
public final class MeteorWardEvents {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");
    /** Pending chest jobs are tried this often. */
    private static final int PENDING_EVERY = 20;
    /** A job whose chunk never loads is dropped after this many game ticks (30 days). */
    private static final long JOB_EXPIRY = 24000L * 30L;

    private static final Map<ResourceKey<Level>, Set<Entity>> IN_FLIGHT = new HashMap<>();
    private static boolean warned;

    private MeteorWardEvents() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // Resolves the Remnant Stars API now so the one-time log line shows up at startup, not on the first meteor.
        if (MeteorWardGate.hooksOpen() && MeteorsCompatConfig.meteorWardEnabled()) {
            SkyWardBridge.available();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        IN_FLIGHT.clear();
    }

    /** Layer 1: cancel the join of a meteor that lands in a ward. LOWEST so size and variant claims are final. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            if (event.getLevel().isClientSide() || !(event.getLevel() instanceof ServerLevel level)) {
                return;
            }
            Entity e = event.getEntity();
            if (!MeteorsAe2Marker.isOmmMeteor(e) || !MeteorWardGate.active()) {
                return;
            }
            if (MeteorWardPolicy.vetoIfWarded(level, e)) {
                event.setCanceled(true);
                return;
            }
            IN_FLIGHT.computeIfAbsent(level.dimension(), k -> Collections.newSetFromMap(new IdentityHashMap<>())).add(e);
        } catch (Throwable t) {
            warn(t);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        try {
            if (event.getLevel().isClientSide() || IN_FLIGHT.isEmpty()) {
                return;
            }
            Set<Entity> set = IN_FLIGHT.get(event.getLevel().dimension());
            if (set != null) {
                set.remove(event.getEntity());
            }
        } catch (Throwable t) {
            warn(t);
        }
    }

    /** Layer 2 (sweep of meteors already in flight) and the pending chest store. */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.level.isClientSide() || !(event.level instanceof ServerLevel level)) {
            return;
        }
        try {
            long t = level.getGameTime();
            Set<Entity> set = IN_FLIGHT.get(level.dimension());
            if (set != null && !set.isEmpty() && t % MeteorsCompatConfig.meteorWardSweepTicks() == 0 && MeteorWardGate.active()) {
                sweep(level, set);
            }
            if (t % PENDING_EVERY == 0) {
                pending(level);
            }
        } catch (Throwable ex) {
            warn(ex);
        }
    }

    private static void sweep(ServerLevel level, Set<Entity> set) {
        for (Entity e : new ArrayList<>(set)) {
            if (e.isRemoved()) {
                set.remove(e);
                continue;
            }
            if (MeteorWardPolicy.vetoIfWarded(level, e)) {
                set.remove(e);
                e.discard();
            }
        }
    }

    private static void pending(ServerLevel level) {
        MeteorWardData data = MeteorWardData.get(level.getServer());
        if (data.jobs.isEmpty() || !MeteorsCompatConfig.isEnabled()) {
            return;
        }
        String dim = level.dimension().location().toString();
        for (Iterator<MeteorWardData.Job> it = new ArrayList<>(data.jobs).iterator(); it.hasNext(); ) {
            MeteorWardData.Job job = it.next();
            if (!job.dim.equals(dim)) {
                continue;
            }
            if (MeteorWardChests.tryComplete(level, data, job)) {
                data.removeJob(job);
            } else if (level.getGameTime() - job.created > JOB_EXPIRY) {
                LOGGER.info("[BuildingBridges] Sky Ward: a tribute chest at {} {} in {} never found a loaded chunk, dropping the job", job.x, job.z, dim);
                data.removeJob(job);
            }
        }
    }

    private static void warn(Throwable t) {
        if (!warned) {
            warned = true;
            LOGGER.warn("[BuildingBridges] Sky Ward: an event handler failed; the meteor is left alone", t);
        }
    }
}
