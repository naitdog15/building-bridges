package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Forge-bus side of the weave. Registered whenever Create Nuclear and Oh No, More Meteors! are both loaded (no
 * Enlightend needed); every handler stands down unless {@link WeaveGate#active()}.
 */
public final class WeaveEvents {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");

    private WeaveEvents() {}

    /** End of each level tick: the furnace scheduler (an Enlightend part). */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level && WeaveGate.enlightend()) {
            FurnaceWeave.tick(level);
        }
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level && WeaveGate.leak()) {
            ReactorLeak.tick(level);
        }
    }

    /**
     * Veyrite fallout: once a second per target, staggered by entity id. Players always; other mobs only when the
     * {@code mobExposure} switch is on.
     */
    @SubscribeEvent
    public static void onExposureTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (!WeaveGate.fallout() || entity.level().isClientSide
                || (entity.tickCount + entity.getId()) % 20 != 0
                || !(entity instanceof net.minecraft.world.entity.player.Player || WeaveGate.mobExposure())) {
            return;
        }
        VeyriteFallout.tick(entity);
    }

    /** Cindrite conduction on contagious mobs and players (a Create Nuclear + ONMM part). */
    @SubscribeEvent
    public static void onTargetTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (WeaveGate.cindriteTarget() && !entity.level().isClientSide) {
            CindriteConduction.tick(entity);
        }
    }

    /** Meteoric shelter drain (a Create Nuclear + ONMM part): every 10 ticks per mob that carries a dose. */
    @SubscribeEvent
    public static void onShelterTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (WeaveGate.shelter() && !entity.level().isClientSide) {
            MeteoricShelter.tick(entity);
        }
    }

    /** Start of each server tick: the scan budget resets and deferred scans run. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START && WeaveGate.active()) {
            ScanBudget.startTick();
        }
    }

    /**
     * Keeps a mob's dose ledger and held dose true when the Enlightend merge's own tick handler is not there to do it
     * (no Enlightend installed): weave doses use the same ledger. With Enlightend installed that handler does it.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (NuclearBridge.modsPresent()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        boolean active = WeaveGate.active();
        boolean applied = false;
        if (data.contains(CreateNuclearHooks.LEDGER_UNTIL)) {
            if (active) {
                applied = CreateNuclearHooks.reconcile(entity);
            } else {
                CreateNuclearHooks.clearLedger(entity);
            }
        }
        if (data.contains(CreateNuclearHooks.HELD_DOSE)) {
            if (active) {
                if (!applied) {
                    CreateNuclearHooks.resumeHeld(entity);
                }
            } else {
                data.remove(CreateNuclearHooks.HELD_DOSE);
                data.remove(CreateNuclearHooks.HELD_UNTIL);
            }
        }
    }

    @SubscribeEvent
    public static void onNeighbourNotify(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof ServerLevel level && WeaveGate.active()) {
            SourceFieldCache.invalidateAround(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            SourceFieldCache.invalidateChunk(level, event.getChunk().getPos());
            ActiveRegistries.invalidateChunk(level, event.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            SourceFieldCache.clearLevel(level);
            ActiveRegistries.clearLevel(level);
            ScanBudget.dropLevel(level.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (WeaveGate.active()) {
            // One line for the performance test: the busiest tick's block reads, the cache and the server's tick time.
            LOGGER.info("weave perf: peakReadsPerTick={} budget={} totalReads={} queuedScans={} peakQueued={} maxWaitTicks={} droppedScans={} retryQueued={} cacheHits={} cacheMisses={} avgTickMs={}",
                    ScanBudget.peak(), WeaveGate.scanBudget(), ScanBudget.total(), ScanBudget.queued(), ScanBudget.peakQueued(), ScanBudget.maxWait(),
                    ScanBudget.dropped(), CindriteConduction.retryQueued(), SourceFieldCache.hits(), SourceFieldCache.misses(),
                    String.format(java.util.Locale.ROOT, "%.2f", event.getServer().getAverageTickTime()));
        }
        WeaveScan.clearPending();
        VeyriteFallout.clear();
        CindriteConduction.clearAll();
        SourceFieldCache.clearAll();
        ActiveRegistries.clearAll();
        ScanBudget.clear();
    }
}
