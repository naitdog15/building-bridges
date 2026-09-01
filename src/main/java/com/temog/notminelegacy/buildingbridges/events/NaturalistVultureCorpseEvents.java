package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistVultureFeeder;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistVultureBeakFeedGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistVultureCorpseGoal;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Naturalist half of the Vulture Corpse AI feature (T10) — wires {@link
 * NaturalistVultureCorpseGoal} onto every {@code naturalist:vulture} that joins a server-side
 * level. See {@code reference/session_context/2026-08-24/VULTURE-CORPSE-AI-PLAN.md} for the full
 * design; this class only handles registration, not any of the acquire/circle/descend/perch/
 * feed/flush state machine — that entire behaviour lives inside the goal itself (plan §3a: "one
 * state goal per species owns the entire state machine").
 *
 * <p>Structural template: {@link WhatRemainsFlyCorpseEvents}, deliberately reduced. Unlike that
 * class, this one does <b>not</b> spawn anything, does <b>not</b> track corpses in a set, and does
 * <b>not</b> subscribe to any tick event — plan §1 row S2 is explicit that vultures are never
 * spawned by this feature, only vultures already alive in the world participate, so there is no
 * spawn-chance roll to drive and nothing for a periodic tick handler to do. The corpse-tracking
 * set the fly class keeps exists purely to feed its own spawn logic; with no spawn logic there is
 * nothing to track. Every corpse lookup (acquiring a target, re-validating it, handoff to a new
 * corpse after the player dies) happens inside {@link NaturalistVultureCorpseGoal} itself, on its
 * own schedule, exactly the way {@code AMFlyCorpseAttractionGoal} already finds its own corpse
 * targets rather than being handed one from outside.
 *
 * <h2>Why this is a SEPARATE class from the Alex's Mobs half, not one joint class</h2>
 * See plan §3e ("optional-dependency isolation"), the reason this feature is split into two event
 * classes rather than one covering both vulture species. A single class that hard-imports both
 * {@code com.starfish_studios.naturalist.common.entity.Vulture} <b>and</b>
 * {@code com.github.alexthe666.alexsmobs.entity.EntitySoulVulture} could only ever safely
 * classload in a runtime where <b>both</b> Naturalist and Alex's Mobs are present — the moment
 * either mod is missing, the JVM throws {@code NoClassDefFoundError} resolving the other import
 * the instant this class is touched, taking down the half that belongs to the mod that
 * <i>is</i> installed along with it. That is exactly the direct-import failure mode CLAUDE.md's
 * "Inter-module dependency rule" / module-dependency switchboard section describes for
 * cross-module coupling, and the same reasoning applies here one level down: Naturalist and
 * Alex's Mobs are two independent optional external mods, and BuildingBridges must let either one
 * be present without the other. Splitting into {@code NaturalistVultureCorpseEvents} (this class,
 * Naturalist-only imports) and {@code AMSoulVultureCorpseEvents} (Alex's Mobs-only imports) means
 * each class's worst-case failure mode is "the mod it targets isn't installed, so it never gets
 * registered and never runs" — never "the OTHER mod isn't installed, so this one silently breaks
 * too." Each is registered from its own {@code ModList}-gated block (that wiring is owned by
 * {@code BuildingBridges.java}, a different task — this class assumes nothing about how it gets
 * called beyond "only when Naturalist is actually present," the same assumption
 * {@link WhatRemainsFlyCorpseEvents#register()} makes about {@code alexsmobs}).
 *
 * <p>{@code whatremains} ({@link com.temog.notminelegacy.whatremains.entity.CorpseEntity} and
 * friends) is a first-party module bundled in this same jar, not an optional external mod — see
 * {@code WhatRemainsFlyCorpseEvents}'s own javadoc for that precedent, which this class follows
 * without re-litigating it. {@link NaturalistVultureCorpseGoal} imports {@code whatremains}
 * classes directly for exactly that reason; this events class only needs to import the goal
 * itself, plus Naturalist's {@code Vulture}.
 */
public final class NaturalistVultureCorpseEvents {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Process-wide one-shot guard for {@link #warnVultureFeederMixinMissing()} — see its javadoc. */
    private static final AtomicBoolean WARNED_VULTURE_FEEDER_MIXIN_MISSING = new AtomicBoolean();

    private NaturalistVultureCorpseEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistVultureCorpseEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof Vulture vulture) {
            // Both goals below cast the vulture to INaturalistVultureFeeder in their constructors;
            // guard here, at the single site that constructs them, rather than inside each goal —
            // if the corpse-state mixin didn't apply, sit this feature out instead of crashing the
            // join event.
            if (!(vulture instanceof INaturalistVultureFeeder)) {
                warnVultureFeederMixinMissing();
                return;
            }
            if (vulture.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof NaturalistVultureCorpseGoal)) {
                // Priority -1 (plan §3a's frozen table). Naturalist's own registerGoals() fills
                // priorities 0-5 on naturalist:vulture's native goalSelector: FloatGoal(0),
                // VultureAttackGoal(1) — the native low-health item-theft swoop, deliberately left
                // untouched; see NaturalistVultureCorpseGoal's own yield rule for how the corpse
                // goal steps aside so this can still fire — VultureSearchForFoodGoal(2),
                // HighAltitudeFlyingWanderGoal(3), LookAtPlayerGoal(4), RandomLookAroundGoal(5).
                // -1 sits strictly below every one of those, so WrappedGoal#canBeReplacedBy (which
                // only lets a running goal be preempted by a STRICTLY LOWER priority number) always
                // lets this goal preempt any native goal it actually contends with for a shared
                // control flag, and can never itself be preempted by one.
                //
                // "Strictly below every native goal" is a deliberately stronger statement than
                // "avoids every conflict" — per plan §2e.1 (a fly-system lesson that transfers
                // here), only a native goal sharing an overlapping control flag with this goal's
                // MOVE|LOOK actually matters; FloatGoal(0) owns only JUMP, so it was never a real
                // contender regardless of the number chosen. -1 is still correct rather than
                // "any number below 2" because it is required to strictly outrank
                // VultureAttackGoal(1) for the one flag they DO share (this goal must be able to
                // stop circling/perching the instant the native theft trigger fires, then resume
                // once VultureAttackGoal releases control) — see NaturalistVultureCorpseGoal's
                // yield-rule javadoc for the full handoff.
                vulture.goalSelector.addGoal(-1, new NaturalistVultureCorpseGoal(vulture));
            }
            if (vulture.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof NaturalistVultureBeakFeedGoal)) {
                // Priority 2 -- plan (c), "carrying food in normal AI -> land anywhere, eat, then
                // resume." See NaturalistVultureBeakFeedGoal's own class javadoc for the full
                // justification: strictly outranks native HighAltitudeFlyingWanderGoal(3) so it
                // reliably preempts ordinary wandering the instant food is in the beak; ties
                // harmlessly with VultureSearchForFoodGoal(2) because their mainhand-food
                // preconditions are mutually exclusive; never contends with the corpse goal at -1,
                // which always wins outright whenever it wants to run.
                vulture.goalSelector.addGoal(2, new NaturalistVultureBeakFeedGoal(vulture));
            }
        }
    }

    /** Logs once, process-wide, the moment a vulture turns up without
     *  {@link INaturalistVultureFeeder} — e.g. the BuildingBridges mixin jar's
     *  {@code MixinConfigs} manifest attribute went missing, so none of this mod's mixins wove in
     *  at all. Never throws past this: worst case is a vulture with no corpse-feeding goals, not a
     *  crashed join event. */
    private static void warnVultureFeederMixinMissing() {
        if (WARNED_VULTURE_FEEDER_MIXIN_MISSING.compareAndSet(false, true)) {
            LOGGER.warn("[BuildingBridges] Naturalist Vulture is missing the BuildingBridges "
                    + "corpse-state mixin (MixinConfigs manifest attribute missing from the jar?); "
                    + "vulture corpse bridge disabled");
        }
    }
}
