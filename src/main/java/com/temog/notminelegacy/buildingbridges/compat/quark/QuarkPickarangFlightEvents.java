package com.temog.notminelegacy.buildingbridges.compat.quark;

import com.temog.notminelegacy.remnantstars.core.entity.EntityMagicBoomerang;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import org.violetmoon.quark.content.tools.entity.rang.AbstractPickarang;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Gives Quark's Pickarang (and its Flamerang subtype) the Magic Boomerang's flight *feel*:
 * a decaying float that lets curve/gravity phase in over the outbound flight, a per-throw curve
 * direction, and a floor-aim outbound-time shortening. All of it is done entirely from the
 * outside — no mixin on {@code AbstractPickarang}, and {@code tick()}/{@code checkImpact()} are
 * never touched, since those carry Quark's own mining, durability, piercing and pickup contracts
 * (restructuring them was identified as the single biggest regression risk for this feature).
 * Every adjustment is a plain velocity edit ({@code getDeltaMovement()}/
 * {@code setDeltaMovement(...)}); position, hit detection and ticking are left entirely to
 * {@code AbstractPickarang} itself.
 *
 * <p><b>Sibling to {@link QuarkPickarangWhooshEvents} rather than an extension of it.</b> Both
 * classes need the identical "track every live {@code AbstractPickarang}, drive it from
 * {@code ServerTickEvent} Phase.END, prune on leave-level/level-unload/found-dead" harness, but
 * the whoosh timer is a single float with no throw-time input, whereas flight state (float
 * strength, curve direction, floor-aim flag, outbound tick count) is seeded from
 * {@link QuarkPickarangChargeEvents}' charge-quality calculation at throw time and evolves every
 * tick with real vector math. Folding that into {@code QuarkPickarangWhooshEvents} would turn a
 * class currently documented as "one sound timer" into a grab-bag covering sound AND physics,
 * with two unrelated javadoc stories layered on the same tracking maps. Keeping them separate
 * costs a duplicated ~40-line tracking harness but keeps each class's job — and its
 * map-cleanup audit — legible in isolation.
 *
 * <p><b>Never fights the return.</b> Every adjustment below is gated on
 * {@code !pickarang.isReturning()}. Once Quark flips that flag (on-hit, on-timeout, world-border
 * spark, or this class's own floor-aim-triggered {@code spark()} call), this class does nothing
 * further for that entity — Quark's own homing/pickup steering in {@code tick()} owns it from
 * there, exactly as the outbound-only contract requires.
 */
public final class QuarkPickarangFlightEvents {

    private QuarkPickarangFlightEvents() {}

    /** Pseudo-gravity applied once float strength has fully decayed. {@code AbstractPickarang}'s
     *  own {@code tick()} never applies gravity itself — it only scales {@code deltaMovement} by
     *  a drag constant (0.99 air / 0.8 water) and never once consults {@code isNoGravity()} — so
     *  unlike {@code EntityMagicBoomerang} (which just flips {@code setNoGravity(false)} and lets
     *  the inherited {@code ThrowableItemProjectile} movement do the rest), "gravity takes over"
     *  here has to be faked as a manual downward velocity nudge every tick. Matches vanilla
     *  thrown-item gravity (snowball/egg), not the heavier 0.05/tick arrows use. */
    private static final double PSEUDO_GRAVITY = 0.03;

    /** Per-dimension tracked pickarang entity IDs — mirrors {@link QuarkPickarangWhooshEvents}. */
    private static final Map<ResourceKey<Level>, Set<Integer>> TRACKED_IDS = new HashMap<>();

    /** Per-entity flight state, keyed by entity id (can't add a field to a foreign class). */
    private static final Map<Integer, FlightState> FLIGHT_STATE = new HashMap<>();

    public static void register() {
        MinecraftForge.EVENT_BUS.register(QuarkPickarangFlightEvents.class);
    }

    /**
     * Called by {@code QuarkPickarangChargeEvents.onStopUsingItem} immediately after it spawns
     * the pickarang entity — before the entity has even had its {@link EntityJoinLevelEvent}
     * fire — carrying the one thing this class cannot derive on its own: the throw's charge
     * quality (as already-resolved initial float strength / curve direction / curve-quality
     * flag / floor-aim flag, so this class stays agnostic of what "quality" even means).
     *
     * <p>Seeding proactively like this (rather than lazily on first tick) means a pickarang this
     * class never saw thrown — e.g. one deserialized back onto a reloaded chunk mid-flight after
     * a server restart — still gets a safe, non-null default from {@link FlightState#fallback()}
     * on its first tracked tick; it just won't remember the original throw's quality.
     */
    public static void seedThrow(int entityId, float initialFloatStrength, Vec3 curveDir,
            boolean wellCharged, boolean aimedAtFloor) {
        if (!QuarkPickarangFeelToggle.on()) return;
        FLIGHT_STATE.put(entityId, new FlightState(initialFloatStrength, curveDir, wellCharged, aimedAtFloor));
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!QuarkPickarangFeelToggle.on()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof AbstractPickarang<?> pickarang)) return;

        TRACKED_IDS.computeIfAbsent(level.dimension(), key -> new HashSet<>()).add(pickarang.getId());
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof AbstractPickarang<?> pickarang)) return;

        int id = pickarang.getId();
        Set<Integer> ids = TRACKED_IDS.get(level.dimension());
        if (ids != null) {
            ids.remove(id);
            if (ids.isEmpty()) {
                TRACKED_IDS.remove(level.dimension());
            }
        }
        FLIGHT_STATE.remove(id);
    }

    /** Belt-and-suspenders: clears an entire dimension's tracking in one shot if the level
     *  itself unloads (e.g. server shutdown) without every entity having fired a leave event. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        Set<Integer> removed = TRACKED_IDS.remove(level.dimension());
        if (removed != null) {
            for (int id : removed) {
                FLIGHT_STATE.remove(id);
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        // Master switch off: no velocity edits, Quark's own flight applies. Leave/unload handlers keep pruning.
        if (!QuarkPickarangFeelToggle.on()) return;

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        for (ServerLevel level : server.getAllLevels()) {
            Set<Integer> ids = TRACKED_IDS.get(level.dimension());
            if (ids == null || ids.isEmpty()) continue;

            // Snapshot: a dead/untracked entity is pruned from `ids` mid-loop below, which
            // would throw ConcurrentModificationException against a live iterator — same
            // reasoning as QuarkPickarangWhooshEvents.onServerTick.
            for (int id : ids.toArray(new Integer[0])) {
                Entity entity = level.getEntity(id);
                if (!(entity instanceof AbstractPickarang<?> pickarang) || !pickarang.isAlive()) {
                    ids.remove(id);
                    FLIGHT_STATE.remove(id);
                    continue;
                }

                tickFlight(pickarang, id);
            }

            if (ids.isEmpty()) {
                TRACKED_IDS.remove(level.dimension());
            }
        }
    }

    private static void tickFlight(AbstractPickarang<?> pickarang, int id) {
        // Requirement 3: never fight the homing return. Once Quark itself is steering this
        // pickarang back to its owner, do nothing at all.
        if (pickarang.isReturning()) return;

        FlightState state = FLIGHT_STATE.computeIfAbsent(id, key -> FlightState.fallback());
        state.outboundTicks++;

        // Floor-aim shortening: force an early return once outbound time reaches half the
        // configured timeout. spark() is the only public, non-mixin lever AbstractPickarang
        // exposes for "start returning without a hit" — it's exactly what Quark itself calls
        // when a pickarang strays past the world border, so reusing it here for "the throw was
        // aimed at the ground, cut the arc short" is an intended use of a real public API, not a
        // workaround. It does play the SPARK sound as a side effect; that reads as an
        // intentional "arc cut short" cue rather than a silent glitch, and since isReturning()
        // flips true inside spark() itself, this can only ever fire once per entity (the very
        // next tick bails out at the guard above).
        if (state.aimedAtFloor) {
            int halfTimeout = pickarang.getPickarangType().timeout / 2;
            if (state.outboundTicks >= halfTimeout) {
                pickarang.spark();
                return;
            }
        }

        // Decaying float (mirrors EntityMagicBoomerang's tick() exactly): below
        // MIN_FLOAT_STRENGTH the curve term further down naturally zeroes out
        // (curveAmount = baseCurve * floatStrength), and pseudo-gravity takes over instead.
        state.floatStrength *= EntityMagicBoomerang.FLOAT_DECAY;
        if (state.floatStrength < EntityMagicBoomerang.MIN_FLOAT_STRENGTH) {
            state.floatStrength = 0.0f;
        }

        Vec3 motion = pickarang.getDeltaMovement();

        if (state.floatStrength > 0.0f) {
            double speed = motion.length();
            if (speed > 0.001) {
                Vec3 curveDir = state.curveDir;
                if (curveDir.lengthSqr() <= 1.0E-6) {
                    // Same fallback EntityMagicBoomerang uses when it has no seeded direction:
                    // derive one perpendicular to the current motion instead of the original
                    // look vector.
                    Vec3 motionDir = motion.normalize();
                    curveDir = motionDir.cross(new Vec3(0, 1, 0));
                }

                if (curveDir.lengthSqr() > 1.0E-6) {
                    curveDir = curveDir.normalize();
                    float baseCurve = state.wellCharged
                            ? EntityMagicBoomerang.CURVE_STRENGTH_PERFECT
                            : EntityMagicBoomerang.CURVE_STRENGTH_IMPERFECT;
                    float curveAmount = baseCurve * state.floatStrength;

                    Vec3 newMotion = motion.add(curveDir.scale(curveAmount));
                    pickarang.setDeltaMovement(newMotion.normalize().scale(speed));
                }
            }
        } else {
            // Float strength exhausted for the rest of this outbound flight: fake gravity every
            // tick (see PSEUDO_GRAVITY javadoc for why AbstractPickarang needs this faked rather
            // than toggled).
            pickarang.setDeltaMovement(motion.x, motion.y - PSEUDO_GRAVITY, motion.z);
        }
    }

    /** Per-entity flight state. A plain mutable holder (not a record) so the tick loop can
     *  update {@code floatStrength}/{@code outboundTicks} in place without re-inserting into the
     *  map every tick. */
    private static final class FlightState {
        float floatStrength;
        final Vec3 curveDir;
        final boolean wellCharged;
        final boolean aimedAtFloor;
        int outboundTicks;

        FlightState(float floatStrength, Vec3 curveDir, boolean wellCharged, boolean aimedAtFloor) {
            this.floatStrength = floatStrength;
            this.curveDir = curveDir;
            this.wellCharged = wellCharged;
            this.aimedAtFloor = aimedAtFloor;
            this.outboundTicks = 0;
        }

        /** Safety net for a pickarang this class never saw thrown — behaves like an unseeded
         *  {@code EntityMagicBoomerang} would (its own {@code floatStrength} field defaults to
         *  1.0f too), just without curve flavor or floor-aim shortening. */
        static FlightState fallback() {
            return new FlightState(1.0f, Vec3.ZERO, false, false);
        }
    }
}
