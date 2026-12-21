package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Impact;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Drives the paid meteor rite deliveries kept in {@link MeteorRiteDeliveryData} (saved with the world, so a restart
 * loses nothing). Does nothing at all while there is no pending delivery. Server thread only. Registered on the Forge
 * bus by the bridge.
 *
 * <p>Delivery state machine (ruling 6: a paid rite meteor must never fail):
 * <pre>
 * payout --&gt; QUEUED --due, column ticking and viable (else divert in the ring)--&gt; spawn --&gt; SPAWNED
 * QUEUED   --no ticking viable column in the ring yet--&gt; QUEUED (retried every second)
 * QUEUED   --spawn refused (seam, variant switched off)--&gt; QUEUED (retried every 10 s)
 * SPAWNED  --entity unloaded with its chunk / changed dimension--&gt; SPAWNED (it comes back with the chunk)
 * SPAWNED  --plain: its OMM impact starts (rite impact hook)--&gt; IMPACT --explodeMeteor returned--&gt; delivered
 * SPAWNED  --ONMM variant: ONMM took the impact over--&gt; IMPACT --the impact call finished (next tick)--&gt; delivered
 * SPAWNED  --ONMM variant: ONMM declined it (water, switched off, ONMM missing)--&gt; plain impact cancelled, QUEUED (diverted)
 * SPAWNED  --sky_stone: BB impact code starts--&gt; IMPACT --site receipt saved, site built and read back--&gt; SETTLING
 * IMPACT   --site could not be finished (no column, incomplete, exception)--&gt; SITE (receipt kept)
 * SITE     --with a receipt: finish THAT site (core or certus floor only); without one: a fresh site in the ring
 *            every second while chunks tick (slower after 2 min, ring widens)--&gt; SETTLING
 * SETTLING --two world saves after the site was built, or a clean server stop--&gt; removed
 * SETTLING --after a crash: the site's chunk lost the cube--&gt; SITE (receipt kept, the same site is finished)
 * SPAWNED  --discarded outside explodeMeteor (no chunk, region refused at hit, OMM height or chunk-ticket limits)
 *            or missing for a minute while its column ticks--&gt; QUEUED (respawn, diverted; slower after 8 losses)
 * SPAWNED  --killed (command) or blown up by a meteor laser--&gt; dropped, logged (a player action)
 * </pre>
 * Infrastructure problems (AE2 blocks missing, no viable column, repeated losses) never end a delivery: it waits and
 * retries more slowly. Only the player actions above (and near_well at payout) end one without its result.
 */
public final class MeteorRiteQueue {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorRiteQueue.class);
    private static final double WARN_RADIUS = 64.0;
    private static final ResourceLocation METEOR_TYPE = new ResourceLocation("ohmymeteors", "meteor_projectile");

    /** Retry cadence for a waiting delivery (ticks). */
    private static final int RETRY_TICKS = 20;
    /** Retry cadence when the spawn itself refused (seam missing, ONMM variant switched off). */
    private static final int SPAWN_REFUSED_RETRY_TICKS = 200;
    /** A spawned meteor missing this long while its column ticks counts as lost. */
    private static final int WATCHDOG_TICKS = 1200;
    /** Respawns after infrastructure losses before giving up on the falling meteor. */
    private static final int MAX_RESPAWNS = 8;
    /** An IMPACT entry older than this was interrupted (the impact call never finished). */
    private static final int IMPACT_STALE_TICKS = 200;
    /** Counted SITE attempts before the cadence slows and the ring widens. */
    private static final int SITE_SLOW_AFTER = 120;
    private static final int SITE_SLOW_RETRY_TICKS = 1200;
    private static final int SITE_RING_STEP = 16;
    private static final int SITE_RING_EXTRA_MAX = 48;
    /** SITE attempts while the AE2 blocks are missing before the wait is logged as an error (it keeps waiting). */
    private static final int SITE_BLOCKS_MISSING_MAX = 20;
    /** Columns this close to a failed site are skipped by the next site sweep (a final pass ignores it). */
    private static final int AVOID_RADIUS = 8;
    /** Failed attempts to finish the core at a receipt's site (no cube there) before that receipt is given up. */
    private static final int SITE_CORE_TRIES = 3;
    /** World saves of the site's dimension after a site was built before its receipt is retired. */
    private static final int SETTLE_SAVES = 2;

    private static final DustColorTransitionOptions SKY_STONE_DUST =
            new DustColorTransitionOptions(new Vector3f(0.48f, 0.36f, 0.88f), new Vector3f(0.38f, 0.86f, 0.90f), 1.2f);

    @Nullable private static EntityType<?> meteorType;
    private static boolean meteorTypeResolved;

    private MeteorRiteQueue() {}

    // ---------------------------------------------------------------- entry points

    static void enqueue(ServerLevel level, double x, double y, double z, String variant, @Nullable UUID owner,
                        BlockPos centre, int ringMin, int ringMax) {
        MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
        long due = now(level.getServer()) + MeteorsCompatConfig.meteorRitesDelayTicks();
        MeteorRiteDelivery d = new MeteorRiteDelivery(UUID.randomUUID(), level.dimension(), x, y, z, variant, owner,
                centre.getX(), centre.getY(), centre.getZ(), ringMin, ringMax, MeteorRiteDelivery.State.QUEUED, due);
        data.add(d);
        Component msg = Component.translatable("buildingbridges.meteor_rites.incoming");
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) <= WARN_RADIUS * WARN_RADIUS) {
                p.displayClientMessage(msg, true);
            }
        }
        level.playSound(null, x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.WEATHER, 1.5F, 0.5F);
    }

    /** BB's sky stone impact code took a paid meteor over. Never throws. */
    public static void impactBegins(ServerLevel level, UUID deliveryId) {
        try {
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            MeteorRiteDelivery d = data.byId(deliveryId);
            if (d == null) return;
            d.state = MeteorRiteDelivery.State.IMPACT;
            d.since = now(level.getServer());
            data.setDirty();
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite: could not mark the impact", t);
        }
    }

    /**
     * The paid meteor's reward stands. A sky stone delivery with a site receipt is kept SETTLING until the world has
     * been saved after it (see tickSettling); everything else is removed. Never throws.
     */
    public static void delivered(ServerLevel level, UUID deliveryId, String how) {
        try {
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            MeteorRiteDelivery d = data.byId(deliveryId);
            if (d == null) return;
            if (d.isSkyStone() && d.hasSite) {
                data.setEntity(d, null);
                d.state = MeteorRiteDelivery.State.SETTLING;
                d.since = now(level.getServer());
                d.dueTime = d.since + RETRY_TICKS;
                d.settleSaves = 0;
                d.fromDisk = false;
                data.setDirty();
            } else {
                data.complete(d);
            }
            LOGGER.info("[BuildingBridges] meteor rite {} ({}) delivered: {}", d.id, d.variant, how);
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite: could not mark the delivery", t);
        }
    }

    /**
     * BB's sky stone impact code committed a paid meteor's site: records the site receipt (centre and the impact point
     * it was planned from) and saves the rite data to disk now, BEFORE any block of the site is written. Recreates an
     * unknown delivery from the provenance. Never throws.
     */
    public static void siteChosen(ServerLevel level, MeteorRiteProvenance prov, BlockPos centre, BlockPos impact,
                                  int size, long seed) {
        try {
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            MeteorRiteDelivery d = data.byId(prov.delivery());
            if (d == null) {
                d = new MeteorRiteDelivery(prov.delivery(), level.dimension(), centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5,
                        MeteorRiteSpawner.SKY_STONE, null, prov.centre().getX(), prov.centre().getY(), prov.centre().getZ(),
                        prov.ringMin(), prov.ringMax(), MeteorRiteDelivery.State.IMPACT, now(level.getServer()));
                data.add(d);
            }
            d.dim = level.dimension();
            d.size = size;
            d.seed = seed;
            d.setSite(centre.getX(), centre.getY(), centre.getZ(), impact.getX(), impact.getY(), impact.getZ());
            data.flushNow(level.getServer());
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] meteor rite: could not record the sky stone site receipt", t);
        }
    }

    /**
     * The rite impact hook at the head of OMM's explodeMeteor, for a paid meteor that is NOT a sky stone one (that has
     * its own path) and that Oh No, More Meteors! did not take over (ONMM cancels the method before this runs when it
     * does). Returns true when OMM's impact must be cancelled. Never throws.
     * <ul>
     *   <li>plain rite: OMM's own impact is the result. The delivery moves to IMPACT and is confirmed by
     *       {@link #paidImpactReturned} when explodeMeteor returns.</li>
     *   <li>ONMM variant rite: ONMM declined it (water at the point, variant switched off, ONMM missing), so going on
     *       would be the forbidden plain fallback. The delivery goes back to QUEUED (re-spawned diverted, away from this
     *       point), then the meteor is discarded and the impact cancelled.</li>
     * </ul>
     */
    public static boolean paidImpactHead(Entity meteor) {
        try {
            if (!(meteor.level() instanceof ServerLevel level)) return false;
            MeteorRiteProvenance prov = MeteorRiteProvenance.read(meteor);
            if (prov == null) return false;
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            MeteorRiteDelivery d = data.byId(prov.delivery());
            if (d == null) {
                if (data.recentlyDelivered(prov.delivery())) {
                    // A stray copy of a delivered meteor: no second result.
                    meteor.discard();
                    LOGGER.info("[BuildingBridges] meteor rite {}: a stray copy of a delivered meteor was removed at impact", prov.delivery());
                    return true;
                }
                return false;
            }
            if (d.isSkyStone()) return false;
            long now = now(level.getServer());
            if ("plain".equals(d.variant)) {
                data.setEntity(d, null);
                d.state = MeteorRiteDelivery.State.IMPACT;
                d.since = now;
                d.ackViaReturn = true;
                data.setDirty();
                return false;
            }
            BlockPos at = meteor.blockPosition();
            // Unhook the entity BEFORE the discard, so the leave event does not read this as a landing.
            data.setEntity(d, null);
            // A decline that keeps coming back (ONMM failing to prepare every time) is resent more slowly, never dropped.
            d.attempts++;
            boolean slow = d.attempts > MAX_RESPAWNS;
            if (d.attempts == MAX_RESPAWNS + 1) {
                LOGGER.error("[BuildingBridges] meteor rite {} ({}): Oh No, More Meteors! declined its impact {} times; it is kept and sent again every {} ticks",
                        d.id, d.variant, MAX_RESPAWNS, SITE_SLOW_RETRY_TICKS);
            }
            d.state = MeteorRiteDelivery.State.QUEUED;
            d.dueTime = now + (slow ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
            d.since = now;
            d.warned = true;
            d.loggedWait = false;
            d.hasAvoid = true;
            d.avoidX = at.getX();
            d.avoidZ = at.getZ();
            data.setDirty();
            meteor.discard();
            LOGGER.info("[BuildingBridges] meteor rite {} ({}): Oh No, More Meteors! declined the impact at {}; the plain impact is cancelled and the meteor is sent again, diverted",
                    d.id, d.variant, at.toShortString());
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite impact check failed", t);
            return false;
        }
    }

    /** OMM's explodeMeteor returned normally for a paid plain rite meteor: its impact is the result. Never throws. */
    public static void paidImpactReturned(Entity meteor) {
        try {
            if (!(meteor.level() instanceof ServerLevel level)) return;
            MeteorRiteProvenance prov = MeteorRiteProvenance.read(meteor);
            if (prov == null) return;
            MeteorRiteDelivery d = MeteorRiteDeliveryData.get(level.getServer()).byId(prov.delivery());
            if (d == null || d.state != MeteorRiteDelivery.State.IMPACT || !d.ackViaReturn) return;
            delivered(level, d.id, "landed at " + meteor.blockPosition().toShortString());
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite impact confirmation failed", t);
        }
    }

    /**
     * A paid sky stone meteor landed (its plain OMM impact was cancelled) but its site does not stand yet. The
     * delivery moves to SITE and is retried in the ring. Works from the meteor's provenance alone, so an unknown
     * delivery id (data lost) is recreated. Never throws.
     */
    public static void sitePending(ServerLevel level, MeteorRiteProvenance prov, BlockPos at, int size, long seed,
                                   @Nullable BlockPos avoid, String reason) {
        try {
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            long now = now(level.getServer());
            MeteorRiteDelivery d = data.byId(prov.delivery());
            if (d == null) {
                d = new MeteorRiteDelivery(prov.delivery(), level.dimension(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5,
                        MeteorRiteSpawner.SKY_STONE, null, prov.centre().getX(), prov.centre().getY(), prov.centre().getZ(),
                        prov.ringMin(), prov.ringMax(), MeteorRiteDelivery.State.SITE, now + RETRY_TICKS);
                data.add(d);
            }
            data.setEntity(d, null);
            d.dim = level.dimension();
            d.state = MeteorRiteDelivery.State.SITE;
            d.since = now;
            d.dueTime = now + RETRY_TICKS;
            d.size = size;
            d.seed = seed;
            if (avoid != null) {
                d.hasAvoid = true;
                d.avoidX = avoid.getX();
                d.avoidZ = avoid.getZ();
            }
            data.setDirty();
            LOGGER.warn("[BuildingBridges] meteor rite {} (sky_stone): site not built yet ({}); retrying in the ring {}-{} around {} {} {}",
                    d.id, reason, d.ringMin, d.ringMax, d.centreX, d.centreY, d.centreZ);
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] meteor rite: could not keep the pending sky stone site; it is lost", t);
        }
    }

    /** The impact hook itself threw for a paid sky stone meteor (the mixin already cancelled OMM). Never throws. */
    public static void hookFailed(Entity meteor) {
        try {
            if (!(meteor.level() instanceof ServerLevel level)) return;
            MeteorRiteProvenance prov = MeteorRiteProvenance.read(meteor);
            if (prov == null) return;
            int size = prov.size() > 0 ? prov.size() : MeteorRiteLanding.tunedSize(MeteorRiteSpawner.SKY_STONE);
            sitePending(level, prov, meteor.blockPosition(), size, MeteorsAe2Marker.seed(meteor), null, "the impact hook threw");
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] meteor rite: could not keep the pending sky stone site after a hook failure", t);
        }
    }

    // ---------------------------------------------------------------- tick

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        MeteorRiteDeliveryData data;
        try {
            data = MeteorRiteDeliveryData.get(server);
        } catch (Throwable t) {
            return;
        }
        if (data.isEmpty()) return;
        // Master off: keep pending deliveries untouched until it is turned back on.
        if (!MeteorsCompatConfig.isEnabled()) return;
        long now = now(server);
        // A copy: spawning and completing change the map.
        List<MeteorRiteDelivery> list = new ArrayList<>(data.all());
        for (MeteorRiteDelivery d : list) {
            try {
                if (d.fromDisk && !d.resumed) {
                    // The game time restored from disk can be older than the times saved with the receipt.
                    d.resumed = true;
                    if (d.state != MeteorRiteDelivery.State.QUEUED && d.dueTime > now + RETRY_TICKS) {
                        d.dueTime = now + RETRY_TICKS;
                    }
                }
                ServerLevel level = server.getLevel(d.dim);
                if (level == null) {
                    if (!d.loggedWait) {
                        d.loggedWait = true;
                        LOGGER.warn("[BuildingBridges] meteor rite {} waits: level {} is not loaded", d.id, d.dim.location());
                    }
                    continue;
                }
                switch (d.state) {
                    case QUEUED -> tickQueued(level, data, d, now);
                    case SPAWNED -> tickSpawned(level, data, d, now);
                    case IMPACT -> tickImpact(level, data, d, now);
                    case SITE -> tickSite(level, data, d, now);
                    case SETTLING -> tickSettling(level, data, d, now);
                }
            } catch (Throwable t) {
                LOGGER.error("[BuildingBridges] meteor rite {} tick failed; it stays pending", d.id, t);
                d.dueTime = now + SPAWN_REFUSED_RETRY_TICKS;
            }
        }
    }

    private static void tickQueued(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        if (now < d.dueTime) {
            if (now % 4 == 0) telegraph(level, d, now);
            if (!d.warned && now >= d.dueTime - 20) {
                d.warned = true;
                level.playSound(null, d.x, d.y, d.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.get(), SoundSource.WEATHER, 1.5F, 0.5F);
            }
            return;
        }
        int size = MeteorRiteLanding.tunedSize(d.variant);
        BlockPos star = BlockPos.containing(d.x, d.y, d.z);
        // A point an impact was declined at (ONMM refused it) is kept out of the first sweep; a final sweep allows it.
        java.util.function.Predicate<BlockPos> away = null;
        if (d.hasAvoid) {
            long r2 = (long) AVOID_RADIUS * AVOID_RADIUS;
            int ax = d.avoidX;
            int az = d.avoidZ;
            away = c -> {
                long dx = c.getX() - ax;
                long dz = c.getZ() - az;
                return dx * dx + dz * dz > r2;
            };
        }
        BlockPos top = MeteorRiteLanding.test(level, star, d.variant, size, away);
        boolean diverted = false;
        BlockPos ring = new BlockPos(d.centreX, d.centreY, d.centreZ);
        if (top == null) {
            top = MeteorRiteLanding.pick(level, ring, d.ringMin, d.ringMax, d.variant, size, level.getRandom(), away);
            if (top == null && away != null) {
                top = MeteorRiteLanding.pick(level, ring, d.ringMin, d.ringMax, d.variant, size, level.getRandom(), null);
            }
            diverted = top != null;
        }
        if (top == null) {
            if (!d.loggedWait) {
                d.loggedWait = true;
                LOGGER.info("[BuildingBridges] meteor rite {} ({}) waits: no ticking, allowed landing column in the ring {}-{} around {} {} {} yet",
                        d.id, d.variant, d.ringMin, d.ringMax, d.centreX, d.centreY, d.centreZ);
            }
            d.dueTime = now + RETRY_TICKS;
            return;
        }
        MeteorRiteProvenance prov = MeteorRiteProvenance.of(d, size);
        Entity m = MeteorRiteSpawner.spawn(level, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, d.variant, prov);
        if (m == null) {
            d.dueTime = now + SPAWN_REFUSED_RETRY_TICKS;
            return;
        }
        if (diverted) {
            LOGGER.info("[BuildingBridges] meteor rite {} ({}) diverted from {} {} {} to {} {} {}",
                    d.id, d.variant, star.getX(), star.getY(), star.getZ(), top.getX(), top.getY(), top.getZ());
        }
        d.x = top.getX() + 0.5;
        d.y = top.getY();
        d.z = top.getZ() + 0.5;
        d.state = MeteorRiteDelivery.State.SPAWNED;
        d.since = now;
        d.size = size;
        d.seed = MeteorsAe2Marker.seed(m);
        d.loggedWait = false;
        d.missingTicks = 0;
        d.hasAvoid = false;
        data.setEntity(d, m.getUUID());
    }

    /** Watchdog: a spawned meteor that is gone without a leave event we saw (for example a crash before a save). */
    private static void tickSpawned(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        if (now % RETRY_TICKS != 0) return;
        if (d.entity != null && level.getEntity(d.entity) != null) {
            d.missingTicks = 0;
            return;
        }
        if (!level.isPositionEntityTicking(BlockPos.containing(d.x, d.y, d.z))) {
            // The meteor may be saved in an unloaded chunk; it comes back with it.
            d.missingTicks = 0;
            return;
        }
        d.missingTicks += RETRY_TICKS;
        if (d.missingTicks >= WATCHDOG_TICKS) {
            lost(level, data, d, now, "the meteor entity is missing while its column ticks");
        }
    }

    /**
     * IMPACT after the impact call. Sky stone: an impact that never finished (the server stopped in the middle, or the
     * call died) goes to SITE, keeping its receipt. Plain and ONMM variants: the impact call is synchronous, so on the
     * next tick it has returned; an exception thrown out of it would have crashed the server tick instead (the saved
     * state then still holds this delivery). A plain one whose RETURN confirmation never came failed part way and is
     * sent again. An ONMM variant gets no result signal from ONMM, so a finished takeover counts as its result.
     */
    private static void tickImpact(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        if (d.isSkyStone()) {
            if (!d.fromDisk && now - d.since < IMPACT_STALE_TICKS) return;
            int size = d.size > 0 ? d.size : MeteorRiteLanding.tunedSize(d.variant);
            sitePending(level, MeteorRiteProvenance.of(d, size), BlockPos.containing(d.x, d.y, d.z), size, d.seed, null,
                    "the impact did not finish");
            return;
        }
        if (!d.fromDisk && now <= d.since) return;
        if (d.ackViaReturn && !d.fromDisk) {
            d.ackViaReturn = false;
            lost(level, data, d, now, "the plain impact did not finish");
            return;
        }
        if (d.awaitCrater && !d.fromDisk) {
            // ONMM posts CraterBuiltEvent (MeteorRiteOnmmAck) inside the impact call; none came, so its crater failed.
            d.awaitCrater = false;
            lost(level, data, d, now, "ONMM reported no finished crater");
            return;
        }
        delivered(level, d.id, d.fromDisk ? "impact recorded before the restart" : "the impact finished");
    }

    /**
     * SETTLING: a built sky stone site keeps its receipt until two saves of its dimension have passed (counted by
     * onLevelSave), so the site's chunk is on disk before the receipt is gone. After a restart (fromDisk) the entry is
     * checked against the loaded site instead: cube and floor there retire it; a cube lost with the crash sends it back
     * to SITE, where that same site is finished.
     */
    private static void tickSettling(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        if (!d.hasSite) {
            data.complete(d);
            return;
        }
        if (!d.fromDisk) {
            if (d.settleSaves >= SETTLE_SAVES) data.complete(d);
            return;
        }
        if (now < d.dueTime) return;
        d.dueTime = now + RETRY_TICKS;
        BlockPos site = new BlockPos(d.siteX, d.siteY, d.siteZ);
        if (!com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer.siteLoaded(level, site)) return;
        if (com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer.cubeStandsAt(level, site)
                && com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer.certusStandsAt(level, site)) {
            data.complete(d);
            return;
        }
        d.state = MeteorRiteDelivery.State.SITE;
        d.since = now;
        d.dueTime = now;
        d.attempts = 0;
        data.setDirty();
        LOGGER.warn("[BuildingBridges] meteor rite {} (sky_stone): the site at {} lost its cube or floor before the last save; finishing it at the same spot",
                d.id, site.toShortString());
    }

    private static void tickSite(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        if (now < d.dueTime) return;
        int size = d.size > 0 ? d.size : MeteorRiteLanding.tunedSize(d.variant);
        if (d.hasSite) {
            tickSiteReceipt(level, data, d, now, size);
            return;
        }
        BlockPos centre = new BlockPos(d.centreX, d.centreY, d.centreZ);
        BlockPos at = BlockPos.containing(d.x, d.y, d.z);
        if (!level.isPositionEntityTicking(centre) && !level.isPositionEntityTicking(at)) {
            // Nobody is near: do not count the attempt, look again later.
            d.dueTime = now + RETRY_TICKS;
            return;
        }
        if (!com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer.paidSiteBlocksReady()) {
            blocksMissing(data, d, now);
            return;
        }
        int extra = d.attempts >= SITE_SLOW_AFTER
                ? Math.min(SITE_RING_EXTRA_MAX, SITE_RING_STEP * (d.attempts / SITE_SLOW_AFTER)) : 0;
        BlockPos avoid = d.hasAvoid ? new BlockPos(d.avoidX, 0, d.avoidZ) : null;
        MeteorsAe2Impact.PaidPick pick = MeteorsAe2Impact.pickPaidSiteInRing(level, centre, d.ringMin,
                d.ringMax + extra, size, d.seed, avoid, AVOID_RADIUS);
        if (pick == null && avoid != null) {
            // Final pass: a column that failed before is allowed again (its cause may be gone, and it may be the only one).
            pick = MeteorsAe2Impact.pickPaidSiteInRing(level, centre, d.ringMin, d.ringMax + extra, size, d.seed, null, 0);
            if (pick != null) {
                d.hasAvoid = false;
            }
        }
        if (pick == null) {
            d.attempts++;
            d.dueTime = now + (d.attempts >= SITE_SLOW_AFTER ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
            data.setDirty();
            if (d.attempts == SITE_SLOW_AFTER) {
                LOGGER.error("[BuildingBridges] meteor rite {} (sky_stone): no viable site column in the ring after {} tries; widening the ring and retrying slower",
                        d.id, SITE_SLOW_AFTER);
            }
            return;
        }
        // The receipt goes to disk before the first block of the site is written.
        BlockPos site = pick.plan().settings().centre();
        d.setSite(site.getX(), site.getY(), site.getZ(), pick.impact().getX(), pick.impact().getY(), pick.impact().getZ());
        d.x = site.getX() + 0.5;
        d.y = site.getY();
        d.z = site.getZ() + 0.5;
        data.flushNow(level.getServer());
        MeteorsAe2Impact.PaidSite result = MeteorsAe2Impact.placePaidPick(level, pick, size, d.seed);
        siteResult(level, data, d, now, result);
    }

    /** SITE with a receipt: finish that exact site (only what is missing there), never a second one while it has a cube. */
    private static void tickSiteReceipt(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now, int size) {
        BlockPos site = new BlockPos(d.siteX, d.siteY, d.siteZ);
        BlockPos impact = new BlockPos(d.siteImpactX, d.siteImpactY, d.siteImpactZ);
        MeteorsAe2Impact.PaidSite result = MeteorsAe2Impact.reconcilePaidSite(level, site, impact, size, d.seed);
        siteResult(level, data, d, now, result);
    }

    private static void siteResult(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now,
                                   MeteorsAe2Impact.PaidSite result) {
        BlockPos site = result.centre();
        switch (result.outcome()) {
            case BUILT -> delivered(level, d.id, "site finished at " + site.toShortString());
            case UNLOADED -> d.dueTime = now + RETRY_TICKS; // not counted: nothing was looked at
            case BLOCKS_MISSING -> blocksMissing(data, d, now);
            case CERTUS_MISSING -> {
                // The cube stands: only the floor is retried, never another cube.
                d.attempts++;
                d.dueTime = now + (d.attempts >= SITE_SLOW_AFTER ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
                data.setDirty();
                if (d.attempts == 1 || d.attempts == SITE_SLOW_AFTER) {
                    LOGGER.warn("[BuildingBridges] meteor rite {} (sky_stone): the cube at {} stands but its certus floor could not be placed yet; retrying the floor only",
                            d.id, site.toShortString());
                }
            }
            case INCOMPLETE -> {
                d.attempts++;
                d.siteFailures++;
                d.dueTime = now + (d.attempts >= SITE_SLOW_AFTER ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
                if (d.siteFailures >= SITE_CORE_TRIES) {
                    // No cube stands there, so a fresh site elsewhere cannot be a second cube. The failed column is kept
                    // out of the next sweep only until a sweep finds nothing else.
                    d.clearSite();
                    d.hasAvoid = true;
                    d.avoidX = site.getX();
                    d.avoidZ = site.getZ();
                    LOGGER.warn("[BuildingBridges] meteor rite {} (sky_stone): the core at {} could not be finished after {} tries (no cube there); choosing another site",
                            d.id, site.toShortString(), SITE_CORE_TRIES);
                }
                data.setDirty();
            }
            case NO_COLUMN -> {
                d.attempts++;
                d.dueTime = now + (d.attempts >= SITE_SLOW_AFTER ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
                data.setDirty();
            }
        }
    }

    /** AE2's site blocks are not registered: keep waiting, slowly. Never ends the delivery. */
    private static void blocksMissing(MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now) {
        d.attempts++;
        d.dueTime = now + SITE_SLOW_RETRY_TICKS;
        data.setDirty();
        if (d.attempts == SITE_BLOCKS_MISSING_MAX) {
            LOGGER.error("[BuildingBridges] meteor rite {} (sky_stone) waits: the AE2 site blocks are missing (AE2 removed?); it is kept and retried every {} ticks",
                    d.id, SITE_SLOW_RETRY_TICKS);
        }
    }

    /** An infrastructure loss: respawn (diverted if needed); after MAX_RESPAWNS losses more slowly, never dropped. */
    private static void lost(ServerLevel level, MeteorRiteDeliveryData data, MeteorRiteDelivery d, long now, String why) {
        d.attempts++;
        data.setEntity(d, null);
        boolean slow = d.attempts > MAX_RESPAWNS;
        if (slow) {
            if (d.isSkyStone()) {
                int size = d.size > 0 ? d.size : MeteorRiteLanding.tunedSize(d.variant);
                d.attempts = 0;
                sitePending(level, MeteorRiteProvenance.of(d, size), BlockPos.containing(d.x, d.y, d.z), size, d.seed, null,
                        "the meteor was lost " + MAX_RESPAWNS + " times (" + why + "); building the site without a meteor");
                return;
            }
            if (d.attempts == MAX_RESPAWNS + 1) {
                LOGGER.error("[BuildingBridges] meteor rite {} ({}): the meteor was lost {} times (last: {}); it is kept and sent again every {} ticks",
                        d.id, d.variant, MAX_RESPAWNS, why, SITE_SLOW_RETRY_TICKS);
            }
        }
        d.state = MeteorRiteDelivery.State.QUEUED;
        d.dueTime = now + (slow ? SITE_SLOW_RETRY_TICKS : RETRY_TICKS);
        d.since = now;
        d.warned = true; // no second warning sound for a respawn
        d.loggedWait = false;
        data.setDirty();
        LOGGER.info("[BuildingBridges] meteor rite {} ({}): the meteor was lost ({}); respawning", d.id, d.variant, why);
    }

    // ---------------------------------------------------------------- entity events

    /**
     * A meteor with rite provenance joins. Adopts it when its delivery is waiting for one (a meteor that came back
     * after the watchdog gave it up), follows a dimension change, and removes a stray second copy so a delivery
     * never pays twice. Reads only BB's own data.
     */
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        try {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            Entity e = event.getEntity();
            if (!isMeteor(e)) return;
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            if (data.idle()) return;
            if (!MeteorRiteProvenance.isPaid(e)) return;
            MeteorRiteProvenance prov = MeteorRiteProvenance.read(e);
            if (prov == null) return;
            MeteorRiteDelivery d = data.byId(prov.delivery());
            if (d == null) {
                if (data.recentlyDelivered(prov.delivery())) {
                    event.setCanceled(true);
                    LOGGER.info("[BuildingBridges] meteor rite {}: removed a stray copy of an already delivered meteor", prov.delivery());
                }
                return;
            }
            if (e.getUUID().equals(d.entity)) {
                if (d.dim != level.dimension()) {
                    d.dim = level.dimension();
                    data.setDirty();
                }
                return;
            }
            if (d.state == MeteorRiteDelivery.State.QUEUED) {
                d.state = MeteorRiteDelivery.State.SPAWNED;
                d.since = now(level.getServer());
                d.dim = level.dimension();
                d.missingTicks = 0;
                data.setEntity(d, e.getUUID());
                return;
            }
            event.setCanceled(true);
            LOGGER.info("[BuildingBridges] meteor rite {}: removed a stray second meteor for the same delivery", d.id);
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite join check failed", t);
        }
    }

    /** A tracked rite meteor leaves its level: decide between landed, unloaded, player action and loss. */
    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        try {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            Entity e = event.getEntity();
            if (!isMeteor(e)) return;
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            if (data.isEmpty()) return;
            MeteorRiteDelivery d = data.byEntity(e.getUUID());
            if (d == null) return;
            Entity.RemovalReason reason = e.getRemovalReason();
            if (reason == null || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                    || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER || reason == Entity.RemovalReason.CHANGED_DIMENSION) {
                return; // saved with its chunk, or moved: it comes back
            }
            if (d.state == MeteorRiteDelivery.State.IMPACT) {
                return; // an impact hook owns it and reports the outcome itself
            }
            long now = now(level.getServer());
            BlockPos at = e.blockPosition();
            if (reason == Entity.RemovalReason.KILLED) {
                LOGGER.info("[BuildingBridges] meteor rite {} ({}) dropped: the meteor was killed at {} (player or command)",
                        d.id, d.variant, at.toShortString());
                data.complete(d);
                return;
            }
            Cause cause = cause();
            if (cause == Cause.LANDED) {
                if (d.isSkyStone()) {
                    // BB's impact hook did not see it (mixin missing?). OMM's own impact ran; still build the site.
                    int size = d.size > 0 ? d.size : MeteorRiteLanding.tunedSize(d.variant);
                    sitePending(level, MeteorRiteProvenance.of(d, size), at, size, d.seed, null,
                            "the meteor landed without BB's impact hook");
                } else {
                    // ONMM took the impact over (it discards first, then builds). Not counted as delivered here: the
                    // impact call has to finish first (tickImpact, next tick).
                    data.setEntity(d, null);
                    d.state = MeteorRiteDelivery.State.IMPACT;
                    d.since = now;
                    d.ackViaReturn = false;
                    d.awaitCrater = MeteorRiteOnmmAck.LIVE;
                    data.setDirty();
                }
                return;
            }
            if (cause == Cause.DESTROYED) {
                LOGGER.info("[BuildingBridges] meteor rite {} ({}) dropped: the meteor was destroyed in the air at {} (meteor laser)",
                        d.id, d.variant, at.toShortString());
                data.complete(d);
                return;
            }
            lost(level, data, d, now, "discarded at " + at.toShortString() + " before it could land");
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite leave check failed", t);
        }
    }

    /** Counts world saves for SETTLING receipts of this dimension (see tickSettling). */
    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        try {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(level.getServer());
            if (data.isEmpty()) return;
            for (MeteorRiteDelivery d : data.all()) {
                if (d.state == MeteorRiteDelivery.State.SETTLING && !d.fromDisk && d.dim == level.dimension()) {
                    d.settleSaves++;
                }
            }
        } catch (Throwable t) {
            LOGGER.debug("[BuildingBridges] meteor rite save count failed", t);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Pending deliveries are saved with the world. A clean stop saves and flushes every chunk right after this, so
        // the SETTLING receipts of this session are retired now (a player who mined the cube meanwhile cannot get it
        // back by a restart).
        try {
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(event.getServer());
            for (MeteorRiteDelivery d : new ArrayList<>(data.all())) {
                if (d.state == MeteorRiteDelivery.State.SETTLING && !d.fromDisk) data.complete(d);
            }
        } catch (Throwable t) {
            LOGGER.debug("[BuildingBridges] meteor rite stop cleanup failed", t);
        }
    }

    private enum Cause { LANDED, DESTROYED, OTHER }

    /**
     * Why a rite meteor is being discarded, from the call stack: inside OMM's explodeMeteor() it landed (OMM, ONMM
     * and BB impacts all run there); inside detonateSimple/detonateScatter without explodeMeteor a meteor laser shot
     * it. Oh My Meteors method names are not remapped, so they are stable. Runs only for tracked rite meteors.
     */
    private static Cause cause() {
        return StackWalker.getInstance().walk(frames -> {
            boolean detonate = false;
            var it = frames.limit(96).iterator();
            while (it.hasNext()) {
                String name = it.next().getMethodName();
                if ("explodeMeteor".equals(name)) return Cause.LANDED;
                if (name.startsWith("detonate")) detonate = true;
            }
            return detonate ? Cause.DESTROYED : Cause.OTHER;
        });
    }

    // ---------------------------------------------------------------- helpers

    private static boolean isMeteor(Entity e) {
        if (!meteorTypeResolved) {
            meteorTypeResolved = true;
            meteorType = ForgeRegistries.ENTITY_TYPES.containsKey(METEOR_TYPE) ? ForgeRegistries.ENTITY_TYPES.getValue(METEOR_TYPE) : null;
        }
        return meteorType != null && e.getType() == meteorType;
    }

    /** Overworld game time: saved with the world, unlike the server tick counter. */
    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** A ring of radius 2.5 plus a rising column, in the variant's colours. */
    private static void telegraph(ServerLevel level, MeteorRiteDelivery p, long now) {
        ParticleOptions a;
        ParticleOptions b;
        switch (p.variant) {
            case "cindrite" -> { a = ParticleTypes.LAVA; b = ParticleTypes.FLAME; }
            case "rimerite" -> { a = ParticleTypes.SNOWFLAKE; b = ParticleTypes.SNOWFLAKE; }
            case "veyrite" -> { a = ParticleTypes.END_ROD; b = ParticleTypes.END_ROD; }
            case MeteorRiteSpawner.SKY_STONE -> { a = ParticleTypes.END_ROD; b = SKY_STONE_DUST; }
            default -> { a = ParticleTypes.FLAME; b = ParticleTypes.LARGE_SMOKE; }
        }
        for (int i = 0; i < 12; i++) {
            double ang = Math.PI * 2.0 * i / 12.0;
            level.sendParticles(a, p.x + Math.cos(ang) * 2.5, p.y + 0.2, p.z + Math.sin(ang) * 2.5, 1, 0, 0.02, 0, 0.0);
        }
        double rise = (now % 20) * 0.15;
        level.sendParticles(b, p.x, p.y + 0.3 + rise, p.z, 3, 0.15, 0.1, 0.15, 0.01);
    }
}
