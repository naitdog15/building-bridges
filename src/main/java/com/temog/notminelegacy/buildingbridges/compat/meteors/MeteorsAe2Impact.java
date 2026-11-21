package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteLanding;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteProvenance;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteQueue;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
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
 * and the meteor lands as plain Oh My Meteors (no ground, claimed land, a turned-off OMM structure
 * setting, an unreachable OMM member, ...).
 *
 * <p>Exception: a paid meteor rite (rite provenance present, see MeteorRiteProvenance) always takes over and never
 * falls back; it diverts within the ritual ring or waits in the rite queue instead (handlePaid).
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

        // A paid meteor rite never lands as plain Oh My Meteors (ruling 6): its own path, which always takes over.
        // Natural AE2 meteors carry no rite provenance and keep the path below exactly as before.
        if (meteor != null && meteor.level() instanceof ServerLevel paidLevel
                && CLAIM_VALUE.equals(claimOf(meteor)) && MeteorRiteProvenance.isPaid(meteor)) {
            return handlePaid(paidLevel, meteor);
        }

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
            MeteorsAe2SitePlacer.Reject refused = MeteorsAe2SitePlacer.lastRefusal();
            if (refused != null) {
                // Natural site: the landing or enclosure check refused it after the blast, nothing was written, so the
                // blast stands as a plain Oh My Meteors crater.
                MeteorsStatus.ae2VariantsFallback.incrementAndGet();
                MeteorsStatus.ae2LastFailure = "site refused after the blast: " + refused;
                LOGGER.info("[BuildingBridges] AE2 meteor site at {} refused ({}); nothing was written", plan.settings().centre().toShortString(), refused);
                return true;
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
            LOGGER.info("[BuildingBridges] AE2 meteor landed at {} {} {} (size {}, radius {}, crater {}{}, cube {}, changed {} blocks{}, seed {}{})",
                    s.centre().getX(), s.centre().getY(), s.centre().getZ(), size, s.radius(), s.craterType(),
                    s.pureCrater() ? " pure" : "", result.cubePlaced() ? "placed" : "no", result.changed(),
                    result.capped() ? ", change cap reached" : "", seed,
                    plan.wet() ? ", wet floor, fluid top y " + plan.fluidTopY() : "");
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

    // ---------------------------------------------------------------- paid rite meteors (ruling 6)

    /**
     * What a paid site attempt came to.
     * <ul>
     *   <li>BUILT: the cube and a certus floor block stand at the centre.</li>
     *   <li>CERTUS_MISSING: the cube stands, the certus floor does not yet (only the floor is retried, never a cube).</li>
     *   <li>INCOMPLETE: no cube at the centre.</li>
     *   <li>NO_COLUMN: no viable column in the ring right now.</li>
     *   <li>BLOCKS_MISSING: AE2's site blocks are not registered (AE2 missing for now).</li>
     *   <li>UNLOADED: the recorded site's chunk is not loaded; nothing was looked at or written.</li>
     * </ul>
     */
    public enum PaidOutcome { BUILT, CERTUS_MISSING, INCOMPLETE, NO_COLUMN, BLOCKS_MISSING, UNLOADED }

    public record PaidSite(PaidOutcome outcome, BlockPos centre) {}

    /** A column chosen for a paid site: the plan and the impact point it was planned from (kept in the receipt). */
    public record PaidPick(MeteorsAe2SitePlacer.Plan plan, BlockPos impact) {}

    /**
     * The landing of a paid sky stone rite meteor. Always answers true: OMM's own blast and rock structure never run
     * for it, whatever goes wrong. Order:
     * <ol>
     *   <li>Tell the delivery queue the impact started (it then ignores the meteor's removal).</li>
     *   <li>Plan the forced-minimum site (cube 100%, certus floor on) at the impact point, with the region probes.
     *       None of the natural settings refusals apply (structure off, only-replace-air, griefing, dimension list,
     *       variant switch): the rite's preflight already refused those before payment.</li>
     *   <li>If the impact point does not work, divert: the same ring sweep the rite used, around the ritual centre,
     *       planning each viable column until one plans.</li>
     *   <li>Take over (discard, mark exploded). Record the chosen site in the delivery and save it to disk (the site
     *       receipt), BEFORE any block of the site is written.</li>
     *   <li>BB's reduced blast at the chosen site, then the site.</li>
     *   <li>Read the result back from the world (cube and certus floor at the receipt's centre) before the delivery
     *       counts as done. Anything unfinished stays with the receipt in the queue, which finishes THAT site (repairing
     *       only what is missing) instead of starting another one.</li>
     * </ol>
     */
    private static boolean handlePaid(ServerLevel level, Entity meteor) {
        MeteorRiteProvenance prov = null;
        boolean committed = false;
        BlockPos siteCentre = null;
        int size = -1;
        long seed = 0L;
        try {
            prov = MeteorRiteProvenance.read(meteor);
            if (prov == null) {
                throw new IllegalStateException("rite provenance unreadable");
            }
            MeteorRiteQueue.impactBegins(level, prov.delivery());
            // Fills the OMM handles for the blast; a missing member only costs the blast, never the site.
            MeteorsOmmReflection.resolve(meteor);
            size = MeteorsOmmReflection.getSize(meteor);
            if (size < 1) {
                size = prov.size() > 0 ? prov.size() : MeteorRiteLanding.tunedSize(MeteorRiteSpawner.SKY_STONE);
            }
            seed = MeteorsAe2Marker.seed(meteor);

            String why = null;
            BlockPos impactPoint = meteor.blockPosition();
            MeteorsAe2SitePlacer.PlanResult planned = MeteorsAe2SiteBlocks.ready(true)
                    ? MeteorsAe2SitePlacer.planPaid(level, impactPoint, size, seed) : null;
            PaidPick pick = planned != null && planned.plan() != null ? new PaidPick(planned.plan(), impactPoint) : null;
            boolean diverted = false;
            if (pick == null) {
                why = planned == null ? "AE2 site blocks missing" : "impact point: " + planned.reject();
                pick = pickPaidSite(level, prov.centre(), prov.ringMin(), prov.ringMax(), size, seed, null, 0);
                diverted = pick != null;
            }

            // ---- POINT OF NO RETURN (for a paid meteor it is reached on every path) ----
            committed = true;
            meteor.discard();
            MeteorsOmmReflection.markExploded(meteor);

            if (pick == null) {
                MeteorRiteQueue.sitePending(level, prov, meteor.blockPosition(), size, seed, null,
                        why + "; no viable column in the ring right now");
                return true;
            }
            MeteorsAe2SitePlacer.Plan plan = pick.plan();
            MeteorsAe2SiteSettings s = plan.settings();
            siteCentre = s.centre();
            // The receipt goes to disk before the first block of the site is written.
            MeteorRiteQueue.siteChosen(level, prov, siteCentre, pick.impact(), size, seed);
            if (diverted) {
                LOGGER.info("[BuildingBridges] paid AE2 meteor {} diverted ({}) from {} to {}", prov.delivery(), why,
                        meteor.blockPosition().toShortString(), siteCentre.toShortString());
                // The blast follows the site: OMM's detonateSimple explodes at the entity's position.
                meteor.setPos(siteCentre.getX() + 0.5, s.groundY() + 1.0, siteCentre.getZ() + 0.5);
            }
            MeteorsStatus.ae2LastSeed = seed;
            blast(meteor, size);
            MeteorsAe2SitePlacer.ApplyResult result = applyPaid(level, plan);
            MeteorsAe2SitePlacer.Reject refused = MeteorsAe2SitePlacer.lastRefusal();
            if (refused != null && !result.cubePlaced()) {
                // The landing or enclosure check refused this column after the blast and nothing was written (a lake, a
                // lava pocket, a protected cell). Divert once to another column of the ring, like an impact point that
                // did not plan. The blast is not repeated. If no column plans, the receipt stays and the queue retries.
                PaidPick other = pickPaidSite(level, prov.centre(), prov.ringMin(), prov.ringMax(), size, seed, siteCentre, 8);
                if (other != null) {
                    LOGGER.info("[BuildingBridges] paid AE2 meteor {}: the site at {} was refused ({}); diverted to {}", prov.delivery(),
                            siteCentre.toShortString(), refused, other.plan().settings().centre().toShortString());
                    plan = other.plan();
                    s = plan.settings();
                    siteCentre = s.centre();
                    MeteorRiteQueue.siteChosen(level, prov, siteCentre, other.impact(), size, seed);
                    result = applyPaid(level, plan);
                } else {
                    LOGGER.warn("[BuildingBridges] paid AE2 meteor {}: the site at {} was refused ({}) and no other column plans right now",
                            prov.delivery(), siteCentre.toShortString(), refused);
                }
            }
            if (MeteorsCompatConfig.ae2VariantImpactFxEnabled()) {
                try {
                    MeteorsAe2ImpactFx.play(level, siteCentre, size, s.radius(), MeteorsOmmReflection.isSilenced(meteor));
                } catch (Throwable t) {
                    LOGGER.warn("[BuildingBridges] AE2 meteor variant: the impact effects failed; the site is in place", t);
                }
            }
            PaidOutcome outcome = finishCore(level, siteCentre, seed, result.cubePlaced(), result.certusPlaced());
            if (outcome == PaidOutcome.BUILT) {
                MeteorsStatus.ae2VariantsLanded.incrementAndGet();
                LOGGER.info("[BuildingBridges] paid AE2 meteor {} landed at {} {} {} (size {}, radius {}, crater {}{}, changed {} blocks{}, seed {}{})",
                        prov.delivery(), siteCentre.getX(), siteCentre.getY(), siteCentre.getZ(), size, s.radius(),
                        s.craterType(), s.pureCrater() ? " pure" : "", result.changed(),
                        result.capped() ? ", change cap reached" : "", seed,
                        plan.wet() ? ", wet floor, fluid top y " + plan.fluidTopY() : "");
                MeteorRiteQueue.delivered(level, prov.delivery(), "site built at " + siteCentre.toShortString());
            } else {
                // The receipt stays: the queue finishes this same site (core or floor only), never a second one.
                MeteorRiteQueue.sitePending(level, prov, siteCentre, size, seed, null,
                        outcome == PaidOutcome.CERTUS_MISSING ? "the cube stands but the certus floor does not"
                                : "site incomplete (no cube)");
            }
            return true;
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] paid AE2 meteor: the landing failed; the plain Oh My Meteors impact stays cancelled", t);
            MeteorsStatus.ae2VariantsFailed.incrementAndGet();
            MeteorsStatus.ae2LastFailure = "paid meteor: " + t;
            if (!committed) {
                try {
                    meteor.discard();
                    MeteorsOmmReflection.markExploded(meteor);
                } catch (Throwable ignored) {
                    // already removed or unreachable; the cancel below still stops OMM
                }
            }
            try {
                if (prov == null) {
                    prov = MeteorRiteProvenance.read(meteor);
                }
                if (prov != null) {
                    int s = size > 0 ? size : (prov.size() > 0 ? prov.size() : MeteorRiteLanding.tunedSize(MeteorRiteSpawner.SKY_STONE));
                    // A recorded receipt is kept by sitePending, so the queue reconciles that exact site first.
                    MeteorRiteQueue.sitePending(level, prov, siteCentre != null ? siteCentre : meteor.blockPosition(), s, seed,
                            null, "exception: " + t);
                }
            } catch (Throwable t2) {
                LOGGER.error("[BuildingBridges] paid AE2 meteor: could not keep the pending site", t2);
            }
            return true;
        }
    }

    /**
     * After a paid site's apply: with the cube in place and no certus floor, repairs the floor in place once (never a
     * second site, which would be a second cube). Never throws.
     */
    private static PaidOutcome finishCore(ServerLevel level, BlockPos centre, long seed, boolean cube, boolean certus) {
        if (!cube) {
            return PaidOutcome.INCOMPLETE;
        }
        if (!certus) {
            try {
                certus = MeteorsAe2SitePlacer.repairCertusFloorAt(level, centre, seed);
            } catch (Throwable t) {
                LOGGER.warn("[BuildingBridges] paid AE2 meteor: the certus floor repair at {} failed; it is retried", centre.toShortString(), t);
                certus = false;
            }
        }
        return certus ? PaidOutcome.BUILT : PaidOutcome.CERTUS_MISSING;
    }

    /**
     * Finishes a paid site whose receipt is recorded (a queued retry, a restart, or a crash recovery). Looks at the
     * world at the receipt's centre and writes only what is missing there:
     * <ul>
     *   <li>cube and certus floor stand: BUILT, nothing written;</li>
     *   <li>cube stands, no certus: the floor only (CERTUS_MISSING when that still fails);</li>
     *   <li>no cube: when a fresh plan from the recorded impact point lands on the same centre (the ground is untouched,
     *       for example the writes were lost in a crash), the whole site is placed there; otherwise only the core
     *       (room, floor, cube) is written at the centre, so the half-built site is finished, not doubled.</li>
     * </ul>
     * Never loads a chunk (UNLOADED when the centre's chunk is not loaded). Never throws.
     */
    public static PaidSite reconcilePaidSite(ServerLevel level, BlockPos centre, BlockPos impact, int size, long seed) {
        try {
            if (!MeteorsAe2SitePlacer.siteLoaded(level, centre)) {
                return new PaidSite(PaidOutcome.UNLOADED, centre);
            }
            if (!MeteorsAe2SitePlacer.paidSiteBlocksReady()) {
                return new PaidSite(PaidOutcome.BLOCKS_MISSING, centre);
            }
            boolean cube = MeteorsAe2SitePlacer.cubeStandsAt(level, centre);
            boolean certus = MeteorsAe2SitePlacer.certusStandsAt(level, centre);
            if (!cube) {
                MeteorsAe2SitePlacer.PlanResult again = MeteorsAe2SitePlacer.planPaid(level, impact, size, seed);
                if (again.plan() != null && again.plan().settings().centre().equals(centre)) {
                    MeteorsAe2SitePlacer.ApplyResult result = applyPaid(level, again.plan());
                    cube = result.cubePlaced();
                    certus = result.certusPlaced();
                    if (MeteorsCompatConfig.ae2VariantImpactFxEnabled()) {
                        try {
                            MeteorsAe2ImpactFx.play(level, centre, size, again.plan().settings().radius(), false);
                        } catch (Throwable t) {
                            LOGGER.warn("[BuildingBridges] AE2 meteor variant: the impact effects failed; the site is in place", t);
                        }
                    }
                } else if (MeteorsOmmReflection.regionAllows(level, centre)) {
                    cube = MeteorsAe2SitePlacer.repairCoreAt(level, centre, seed);
                    certus = MeteorsAe2SitePlacer.certusStandsAt(level, centre);
                }
            }
            PaidOutcome outcome = finishCore(level, centre, seed, cube, certus);
            if (outcome == PaidOutcome.BUILT) {
                MeteorsStatus.ae2VariantsLanded.incrementAndGet();
            }
            return new PaidSite(outcome, centre);
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] paid AE2 meteor: finishing the site at {} failed; it is retried", centre.toShortString(), t);
            boolean cube = false;
            try {
                cube = MeteorsAe2SitePlacer.cubeStandsAt(level, centre);
            } catch (Throwable ignored) {
                // read failed as well; treated as no cube, retried at the same site
            }
            return new PaidSite(cube ? PaidOutcome.CERTUS_MISSING : PaidOutcome.INCOMPLETE, centre);
        }
    }

    /**
     * A queued retry without a recorded site: picks a column in the ring and plans the forced minimum there. Reads
     * only; the caller records the receipt and then calls {@link #placePaidPick}. Null with BLOCKS_MISSING handled by
     * the caller through {@link MeteorsAe2SitePlacer#paidSiteBlocksReady()}. Never throws.
     *
     * @param avoid       a column whose site failed before, skipped with avoidRadius (null for none)
     */
    public static PaidPick pickPaidSiteInRing(ServerLevel level, BlockPos centre, int ringMin, int ringMax, int size,
                                              long seed, BlockPos avoid, int avoidRadius) {
        try {
            return pickPaidSite(level, centre, ringMin, ringMax, size, seed, avoid, avoidRadius);
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] paid AE2 meteor: the ring sweep for a queued site failed", t);
            return null;
        }
    }

    /**
     * Places a picked paid site (no blast) with the impact effects and reads the result back. The receipt must already
     * be recorded. Never throws.
     */
    public static PaidSite placePaidPick(ServerLevel level, PaidPick pick, int size, long seed) {
        BlockPos at = pick.plan().settings().centre();
        try {
            MeteorsAe2SitePlacer.ApplyResult result = applyPaid(level, pick.plan());
            if (MeteorsCompatConfig.ae2VariantImpactFxEnabled()) {
                try {
                    MeteorsAe2ImpactFx.play(level, at, size, pick.plan().settings().radius(), false);
                } catch (Throwable t) {
                    LOGGER.warn("[BuildingBridges] AE2 meteor variant: the impact effects failed; the site is in place", t);
                }
            }
            PaidOutcome outcome = finishCore(level, at, seed, result.cubePlaced(), result.certusPlaced());
            if (outcome == PaidOutcome.BUILT) {
                MeteorsStatus.ae2VariantsLanded.incrementAndGet();
            }
            return new PaidSite(outcome, at);
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] paid AE2 meteor: a queued site attempt failed", t);
            return new PaidSite(PaidOutcome.INCOMPLETE, at);
        }
    }

    /**
     * The ring sweep for a paid site: viability first (cheap), then a full forced plan only on viable columns.
     * Null when no column in the ring plans right now. Reads only.
     */
    private static PaidPick pickPaidSite(ServerLevel level, BlockPos centre, int ringMin, int ringMax,
                                         int size, long seed, BlockPos avoid, int avoidRadius) {
        PaidPick[] holder = new PaidPick[1];
        long avoid2 = (long) avoidRadius * avoidRadius;
        BlockPos top = MeteorRiteLanding.pick(level, centre, ringMin, ringMax, MeteorRiteSpawner.SKY_STONE, size,
                level.getRandom(), column -> {
                    if (avoid != null) {
                        long dx = column.getX() - avoid.getX();
                        long dz = column.getZ() - avoid.getZ();
                        if (dx * dx + dz * dz <= avoid2) {
                            return false;
                        }
                    }
                    BlockPos impact = MeteorsAe2SitePlacer.paidImpactAt(level, column);
                    if (impact == null) {
                        return false;
                    }
                    MeteorsAe2SitePlacer.PlanResult pr = MeteorsAe2SitePlacer.planPaid(level, impact, size, seed);
                    if (pr.plan() == null) {
                        return false;
                    }
                    holder[0] = new PaidPick(pr.plan(), impact);
                    return true;
                });
        return top == null ? null : holder[0];
    }

    // ---------------------------------------------------------------- impact order check (Sol 4)

    /** Null until the first server-side impact with Oh No, More Meteors! loaded; then whether BB ran after it. */
    public static volatile Boolean ranAfterOnmm;
    private static volatile boolean explodedResolved;
    private static volatile Field explodedField;

    /**
     * Called by the mixin before anything else. ONMM's own explodeMeteor HEAD callback sets OMM's "exploded" flag for
     * every non-kitty meteor before it decides anything, so with ONMM loaded BB must find the flag already set. If it
     * does not, the mixin priority did not put BB after ONMM: warn once (WP-E asserts ranAfterOnmm == TRUE).
     */
    public static void observeOrder(Entity meteor) {
        try {
            if (ranAfterOnmm != null || !ModList.get().isLoaded("ohnomoremeteors")) {
                return;
            }
            Field f = explodedField(meteor);
            if (f == null) {
                return;
            }
            boolean after = f.getBoolean(meteor);
            ranAfterOnmm = after;
            if (!after) {
                LOGGER.warn("[BuildingBridges] the AE2 meteor impact hook ran BEFORE Oh No, More Meteors!' impact hook; "
                        + "the distant sound and the plain-meteor cleanup may misbehave (check the mixin priority)");
            }
        } catch (Throwable t) {
            ranAfterOnmm = Boolean.FALSE;
            LOGGER.debug("[BuildingBridges] impact order check failed", t);
        }
    }

    private static Field explodedField(Entity meteor) {
        if (explodedResolved) {
            return explodedField;
        }
        explodedResolved = true;
        for (Class<?> c = meteor.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("exploded");
                if (f.getType() == boolean.class) {
                    f.setAccessible(true);
                    explodedField = f;
                    return f;
                }
            } catch (NoSuchFieldException ignored) {
                // keep walking up
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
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

    /**
     * Places a paid site. Never null: when the placer threw part way, the result is read back from the world at the
     * plan's centre (cube and certus floor as they stand), because the core may already be in place and must not be
     * built a second time. Counts the failure.
     */
    private static MeteorsAe2SitePlacer.ApplyResult applyPaid(ServerLevel level, MeteorsAe2SitePlacer.Plan plan) {
        try {
            return MeteorsAe2SitePlacer.apply(level, plan);
        } catch (Throwable t) {
            MeteorsStatus.ae2VariantsFailed.incrementAndGet();
            MeteorsStatus.ae2LastFailure = "site placer threw: " + t;
            LOGGER.error("[BuildingBridges] AE2 meteor variant: placing the paid site failed part way; reading back what stands", t);
            BlockPos centre = plan.settings().centre();
            boolean cube = false;
            boolean certus = false;
            try {
                cube = MeteorsAe2SitePlacer.cubeStandsAt(level, centre);
                certus = MeteorsAe2SitePlacer.certusStandsAt(level, centre);
            } catch (Throwable ignored) {
                // unreadable: reported as missing, the queue retries at this same site
            }
            return new MeteorsAe2SitePlacer.ApplyResult(0, 0, cube, false, certus);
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
