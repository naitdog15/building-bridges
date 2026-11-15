package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The landing of an AE2 meteor. Called by MeteorProjectileAe2VariantMixin at the head of Oh My Meteors'
 * explodeMeteor(). Returns true when BB took the impact over, and the mixin then cancels OMM's own
 * explodeMeteor (so OMM places no meteoric rock structure). Returns false in every other case and OMM carries
 * on exactly as if this mod were not there.
 *
 * <p>Only vanilla and Forge types appear here. Oh My Meteors is reached through MeteorsOmmReflection.
 *
 * <p>Claim rule (DECISIONS D19): the meteor's persistent data (saved as ForgeData) holds a string
 * "omm_variant" at its root. This class acts ONLY when it equals "buildingbridges:ae2"; any other value, or
 * none, passes straight through, so another add-on's variant is never touched.
 *
 * <p>Order, and the point of no return:
 * <ol>
 *   <li>Checks that cost nothing and write nothing: claim, active switch, settings, dimension.</li>
 *   <li>Plan the site with NO world writes. This has to happen before the blast, because the blast changes the
 *       ground the planner measures.</li>
 *   <li>Region protection for the centre and four rim points.</li>
 *   <li>POINT OF NO RETURN. The meteor is discarded and marked exploded. From here the method returns true even
 *       if something throws, because otherwise OMM would blast a second time.</li>
 *   <li>Small blast through OMM's own detonateSimple(I)V (negative extra power), then the site, then the
 *       particle burst.</li>
 * </ol>
 * Before the point of no return a problem is a "fallback": the counters and the last-failure text record it
 * and the meteor lands as plain Oh My Meteors (water, no ground, claimed land, a turned-off OMM structure
 * setting, an unreachable OMM member, ...).
 */
public final class MeteorsAe2Impact {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2Impact.class);

    /** Shared claim key at the ROOT of the entity's persistent data (DECISIONS D19), as written by MeteorsAe2Marker. */
    private static final String CLAIM_KEY = MeteorsAe2Marker.CLAIM_KEY;
    private static final String CLAIM_VALUE = MeteorsAe2Marker.CLAIM_VALUE;

    /** Fallback reasons already logged at INFO once; later ones log at DEBUG. */
    private static final Set<String> LOGGED_REASONS = ConcurrentHashMap.newKeySet();

    private MeteorsAe2Impact() {}

    /**
     * True = BB took the impact over and the mixin must cancel explodeMeteor. False = let Oh My Meteors run.
     * Never throws: the mixin does not cancel on an exception, and after the point of no return this method
     * swallows every failure and still answers true.
     */
    public static boolean tryHandle(Entity meteor) {
        // Proves the mixin applied, whatever happens next.
        MeteorsStatus.ae2HookObserved = true;

        boolean committed = false;
        try {
            if (meteor == null || !(meteor.level() instanceof ServerLevel level)) {
                return false;
            }
            // Not counted as fallbacks: this meteor was never ours.
            if (!CLAIM_VALUE.equals(claimOf(meteor))) {
                return false;
            }
            if (!MeteorsAe2Variant.active() || !MeteorsAe2Marker.isVariant(meteor)) {
                return false;
            }

            // The OMM members must be reachable before anything else (this also fills the handles for the checks below).
            if (!MeteorsOmmReflection.resolve(meteor)) {
                return fallback("seam: an Oh My Meteors member is not reachable (see /bb meteors status)");
            }
            // Defensive: scatter children never roll, but a hand-tagged one must not become a site.
            if (MeteorsOmmReflection.isScatter(meteor)) {
                return fallback("scatter meteor");
            }
            int size = MeteorsOmmReflection.getSize(meteor);
            if (size < 1) {
                return fallback("size unreadable");
            }

            // Oh My Meteors settings (DECISIONS D17).
            if (!MeteorsOmmReflection.ommMeteorStructureEnabled()) {
                return fallback("OMM meteor_structure=false");
            }
            if (MeteorsOmmReflection.ommOnlyReplaceAir()) {
                return fallback("OMM only_replace_air=true");
            }
            if (!MeteorsOmmReflection.ommMeteorGriefing() && MeteorsCompatConfig.ae2VariantRequireMeteorGriefing()) {
                return fallback("OMM meteor_griefing=false and ae2VariantRequireMeteorGriefing=true");
            }

            // The meteor may have moved since it rolled (portal), so check the dimension again.
            ResourceLocation dimension = level.dimension().location();
            if (!MeteorsCompatConfig.ae2VariantAllowedDimensions().contains(dimension)) {
                return fallback("dimension " + dimension + " is not in ae2VariantAllowedDimensions");
            }

            // Plan with no world writes, BEFORE the blast.
            long seed = MeteorsAe2Marker.seed(meteor);
            MeteorsAe2SitePlacer.PlanResult planned = MeteorsAe2SitePlacer.plan(level, meteor.blockPosition(), size, seed);
            if (planned == null || planned.plan() == null) {
                return fallback("plan:" + (planned == null ? "null" : planned.reject()));
            }
            MeteorsAe2SitePlacer.Plan plan = planned.plan();

            // Region protection: the centre column and four rim points. Unresolved counts as refused.
            for (BlockPos probe : plan.probePoints()) {
                if (!MeteorsOmmReflection.regionAllows(level, probe)) {
                    return fallback("region protection refused " + probe.getX() + " " + probe.getY() + " " + probe.getZ());
                }
            }

            MeteorsStatus.ae2LastSeed = seed;

            // ---- POINT OF NO RETURN ----
            committed = true;
            meteor.discard();
            MeteorsOmmReflection.markExploded(meteor);

            blast(meteor, size);
            MeteorsAe2SitePlacer.ApplyResult result = apply(level, plan);
            if (result == null) {
                return true; // apply failed and was counted
            }

            if (MeteorsCompatConfig.ae2VariantImpactFxEnabled()) {
                try {
                    MeteorsAe2ImpactFx.play(level, plan.settings().centre(), size, plan.settings().radius(),
                            MeteorsOmmReflection.isSilenced(meteor));
                } catch (Throwable t) {
                    LOGGER.warn("[BuildingBridges] AE2 meteor variant: the impact effects failed; the site is in place", t);
                }
            }

            MeteorsStatus.ae2VariantsLanded.incrementAndGet();
            MeteorsAe2SiteSettings s = plan.settings();
            LOGGER.info("[BuildingBridges] AE2 meteor landed at {} {} {} (size {}, radius {}, crater {}{}, cube {}, changed {} blocks{}, seed {})",
                    s.centre().getX(), s.centre().getY(), s.centre().getZ(), size, s.radius(), s.craterType(),
                    s.pureCrater() ? " pure" : "", result.cubePlaced() ? "placed" : "no", result.changed(),
                    result.capped() ? ", change cap reached" : "", seed);
            return true;
        } catch (Throwable t) {
            if (committed) {
                // OMM must not blast a second time, so still report "handled".
                MeteorsStatus.ae2VariantsFailed.incrementAndGet();
                MeteorsStatus.ae2LastFailure = "exception after impact: " + t;
                LOGGER.error("[BuildingBridges] AE2 meteor variant: the landing failed after the meteor was taken over", t);
                return true;
            }
            return fallbackWith("exception: " + t, t);
        }
    }

    // ---------------------------------------------------------------- steps after the point of no return

    /**
     * The small blast. OMM computes (size + modifier + adjuster + extra) * multiplier, so choosing
     * extra = round(blastPower) - size - adjuster leaves (modifier + blastPower) * multiplier and keeps the
     * server admin's own modifier and multiplier in force. blastPower 0 means "do not reduce" (extra 0).
     * With OMM use_better_explosions=false OMM ignores the extra power and the blast is full size.
     */
    private static void blast(Entity meteor, int size) {
        try {
            double power = MeteorsCompatConfig.ae2VariantBlastPower();
            int extra = 0;
            if (power > 0.0) {
                extra = (int) Math.round(Math.max(1.0, power)) - size - adjuster(size);
            }
            // Exactly one call. Never retried: OMM may already have changed the world before throwing.
            MeteorsOmmReflection.detonateSimple(meteor, extra);
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] AE2 meteor variant: the blast failed; placing the site anyway", t);
        }
    }

    /** OMM's sphereExplosionAdjuster(): +2 above size 3, +3 above size 10. */
    private static int adjuster(int size) {
        if (size > 10) {
            return 3;
        }
        return size > 3 ? 2 : 0;
    }

    /** Places the site. Returns null (and counts a failure) when it threw. */
    private static MeteorsAe2SitePlacer.ApplyResult apply(ServerLevel level, MeteorsAe2SitePlacer.Plan plan) {
        try {
            return MeteorsAe2SitePlacer.apply(level, plan);
        } catch (Throwable t) {
            MeteorsStatus.ae2VariantsFailed.incrementAndGet();
            MeteorsStatus.ae2LastFailure = "site placer threw: " + t;
            LOGGER.error("[BuildingBridges] AE2 meteor variant: placing the site failed", t);
            return null;
        }
    }

    // ---------------------------------------------------------------- small helpers

    private static String claimOf(Entity meteor) {
        try {
            return meteor.getPersistentData().getString(CLAIM_KEY);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static boolean fallback(String reason) {
        return fallbackWith(reason, null);
    }

    /** Counts a fallback, remembers the reason and answers false so OMM runs its normal impact. */
    private static boolean fallbackWith(String reason, Throwable t) {
        MeteorsStatus.ae2VariantsFallback.incrementAndGet();
        MeteorsStatus.ae2LastFailure = reason;
        // Coordinates and similar numbers are blanked out so one reason logs at INFO only once.
        String key = reason.replaceAll("-?\\d+", "#");
        if (t != null) {
            LOGGER.warn("[BuildingBridges] AE2 meteor landed as plain Oh My Meteors: {}", reason, t);
        } else if (LOGGED_REASONS.add(key)) {
            LOGGER.info("[BuildingBridges] AE2 meteor landed as plain Oh My Meteors: {} (further ones with this reason log at debug)", reason);
        } else {
            LOGGER.debug("[BuildingBridges] AE2 meteor landed as plain Oh My Meteors: {}", reason);
        }
        return false;
    }
}
