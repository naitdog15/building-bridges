package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrowCorpseGoal;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * The Alex's Mobs half of the corpse-crow theft-and-flee feature (LB-07) — wires the single
 * {@link AMCrowCorpseGoal} onto every {@code alexsmobs:crow} that joins a server-side level. All
 * of the actual behaviour (attract, approach, land, steal, and the internal FLEE phase) lives
 * inside that goal — see its own class javadoc for the full IDLE→APPROACH→LAND→STEAL→FLEE state
 * machine, the source-verified priority-6 justification, and the R2-4/R2-5 hardening. This class
 * handles registration only, exactly as {@link AMSoulVultureCorpseEvents} does for the vulture
 * half of the same corpse-scavenger work.
 *
 * <p><b>There is exactly ONE goal for this feature.</b> Per LB-06-07-PLAN.md §1a finding F3, a
 * separate crow-flee goal was deliberately rejected: AM's own {@code EntityCrow.registerGoals()}
 * already occupies goalSelector priority 5 with BOTH {@code AIAvoidPumpkins} and {@code BreedGoal}
 * natively, and {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrowMobbingGoal}
 * (registered separately by {@link AMEcosystemBehaviorEvents}, see below) also claims priority 5
 * in this codebase — a second goal at any shared priority would tie two or three goals for the
 * same {@code MOVE} flag, exactly the arbitration bug {@code WhatRemainsFlyCorpseEvents}'s own
 * javadoc documents at length for the fly side. FLEE is instead an internal phase of
 * {@link AMCrowCorpseGoal} itself, so do NOT look here (or anywhere else) for a second registered
 * goal class — there isn't one, and there should never be one.
 *
 * <p><b>Priority 6 — why this class registers at that number, not another (mirrors
 * {@link AMCrowCorpseGoal}'s own javadoc, restated here for anyone reading only the wiring
 * site).</b> Verified against AM's {@code EntityCrow.registerGoals()}: {@code FloatGoal}(0),
 * {@code SitWhenOrderedToGoal}(1), {@code CrowAIMelee}(2), {@code CrowAIFollowOwner}(3), and
 * {@code AIScatter}(4, native player-panic) must all be able to preempt this goal outright, never
 * the reverse — 6 sits strictly below (less urgent than) every one of them. <b>5 is unusable</b>:
 * {@code AIAvoidPumpkins} and {@code BreedGoal} are both native residents of priority 5, and
 * {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrowMobbingGoal} — registered
 * by {@link AMEcosystemBehaviorEvents} onto this exact same entity — claims it too; landing this
 * goal there would tie three goals for one flag at once. <b>7 is worse</b>: {@code AIWalkIdle}
 * lives there and fires near-constantly, which would starve this goal of ever winning arbitration.
 * <b>6 ties only {@code CrowAICircleCrops}</b> (AM's own crop-theft goal), which needs
 * {@code AMConfig.crowsStealCrops} plus a {@code #alexsmobs:crow_foodblocks} block in range —
 * rarely satisfied where a corpse happens to lie. Whichever of the two starts first keeps
 * {@code MOVE}; this is accepted, not overlooked (see {@link AMCrowCorpseGoal}'s own javadoc,
 * which uses those exact words).
 *
 * <p>{@code whatremains} ({@link com.temog.notminelegacy.whatremains.entity.CorpseEntity}) is a
 * first-party module bundled in this same jar, not an optional external mod — see
 * {@code WhatRemainsFlyCorpseEvents}'s own javadoc for that precedent, which this class follows
 * without re-litigating it. {@link AMCrowCorpseGoal} imports {@code whatremains} classes directly
 * for exactly that reason; this events class only needs to import the goal itself, plus Alex's
 * Mobs' {@code EntityCrow}. Registered from {@code BuildingBridges.java}'s existing
 * {@code alexsmobs}+{@code whatremains} gated block — the same pairing
 * {@link AMSoulVultureCorpseEvents} already sits behind, since crows are Alex's-Mobs-owned and
 * corpses whatremains-owned, not a new gate of its own.
 */
public final class WhatRemainsCrowCorpseEvents {

    private WhatRemainsCrowCorpseEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(WhatRemainsCrowCorpseEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof EntityCrow crow) {
            if (crow.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof AMCrowCorpseGoal)) {
                // Priority 6 — see this class's own javadoc above and AMCrowCorpseGoal's javadoc
                // for the full source-verified justification (ties only CrowAICircleCrops,
                // accepted not overlooked; 5 is unusable — AIAvoidPumpkins/BreedGoal natively,
                // AMCrowMobbingGoal from this codebase; 7 is worse — AIWalkIdle starves it).
                crow.goalSelector.addGoal(6, new AMCrowCorpseGoal(crow));
            }
        }
    }
}
