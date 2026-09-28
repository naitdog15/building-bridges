package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Set;

/**
 * Feature 1 (bed hiding) server-tick handler — plan §1/§4.1: drains the pending-removal queue
 * ({@link CockroachBedHide#onBedRemoved}'s next-tick releases) then runs the 20-tick dwell pass,
 * for every level, every server tick. Registered next to {@code CockroachSpiderEventHandler} in
 * {@code BuildingBridges}'s alexsmobs block (scaffold-owned edit).
 */
public final class CockroachBedEventHandler {

    /** Plan §1 "Dwell exit": the periodic release pass runs every 20 ticks per level. */
    private static final int DWELL_INTERVAL_TICKS = 20;

    /** Plan §1 "Dwell exit": at most 2 releases per bed per pass. */
    private static final int DWELL_MAX_RELEASES_PER_BED = 2;

    private CockroachBedEventHandler() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CockroachBedEventHandler.class);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (ServerLevel level : event.getServer().getAllLevels()) {
            // Deferred half of the destroy-eject fix — drained every tick so a bed destroyed this
            // tick releases its hidden cockroaches on the very next one, never inside setBlockState
            // itself (plan §1 "Destroy eject").
            CockroachBedReserve.drainPendingReleases(level);

            if (level.getGameTime() % DWELL_INTERVAL_TICKS == 0L) {
                runDwellPass(level);
            }
        }
    }

    /**
     * Plan §1 "Dwell exit": visits only the positions {@link CockroachBedReserveData} tracks (no
     * per-tick work when nothing is tracked — acceptance item 5), releasing each tracked half's due
     * entries and untracking a position once it has no bed/BlockEntity left or its list drains
     * empty.
     */
    private static void runDwellPass(ServerLevel level) {
        CockroachBedReserveData tracker = CockroachBedReserveData.get(level);
        Set<BlockPos> tracked = tracker.positions();
        if (tracked.isEmpty()) {
            return;
        }

        long gameTime = level.getGameTime();
        for (BlockPos pos : tracked) {
            if (!level.isLoaded(pos) || !level.shouldTickBlocksAt(pos)) {
                continue;
            }
            if (!level.getBlockState(pos).is(BlockTags.BEDS) || level.getBlockEntity(pos) == null) {
                tracker.unregister(pos);
                continue;
            }
            int remaining = CockroachBedReserve.releaseDue(level, pos, gameTime, DWELL_MAX_RELEASES_PER_BED);
            if (remaining == 0) {
                tracker.unregister(pos);
            }
        }
    }
}
