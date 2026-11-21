package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsEndGuard;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsOmmReflection;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.UUID;

/**
 * The two functions Remnant Stars calls for the "buildingbridges:meteor" ritual event: {@link #check} (may the
 * rite run here?) and {@link #onPayout} (the star was caught or faded: queue the meteor). Server thread only.
 * Neither ever throws.
 */
public final class MeteorRiteEvents {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorRiteEvents.class);
    private static final String K = "buildingbridges.meteor_rites.";

    private static boolean warnedColumnFailure;

    private MeteorRiteEvents() {}

    /** Returns null when the rite may go ahead, or a BB lang key explaining the refusal. */
    public static String check(ServerLevel level, CompoundTag ctx) {
        boolean column = false;
        try {
            BlockPos pos = BlockPos.containing(ctx.getDouble("x"), ctx.getDouble("y"), ctx.getDouble("z"));
            String stage = ctx.getString("stage");
            if ("column".equals(stage)) {
                column = true;
                // Hot path: RS asks once per candidate column. Position questions only: no logging, no chunk loads,
                // no registry lookups. pos is the MOTION_BLOCKING heightmap top; the landing rules look below it.
                if (!MeteorsOmmReflection.regionAllows(level, pos)) return K + "refuse.region";
                String variant = variantOf(ctx);
                return MeteorRiteLanding.columnOk(level, pos, variant, MeteorRiteLanding.tunedSize(variant))
                        ? null : K + "refuse.landing";
            }
            String variant = variantOf(ctx);
            if (!MeteorsCompatConfig.meteorRitesEnabled()) return K + "refuse.disabled";
            if (!MeteorRiteSpawner.isKnownVariant(variant)) return K + "refuse.seam";
            if (MeteorRiteSpawner.SKY_STONE.equals(variant)) {
                // BB's own variant: decided before every ONMM-only branch, and works without ONMM.
                String refusal = MeteorRiteSpawner.skyStoneRefusal(level);
                if (refusal != null) return K + refusal;
            } else {
                if (!"plain".equals(variant) && !MeteorRitesGate.onmm()) return K + "refuse.no_onmm";
                if (!MeteorRiteSpawner.ready(variant)) return K + "refuse.seam";
                if (!"plain".equals(variant) && !MeteorRiteSpawner.variantEnabled(variant)) return K + "refuse.variant_disabled";
            }
            if (MeteorsEndGuard.wouldBlock(level)) return K + "refuse.end";
            // regionAllows answers false on a reflection failure, so this fails closed.
            if (!MeteorsOmmReflection.regionAllows(level, pos)) return K + "refuse.region";
            return null;
        } catch (Throwable t) {
            if (!column || !warnedColumnFailure) {
                if (column) warnedColumnFailure = true;
                LOGGER.warn("[BuildingBridges] meteor rite check failed; refusing{}", column ? " (column checks: logged once)" : "", t);
            }
            return K + "refuse.seam";
        }
    }

    /** Called when the answer-star is caught or fades. Queues the meteor; never throws. */
    public static void onPayout(ServerLevel level, CompoundTag ctx) {
        try {
            double x = ctx.getDouble("x");
            double y = ctx.getDouble("y");
            double z = ctx.getDouble("z");
            UUID owner = ctx.hasUUID("owner") ? ctx.getUUID("owner") : null;
            String variant = variantOf(ctx);
            if (ctx.getBoolean("near_well")) {
                BlockPos pos = BlockPos.containing(x, y, z);
                LOGGER.info("[BuildingBridges] meteor rite at {} dropped: star lay on the Starwell", pos);
                if (owner != null) {
                    ServerPlayer p = level.getServer().getPlayerList().getPlayer(owner);
                    if (p != null && p.level() == level) {
                        p.displayClientMessage(Component.translatable(K + "dropped_near_well"), true);
                    }
                }
                return;
            }
            // The ring a diverted meteor may use: the rite's own ring around the Starwell when Remnant Stars sends it,
            // otherwise a small ring around the star itself.
            BlockPos centre;
            int ringMin;
            int ringMax;
            if (ctx.contains("core_x") && ctx.contains("ring_max")) {
                centre = new BlockPos(ctx.getInt("core_x"), ctx.getInt("core_y"), ctx.getInt("core_z"));
                ringMin = Math.max(0, ctx.getInt("ring_min"));
                ringMax = Math.max(ringMin, ctx.getInt("ring_max"));
            } else {
                centre = BlockPos.containing(x, y, z);
                ringMin = MeteorRiteLanding.FALLBACK_RING_MIN;
                ringMax = MeteorRiteLanding.FALLBACK_RING_MAX;
            }
            MeteorRiteQueue.enqueue(level, x, y, z, variant, owner, centre, ringMin, ringMax);
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] meteor rite payout failed", t);
        }
    }

    /** params.variant, with empty or missing meaning plain. */
    private static String variantOf(CompoundTag ctx) {
        String v = ctx.getCompound("params").getString("variant").trim().toLowerCase(Locale.ROOT);
        return v.isEmpty() ? "plain" : v;
    }
}
