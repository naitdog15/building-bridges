package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsOmmReflection;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteProvenance;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * The one decision shared by the three layers (join veto, in-flight sweep, impact backstop): does this meteor land in
 * a Sky Ward, and if so turn it into a tribute chest job. Remnant Stars owns the ward; this only asks it.
 * Exempt: paid BB rite meteors (they would be retried forever) and anything that lands outside every ward.
 * Server thread only. Never throws into the caller.
 */
public final class MeteorWardPolicy {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");

    private static final String KITTY_CLAIM = "ohnomoremeteors:komit_kitty";
    private static final int DEFAULT_SIZE = 5;
    private static boolean warned;

    private MeteorWardPolicy() {}

    /**
     * Predicts the landing of a meteor from its position and velocity over loaded chunks only, and answers whether it
     * would land in a ward. When it does the meteor is turned into a chest job and true is returned: the caller then
     * cancels the join or discards the entity.
     */
    public static boolean vetoIfWarded(ServerLevel level, Entity meteor) {
        try {
            if (!MeteorWardGate.active() || !eligible(meteor)) {
                return false;
            }
            Vec3 p = meteor.position();
            Vec3 v = meteor.getDeltaMovement();
            int[] land = MeteorWardPredictor.predict(p.x, p.y, p.z, v.x, v.y, v.z, level.getMinBuildHeight(),
                    (x, z) -> surface(level, x, z));
            if (land == null) {
                return false;
            }
            BlockPos landing = new BlockPos(land[0], land[1], land[2]);
            int size = sizeOf(meteor);
            if (!wardedWithMargin(level, landing, size)) {
                return false;
            }
            blocked(level, meteor, landing, size);
            return true;
        } catch (Throwable t) {
            warn(t);
            return false;
        }
    }

    /**
     * Impact backstop: the meteor is about to explode where it is. True when it lands in a ward; the caller cancels
     * the impact. The entity is discarded here and the OMM "exploded" flag set.
     */
    public static boolean backstop(Entity meteor) {
        try {
            if (!(meteor.level() instanceof ServerLevel level) || !MeteorWardGate.active() || !eligible(meteor)) {
                return false;
            }
            BlockPos landing = meteor.blockPosition();
            int size = sizeOf(meteor);
            if (!wardedWithMargin(level, landing, size)) {
                return false;
            }
            blocked(level, meteor, landing, size);
            MeteorsOmmReflection.markExploded(meteor);
            meteor.discard();
            return true;
        } catch (Throwable t) {
            warn(t);
            return false;
        }
    }

    /** An Oh My Meteors meteor that is not a paid BB rite meteor (those are exempt from the ward). */
    private static boolean eligible(Entity meteor) {
        return meteor != null && !meteor.level().isClientSide() && MeteorsAe2Marker.isOmmMeteor(meteor)
                && !MeteorRiteProvenance.isPaid(meteor);
    }

    private static int sizeOf(Entity meteor) {
        int s = MeteorsOmmReflection.getSize(meteor);
        return s > 0 ? s : DEFAULT_SIZE;
    }

    /** The landing point, or any of four points one blast margin away on the axes, is inside a ward. */
    private static boolean wardedWithMargin(ServerLevel level, BlockPos landing, int size) {
        if (SkyWardBridge.isWarded(level, landing)) {
            return true;
        }
        int m = Math.max(4, size);
        return SkyWardBridge.isWarded(level, landing.offset(m, 0, 0)) || SkyWardBridge.isWarded(level, landing.offset(-m, 0, 0))
                || SkyWardBridge.isWarded(level, landing.offset(0, 0, m)) || SkyWardBridge.isWarded(level, landing.offset(0, 0, -m));
    }

    /** Surface height of a column, UNLOADED when its chunk is not loaded. Never loads a chunk. */
    private static int surface(ServerLevel level, int x, int z) {
        ChunkAccess chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) {
            return MeteorWardPredictor.UNLOADED;
        }
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
    }

    // ------------------------------------------------------------------ the blocked meteor

    /** Reports to Remnant Stars and queues the chest. Kitty showers and scatter children get the veto only. */
    private static void blocked(ServerLevel level, Entity meteor, BlockPos landing, int size) {
        String claim = meteor.getPersistentData().getString("omm_variant");
        if (KITTY_CLAIM.equals(claim) || MeteorsOmmReflection.isScatter(meteor)) {
            return;
        }
        String particle = MeteorWardParticles.pick(claim);
        String variantId = claim.isEmpty() ? "ohmymeteors:plain" : claim;
        if (!SkyWardBridge.reportBlocked(level, landing, variantId, particle)) {
            return;
        }
        List<ItemStack> full = MeteorWardYield.compute(level, meteor, claim, size);
        List<ItemStack> chest = MeteorWardYield.scaleAll(full, MeteorsCompatConfig.meteorWardChestYieldPercent());
        queue(level, landing, particle, chest);
    }

    /** Adds the job to the saved store and tries it at once; it stays stored while the chunk is unloaded. */
    static void queue(ServerLevel level, BlockPos landing, String particle, List<ItemStack> stacks) {
        MeteorWardData data = MeteorWardData.get(level.getServer());
        MeteorWardData.Job job = new MeteorWardData.Job();
        job.dim = level.dimension().location().toString();
        job.x = landing.getX();
        job.z = landing.getZ();
        job.particle = particle;
        job.created = level.getGameTime();
        for (ItemStack s : stacks) {
            job.stacks.add(s.copy());
        }
        if (MeteorWardChests.tryComplete(level, data, job)) {
            return;
        }
        data.addJob(job);
    }

    private static void warn(Throwable t) {
        if (!warned) {
            warned = true;
            LOGGER.warn("[BuildingBridges] Sky Ward: meteor check failed; the meteor is left alone", t);
        }
    }
}
