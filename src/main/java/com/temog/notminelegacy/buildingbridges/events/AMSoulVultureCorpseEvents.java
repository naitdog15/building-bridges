package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntitySoulVulture;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMSoulVultureCorpseGoal;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * The Alex's Mobs half of the Vulture Corpse AI feature (T10) — wires {@link
 * AMSoulVultureCorpseGoal} onto every {@code alexsmobs:soul_vulture} that joins a server-side
 * level. See {@code reference/session_context/2026-08-24/VULTURE-CORPSE-AI-PLAN.md} for the full
 * design; this class only handles registration, not any of the acquire/circle/descend/perch/
 * feed/flush/swoop state machine — that entire behaviour, including the single corpse-defence
 * swoop-bite and the Nether-only gate (plan §5, "Explicit Nether check for Soul Vultures"), lives
 * inside the goal itself (plan §3a: "one state goal per species owns the entire state machine").
 *
 * <p>Structural template: {@link WhatRemainsFlyCorpseEvents}, deliberately reduced. Unlike that
 * class, this one does <b>not</b> spawn anything, does <b>not</b> track corpses in a set, and does
 * <b>not</b> subscribe to any tick event — plan §1 row S2 is explicit that vultures are never
 * spawned by this feature, only vultures already alive in the world participate (Soul Vultures
 * doubly so: plan §1 row S1 scopes them to the Nether via a behaviour gate inside the goal, not
 * via any spawn-placement change this feature makes). With no spawn logic there is nothing for a
 * periodic tick handler to drive, and no reason to keep a corpse-tracking set the way the fly
 * class does purely to feed its own spawn rolls. Every corpse lookup (acquiring a target,
 * re-validating it, handoff to a new corpse after the tracked player dies) happens inside
 * {@link AMSoulVultureCorpseGoal} itself, on its own schedule.
 *
 * <h2>Why this is a SEPARATE class from the Naturalist half, not one joint class</h2>
 * See plan §3e ("optional-dependency isolation"), the reason this feature is split into two event
 * classes rather than one covering both vulture species. A single class that hard-imports both
 * {@code com.github.alexthe666.alexsmobs.entity.EntitySoulVulture} <b>and</b>
 * {@code com.starfish_studios.naturalist.common.entity.Vulture} could only ever safely classload
 * in a runtime where <b>both</b> Alex's Mobs and Naturalist are present — the moment either mod is
 * missing, the JVM throws {@code NoClassDefFoundError} resolving the other import the instant
 * this class is touched, taking down the half that belongs to the mod that <i>is</i> installed
 * along with it. That is exactly the direct-import failure mode CLAUDE.md's "Inter-module
 * dependency rule" / module-dependency switchboard section describes for cross-module coupling,
 * and the same reasoning applies here one level down: Alex's Mobs and Naturalist are two
 * independent optional external mods, and BuildingBridges must let either one be present without
 * the other. Splitting into {@code AMSoulVultureCorpseEvents} (this class, Alex's Mobs-only
 * imports) and {@code NaturalistVultureCorpseEvents} (Naturalist-only imports) means each class's
 * worst-case failure mode is "the mod it targets isn't installed, so it never gets registered and
 * never runs" — never "the OTHER mod isn't installed, so this one silently breaks too." Each is
 * registered from its own {@code ModList}-gated block (that wiring is owned by
 * {@code BuildingBridges.java}, a different task — this class assumes nothing about how it gets
 * called beyond "only when Alex's Mobs is actually present," the same assumption
 * {@link WhatRemainsFlyCorpseEvents#register()} already makes about {@code alexsmobs} for the fly
 * half of this same jar).
 *
 * <p>{@code whatremains} ({@link com.temog.notminelegacy.whatremains.entity.CorpseEntity} and
 * friends) is a first-party module bundled in this same jar, not an optional external mod — see
 * {@code WhatRemainsFlyCorpseEvents}'s own javadoc for that precedent, which this class follows
 * without re-litigating it. {@link AMSoulVultureCorpseGoal} imports {@code whatremains} classes
 * directly for exactly that reason; this events class only needs to import the goal itself, plus
 * Alex's Mobs' {@code EntitySoulVulture}.
 */
public final class AMSoulVultureCorpseEvents {

    private AMSoulVultureCorpseEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMSoulVultureCorpseEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof EntitySoulVulture soulVulture) {
            if (soulVulture.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof AMSoulVultureCorpseGoal)) {
                // Priority 0 (plan §3a's frozen table). Alex's Mobs' own registerGoals() fills
                // priorities 1-5 on alexsmobs:soul_vulture's native goalSelector: AICirclePerch(1)
                // — NOT reusable for this feature (plan §2c: its orbit points, landing height and
                // canUse() preconditions can't express the agreed circling/feeding shape, so this
                // goal never reads or writes its PERCH_POS at all) — AIFlyRandom(2),
                // AITackleMelee(3), LookAtPlayerGoal(4), RandomLookAroundGoal(5). 0 sits strictly
                // below every one of those, so WrappedGoal#canBeReplacedBy (which only lets a
                // running goal be preempted by a STRICTLY LOWER priority number) always lets this
                // goal preempt any native goal it actually contends with for a shared control
                // flag, and can never itself be preempted by one.
                //
                // "Strictly below every native goal" is a deliberately stronger statement than
                // "avoids every conflict" — per plan §2e.1 (a fly-system lesson that transfers
                // here), only a native goal sharing an overlapping control flag with this goal's
                // MOVE|LOOK actually matters. In practice that means AICirclePerch(1),
                // AIFlyRandom(2) and AITackleMelee(3) all genuinely contend for MOVE, so 0 has to
                // strictly outrank all three, not just be "some number below 4" — which it is.
                // Real combat is still handled natively: this goal yields whenever
                // getLastHurtByMob() != null so HurtByTargetGoal/native AITackleMelee can run,
                // and owns only the one corpse-defence swoop-bite itself (see
                // AMSoulVultureCorpseGoal's yield-rule javadoc for the full handoff).
                soulVulture.goalSelector.addGoal(0, new AMSoulVultureCorpseGoal(soulVulture));
            }
        }
    }
}
