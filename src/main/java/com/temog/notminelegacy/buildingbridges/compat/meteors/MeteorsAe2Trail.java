package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Violet and ice-blue particle wake for falling AE2 variant meteors (server-sent vanilla particles only).
 *
 * The set of live tagged meteors is kept from join and leave events, so the per-tick work never scans entities.
 * The set is only touched on the server thread. Particles are sent per player, only to players within range, and
 * never forced, so the player's own particle setting is respected. A hard per-level-tick budget drops the extras
 * during a shower. Nothing here loads chunks or touches OMM classes; the tag is read through the marker class.
 *
 * Honest limit: this cannot change OMM's model, flames or sky glow. It is an accent on top of OMM's own trail.
 * It is the fallback look only: when Oh No, More Meteors! is loaded and accepted our look (MeteorsSkyStoneLook),
 * the accent stays off and ONMM draws the trail. MeteorsAe2ImpactFx still runs either way.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsAe2Trail {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2Trail.class);

    /** Players further than this from the meteor get no trail particles. */
    private static final double RANGE_SQ = 128.0 * 128.0;
    /** Most trail particle deliveries per level tick, counted per recipient (one particle sent to 3 players costs 3). */
    private static final int BUDGET_PER_TICK = 200;

    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.48f, 0.36f, 0.88f), 1.25f);
    private static final DustParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.38f, 0.86f, 0.90f), 1.0f);

    private static final ResourceLocation SKY_STONE = new ResourceLocation("ae2", "sky_stone_block");

    /** Live tagged meteors. Identity based, server thread only. */
    private static final Set<Entity> TRACKED = Collections.newSetFromMap(new IdentityHashMap<>());

    private static boolean skyStoneResolved;
    private static ParticleOptions skyStoneParticle;
    private static boolean loggedFailure;

    private MeteorsAe2Trail() {}

    private static boolean trailActive() {
        // The accent is only the fallback look: off while Oh No, More Meteors! shows the real Sky Stone look.
        return MeteorsCompatModule.isActive() && MeteorsCompatConfig.ae2VariantEnabled()
                && MeteorsCompatConfig.ae2VariantTrailEnabled() && !MeteorsSkyStoneLook.foreignLive();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            if (event.getLevel().isClientSide()) {
                return;
            }
            Entity entity = event.getEntity();
            if (!MeteorsAe2Marker.isOmmMeteor(entity)) {
                return;
            }
            if (!MeteorsAe2Marker.isVariant(entity) || !trailActive()) {
                return;
            }
            TRACKED.add(entity);
            MeteorsStatus.ae2TrailTracked = TRACKED.size();
        } catch (RuntimeException | LinkageError ex) {
            warnOnce(ex);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        try {
            if (event.getLevel().isClientSide() || TRACKED.isEmpty()) {
                return;
            }
            if (TRACKED.remove(event.getEntity())) {
                MeteorsStatus.ae2TrailTracked = TRACKED.size();
            }
        } catch (RuntimeException | LinkageError ex) {
            warnOnce(ex);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TRACKED.clear();
        MeteorsStatus.ae2TrailTracked = 0;
        MeteorsAe2ImpactFx.clear();
        skyStoneResolved = false;
        skyStoneParticle = null;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        try {
            MeteorsAe2ImpactFx.tick(level);
            if (TRACKED.isEmpty()) {
                return;
            }
            boolean active = trailActive();
            int interval = Math.max(1, MeteorsCompatConfig.ae2VariantTrailIntervalTicks());
            long time = level.getGameTime();
            boolean emitNow = active && time % interval == 0;
            int budget = BUDGET_PER_TICK;
            Iterator<Entity> it = TRACKED.iterator();
            while (it.hasNext()) {
                Entity meteor = it.next();
                if (meteor.isRemoved() || !active) {
                    it.remove();
                    continue;
                }
                if (!emitNow || meteor.level() != level || budget <= 0) {
                    continue;
                }
                budget -= emit(level, meteor, interval, time, budget);
            }
            MeteorsStatus.ae2TrailTracked = TRACKED.size();
        } catch (RuntimeException | LinkageError ex) {
            warnOnce(ex);
        }
    }

    /** Sends one emission for one meteor; returns how many particle deliveries (particles times recipients) it spent. */
    private static int emit(ServerLevel level, Entity meteor, int interval, long time, int budget) {
        List<ServerPlayer> near = nearPlayers(level, meteor.position());
        if (near.isEmpty()) {
            return 0;
        }
        // The budget counts deliveries, so each particle costs one unit per recipient. Plan with the per-player share.
        int recipients = near.size();
        budget = budget / recipients;
        if (budget <= 0) {
            return 0;
        }
        Vec3 motion = meteor.getDeltaMovement();
        Vec3 dir = motion.lengthSqr() < 1.0E-4 ? new Vec3(0, -1, 0) : motion.normalize();
        Vec3 back = dir.scale(-1.0);
        // Sideways direction for the two shoulders. Falls back to the X axis when the flight is vertical.
        Vec3 side = dir.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();

        // Spread emission positions along the segment the meteor just flew, so a fast meteor does not leave gaps.
        double along = level.getRandom().nextDouble() * Math.min(motion.length(), 6.0);
        Vec3 base = meteor.position().add(0, meteor.getBbHeight() * 0.5, 0).add(back.scale(along));
        Vec3 violetPos = base.add(back.scale(1.0)).add(side.scale(0.6));
        Vec3 bluePos = base.add(back.scale(2.0)).add(side.scale(-0.6));
        Vec3 midPos = base.add(back.scale(1.5));
        Vec3 rearPos = base.add(back.scale(0.5));

        int perColour = Math.min(3 * interval, Math.max(0, budget / 2));
        int spent = 0;
        if (perColour > 0) {
            send(level, near, VIOLET, violetPos, perColour, 0.18, 0.0);
            send(level, near, BLUE, bluePos, perColour, 0.12, 0.0);
            spent += perColour * 2;
        }
        // Extras about every fourth tick: white pinpricks and a few sky stone fragments.
        long index = time / interval;
        long every = Math.max(1, Math.round(4.0 / interval));
        if (index % every == 0 && budget - spent >= 4) {
            send(level, near, ParticleTypes.END_ROD, midPos, 2, 0.12, 0.01);
            spent += 2;
            ParticleOptions stone = skyStoneParticle();
            if (stone != null) {
                send(level, near, stone, rearPos, 2, 0.25, 0.02);
                spent += 2;
            }
        }
        return spent * recipients;
    }

    private static List<ServerPlayer> nearPlayers(ServerLevel level, Vec3 at) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) <= RANGE_SQ) {
                out.add(p);
            }
        }
        return out;
    }

    private static void send(ServerLevel level, List<ServerPlayer> players, ParticleOptions particle, Vec3 pos,
                             int count, double spread, double speed) {
        for (ServerPlayer p : players) {
            level.sendParticles(p, particle, false, pos.x, pos.y, pos.z, count, spread, spread, spread, speed);
        }
    }

    /** Cached particle for the AE2 sky stone block; null when the block is not registered. */
    private static ParticleOptions skyStoneParticle() {
        if (!skyStoneResolved) {
            skyStoneResolved = true;
            try {
                if (ForgeRegistries.BLOCKS.containsKey(SKY_STONE)) {
                    Block block = ForgeRegistries.BLOCKS.getValue(SKY_STONE);
                    if (block != null) {
                        skyStoneParticle = new BlockParticleOption(ParticleTypes.BLOCK, block.defaultBlockState());
                    }
                }
            } catch (RuntimeException ex) {
                skyStoneParticle = null;
            }
        }
        return skyStoneParticle;
    }

    private static void warnOnce(Throwable ex) {
        if (!loggedFailure) {
            loggedFailure = true;
            LOGGER.warn("[BuildingBridges] AE2 meteor trail failed once and will stay quiet about it: {}", ex.toString());
        }
    }
}
