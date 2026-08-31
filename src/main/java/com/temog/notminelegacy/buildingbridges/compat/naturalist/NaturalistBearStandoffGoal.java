package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * Territorial "playful" standoff between two high-temper wild bears — a fully scripted
 * 1-versus-1 grapple that this goal drives end-to-end. It does NOT rely on Naturalist's
 * own BearMeleeAttackGoal or on damage events, both of which proved unreliable: the melee
 * goal needs a tightly pathable target (two large bear hitboxes often can't close the gap,
 * so they just stared and never fought), and the event-based resolution was fragile.
 *
 * Flow:
 *   canUse   — two eligible wild adults share a chunk, BOTH above 1 heart (>2 HP), neither
 *              already paired, with ≥3 clear blocks overhead so neither clips the ceiling.
 *   start    — record the BlueCorner→RedCorner pairing on both bears (drives the synced
 *              IS_STANDOFF rearing animation via the aiStep proximity check). No vanilla
 *              target is set, so Naturalist's melee goal stays dormant and never competes
 *              for the MOVE flag.
 *   tick     — close to grapple range under our own MOVE flag, face the opponent, and once
 *              inside fight range trade capped, NON-LETHAL blows (applied via setHealth, so
 *              there is no death, no knockback, no retargeting). The bolder bear (stable
 *              UUID-derived boldness) hits slightly harder, so a clear loser emerges.
 *   end      — the instant either bear drops to 1 heart (≤2 HP) the fight ends. Whichever
 *              bear is at the floor LOST and takes −1 temper (its own goal instance applies
 *              it to itself, so there is no double-apply). Pairing is cleared on both, which
 *              forces IS_STANDOFF false and blends the rearing pose back to normal.
 *
 * Eligible tempers: Aggressive (4) always; Enraged (5, LOCKED) yes; Protective (5, unlocked) no.
 */
public class NaturalistBearStandoffGoal extends Goal {

    private static final int    SCAN_INTERVAL   = 80;    // 4 s base; jittered +0..60
    /**
     * Must match the freeze/IS_STANDOFF threshold in NaturalistBearTamingMixin (6.25 = 2.5²).
     * At 2.5 blocks center-to-center the bears are clearly two distinct entities from any camera
     * angle — no merging / "single bear" occlusion.  The facing check in the IS_STANDOFF gate
     * (opponent yBodyRot within ±90° of expected) prevents the previous "solo rearing" occlusion
     * bug: that bug appeared when IS_STANDOFF was proximity-only (no facing check) at 2.5 blocks,
     * so the player could look along the A→B axis and see only the front bear.  The facing check
     * guarantees the bears are genuinely looking at each other, which means from the player's
     * natural viewing angle (perpendicular or near-perpendicular to the A→B axis) both bears are
     * always clearly visible.  Tightening to 1.0 block made the occlusion WORSE (two bears at
     * 0.65 block separation look like one merged entity from every angle) and also broke the
     * grapple mechanics (push-separation oscillation at <1 block prevented blows from landing).
     */
    static final double         GRAPPLE_DIST_SQ = 6.25D; // 2.5 blocks — clear visual separation
    private static final double  FIGHT_RANGE_SQ  = 16.0D; // 4 blocks — FAR→CLOSING nav transition
    private static final double  DISENGAGE_SQ    = 400.0D;// 20 blocks — shoved too far apart, abort
    /** Navigation speed during the sprint charge toward each other. */
    private static final double  APPROACH_SPEED  = 1.5D;
    private static final int     REPATH_INTERVAL = 8;
    private static final int     BLOW_INTERVAL   = 16;    // ~0.8 s between playful blows
    private static final float   DEFEAT_HP       = 2.0f;  // 1 heart — first to reach this loses
    /** Speed (blocks/tick) applied directly to each bear during the closing phase (1.5–4 blocks).
     *  This bypasses the custom MMPathNavigatorGround which stops ~4 blocks away from the midpoint
     *  target and never naturally closes the last gap into grapple range. */
    private static final double  CLOSE_SPEED     = 0.18D;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private Bear opponent;
    private int  scanCooldown;
    private int  blowTimer;
    private int  repathTimer;
    /** Last known hurt-by-mob timestamp — detects new hits from external entities. */
    private int  lastHurtTs     = -1;

    public NaturalistBearStandoffGoal(PathfinderMob bear) {
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        // We drive the whole fight, so we own movement + facing.
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isTame()) return false;
        if (bear.getHealth() <= DEFEAT_HP) return false;             // must be above 1 heart
        if (((Bear)(Object)bear).isSleeping()) return false;         // sleeping bears never fight

        // ── ACCEPT-PATH ───────────────────────────────────────────────────────
        // Another bear initiated and paired US into a standoff (set our standoffOpponent).
        // Adopt that pairing and start our OWN scripted side so BOTH bears are frozen + reared
        // + trading capped blows.  Without this, only the initiator runs the scripted fight and
        // the paired bear falls through to vanilla BearMeleeAttackGoal (real, lethal damage).
        if (tame.buildingbridges$hasStandoffPartner()) {
            net.minecraft.world.entity.LivingEntity partner = tame.buildingbridges$getStandoffPartner();
            if (partner instanceof Bear b && b.isAlive() && b.getHealth() > DEFEAT_HP && !b.isSleeping()) {
                opponent = b;
                return true;
            }
            // Partner gone/invalid/sleeping — clear the orphaned pairing on BOTH sides so the
            // mixin's standoffOpponent field doesn't linger pointing at a dead or invalid bear.
            // Without this, the goal-managed IS_STANDOFF could never fire (we removed the aiStep
            // gate), but the lingering standoffOpponent wastes a reference and could confuse future
            // canUse() calls that check hasStandoffPartner().
            tame.buildingbridges$setStandoffOpponent(null);   // clears this bear + IS_STANDOFF
            if (partner != null) {
                ((IBearTameCompanion) partner).buildingbridges$setStandoffOpponent(null);
            }
            return false;
        }

        // ── INITIATE-PATH ─────────────────────────────────────────────────────
        if (!isEligible(tame)) return false;
        if (bear.getTarget() != null) return false;                  // busy with real combat

        if (--scanCooldown > 0) return false;
        scanCooldown = SCAN_INTERVAL + bear.getRandom().nextInt(60);

        opponent = findEligibleOpponent();
        if (opponent == null) return false;
        if (opponent.getHealth() <= DEFEAT_HP) return false;

        // ── Dominance gate ────────────────────────────────────────────────────
        // Matching dominance (both dominant or both non-dominant): normal standoff rate.
        // Mismatched: dominant won't deign to fight a non-dominant; non-dominant may
        // rarely challenge the dominant bear (underdog attempt).
        boolean myDom  = tame.buildingbridges$hasDominance();
        boolean oppDom = ((IBearTameCompanion) opponent).buildingbridges$hasDominance();

        if (myDom == oppDom) {
            // Matching — roll normal chance.
            if (bear.getRandom().nextInt(100) >= BearConfig.STANDOFF_PERCENT.get()) return false;
        } else if (!myDom) {
            // Underdog challenge: this non-dominant bear dares to challenge the dominant one.
            // Very rare — 8% flat chance regardless of config, to keep it special.
            if (bear.getRandom().nextInt(100) >= 8) return false;
        } else {
            // This dominant bear won't initiate against a non-dominant — beneath its status.
            return false;
        }

        // Require ≥3 clear (non-solid) blocks above BOTH bears so neither clips the ceiling.
        if (!hasClearance(bear) || !hasClearance(opponent)) return false;

        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (bear.isBaby() || tame.buildingbridges$isTame()) return false;
        if (opponent == null || !opponent.isAlive()) return false;
        // Pairing cleared (the OTHER bear's stop() ended the fight) — end on this side too.
        if (!tame.buildingbridges$hasStandoffPartner()) return false;
        if (bear.distanceToSqr(opponent) > DISENGAGE_SQ) return false; // shoved far apart

        // External-harm interrupt: a third party damaged THIS bear.
        // setHealth() blows from the opponent don't set lastHurtByMob, so only real hurt()
        // calls from outside sources trip this — player hits, other mobs, fire, etc.
        // We just END the standoff; vanilla HurtByTargetGoal re-acquires the real attacker as
        // a target on the next tick (the bear was just hurt), so it fights back naturally.
        int hurtTs = bear.getLastHurtByMobTimestamp();
        if (hurtTs != lastHurtTs) {
            lastHurtTs = hurtTs;
            LivingEntity attacker = bear.getLastHurtByMob();
            if (attacker != null && attacker.isAlive() && attacker != (Object) opponent) {
                return false;
            }
        }

        // Fight ends the instant EITHER bear drops to 1 heart or falls asleep.
        if (((Bear)(Object)bear).isSleeping() || opponent.isSleeping()) return false;
        return bear.getHealth() > DEFEAT_HP && opponent.getHealth() > DEFEAT_HP;
    }

    @Override
    public void start() {
        // Record the 1v1 pairing on both bears (idempotent — the initiator sets both; the
        // accept-path on the partner re-affirms its own side). IS_STANDOFF (the rearing pose)
        // activates via the aiStep proximity+facing check once the two bears touch (< 2.5 blocks).
        //
        // IMPORTANT: we deliberately do NOT call setTarget() here.  Setting a vanilla combat
        // target activates Naturalist's BearMeleeAttackGoal (priority 2) which deals REAL, lethal
        // melee damage — and worse, setting the OPPONENT's target made the opponent's own standoff
        // goal fail canUse (target != null), so only the initiator ran the scripted fight while the
        // opponent attacked for real.  The scripted pairing IS how these bears "target" each other;
        // both run this goal via the accept-path, so neither ever enters vanilla melee.
        tame.buildingbridges$setStandoffOpponent(opponent);
        ((IBearTameCompanion) opponent).buildingbridges$setStandoffOpponent(bear);

        bear.setSprinting(true);

        blowTimer   = BLOW_INTERVAL;
        repathTimer = 0;
        lastHurtTs  = bear.getLastHurtByMobTimestamp();
    }

    @Override
    public void tick() {
        if (opponent == null) return;

        double d2 = bear.distanceToSqr(opponent);

        if (d2 > FIGHT_RANGE_SQ) {
            // ── FAR APPROACH: converge on the midpoint between the two bears ───
            // Navigating to the opponent's CENTER causes Naturalist's MMPathNavigatorGround
            // to route around the opponent's hitbox, making bears circle. Navigating to the
            // SHARED midpoint means both converge from opposite sides.
            if (tame.buildingbridges$isStandoff()) tame.buildingbridges$setStandoff(false);
            bear.getLookControl().setLookAt(opponent, 60f, 60f);
            bear.setSprinting(true);
            if (--repathTimer <= 0) {
                double midX = (bear.getX() + opponent.getX()) * 0.5D;
                double midY = (bear.getY() + opponent.getY()) * 0.5D;
                double midZ = (bear.getZ() + opponent.getZ()) * 0.5D;
                bear.getNavigation().moveTo(midX, midY, midZ, APPROACH_SPEED);
                repathTimer = REPATH_INTERVAL;
            }
        } else if (d2 > GRAPPLE_DIST_SQ) {
            // ── CLOSING (2.5–4 blocks): bypass navigator with direct velocity ─
            // MMPathNavigatorGround considers its job done once the bear is ~2 blocks from
            // the midpoint target, leaving the two bears ~4 blocks apart — within the FAR
            // transition threshold (FIGHT_RANGE_SQ) but outside the grapple-freeze zone
            // (GRAPPLE_DIST_SQ 1.5 blk). Directly setting deltaMovement bypasses the
            // navigator's completion threshold and closes the final gap.
            // At d2 > GRAPPLE_DIST_SQ the aiStep TAIL inject does NOT run, so this
            // velocity survives to the next tick's travel() call.
            if (tame.buildingbridges$isStandoff()) tame.buildingbridges$setStandoff(false);
            bear.getNavigation().stop();
            bear.setSprinting(true);
            double cDx = opponent.getX() - bear.getX();
            double cDz = opponent.getZ() - bear.getZ();
            double cMag = Math.sqrt(cDx * cDx + cDz * cDz);
            if (cMag > 0.1) {
                double vx = cDx / cMag * CLOSE_SPEED;
                double vz = cDz / cMag * CLOSE_SPEED;
                bear.setDeltaMovement(vx, bear.getDeltaMovement().y, vz);
                // Pull the opponent toward us too (they also run this goal; we pull both for
                // symmetry and to handle the 1-tick delay before the partner's tick zeroes it).
                opponent.setDeltaMovement(-vx, opponent.getDeltaMovement().y, -vz);
            }
            float cYaw = (float)(Math.toDegrees(Math.atan2(-cDx, cDz)));
            bear.setYRot(cYaw);
            bear.yBodyRot = cYaw;
            bear.getLookControl().setLookAt(opponent, 360f, 360f);
        } else {
            // ── GRAPPLE FREEZE (< 2.5 blocks): locked paws-to-paws ──────────
            // IS_STANDOFF=true is owned by this branch — the rearing pose is ONLY shown
            // while the goal is actively running in GRAPPLE range. Setting it here (and only
            // here) ensures that no bear can show the rearing pose without an active goal
            // instance managing the fight. Both FAR/CLOSING branches and stop() clear it.
            if (!tame.buildingbridges$isStandoff()) tame.buildingbridges$setStandoff(true);

            // Stop navigation and zero ALL horizontal velocity. The aiStep TAIL inject
            // also enforces this after look/move controls run — nothing can override it.
            //
            // ALSO zero the opponent's horizontal velocity here. In vanilla, pushEntities()
            // runs inside LivingEntity.aiStep() — BEFORE the goal selector tick. So Bear A's
            // pushEntities() adds an outward force to Bear B's deltaMovement. When Bear B's own
            // aiStep runs later this game tick, travel() applies that force before Bear B's goal
            // tick can zero it, physically separating the bears. Zeroing opponent.deltaMovement
            // here (in Bear A's goal tick, which runs after pushEntities but before travel()) is
            // the correct interception point — travel() in Bear B's aiStep hasn't fired yet.
            bear.getNavigation().stop();
            bear.setSprinting(false);
            Vec3 vel = bear.getDeltaMovement();
            bear.setDeltaMovement(0, vel.y, 0);
            Vec3 oppVel = opponent.getDeltaMovement();
            opponent.setDeltaMovement(0, oppVel.y, 0);

            // Hard yaw lock — face directly toward the opponent.
            // Correct Minecraft/GeckoLib formula: atan2(-dx, dz).  The previous
            // atan2(dz, dx) + 90 was 180° off (bears faced away from each other).
            // The authoritative re-assert in the aiStep TAIL inject uses the same formula
            // so it wins over LookControl, which overwrites yRot mid-tick.
            double gDx = opponent.getX() - bear.getX();
            double gDz = opponent.getZ() - bear.getZ();
            float gYaw = (float)(Math.toDegrees(Math.atan2(-gDx, gDz)));
            bear.setYRot(gYaw);
            bear.yBodyRot = gYaw;
            bear.getLookControl().setLookAt(opponent, 360f, 360f);
        }

        // Blows only land when fully in the grapple zone (both bears rearing paws-to-paws).
        // Landing blows during the 4-block approach looked unnatural — bears exchanging hits
        // while still running toward each other rather than in the grapple stance.
        if (d2 <= GRAPPLE_DIST_SQ) {
            if (--blowTimer <= 0) {
                blowTimer = BLOW_INTERVAL + bear.getRandom().nextInt(8);
                landBlow();
            }
        }
    }

    /**
     * One non-lethal "playful" blow.
     *
     * Health is reduced via {@code setHealth} (floored at 1 heart) so there is no death,
     * knockback, or combat retargeting — the scripted grapple stays stable.
     *
     * Because {@code setHealth} bypasses {@code hurt()}, we manually fire the red flash via
     * {@code ClientboundHurtAnimationPacket} — the 1.20.1 mechanism.  In 1.20, the hurt
     * animation was removed from {@code LivingEntity.handleEntityEvent} (byte 2 is no longer
     * a case in that switch) and moved to this dedicated packet, which calls
     * {@code Entity.animateHurt(yaw)} on the client to set {@code hurtTime = hurtDuration = 10}.
     */
    private void landBlow() {
        float boldness = tame.buildingbridges$getBoldness();              // 0..1, stable per bear
        float base     = 1.5f + bear.getRandom().nextFloat() * 1.5f;      // 1.5..3.0
        float dmg      = base * (0.7f + boldness * 0.6f);                  // bolder → harder
        float newHp    = Math.max(DEFEAT_HP, opponent.getHealth() - dmg);
        opponent.setHealth(newHp);

        // Red flash — send ClientboundHurtAnimationPacket to all players tracking the opponent.
        // In MC 1.20.1, LivingEntity.handleEntityEvent has NO case for byte 2; broadcastEntityEvent
        // does nothing visual. The packet is the only path that calls animateHurt(yaw) on clients.
        if (bear.level() instanceof ServerLevel sl) {
            sl.getChunkSource().broadcastAndSend(opponent,
                new ClientboundHurtAnimationPacket(opponent.getId(), 0f));
        }

        // Audible feedback: impact thud + bear hurt cry.
        float pitch = 0.8f + bear.getRandom().nextFloat() * 0.3f;
        opponent.playSound(SoundEvents.POLAR_BEAR_HURT, 0.9f, pitch);
        opponent.playSound(SoundEvents.PANDA_BITE,  0.6f, 0.6f + bear.getRandom().nextFloat() * 0.2f);

        // Visual: crit sparks at the hit location.
        if (bear.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.CRIT,
                opponent.getX(), opponent.getY() + opponent.getBbHeight() * 0.7D, opponent.getZ(),
                4, 0.25D, 0.25D, 0.25D, 0.05D);
        }
    }

    @Override
    public void stop() {
        // Ensure the rearing pose stops immediately — setStandoffOpponent(null) below also
        // clears IS_STANDOFF, but this explicit call fires first in case of any future ordering
        // changes. IS_STANDOFF must be false before the pairing is cleared on the partner.
        tame.buildingbridges$setStandoff(false);

        // Determine winner/loser for this instance's bear.
        // Each goal instance only touches its own bear — no double-apply.
        boolean thisLost = bear.getHealth() <= DEFEAT_HP;
        if (!tame.buildingbridges$isTame()) {
            if (thisLost) {
                // modifyTemper(-1) is gated by the tribute system for temper-4 bears and would
                // silently no-op here (all standoff-eligible bears are temper 4 or 5-locked).
                // setTemper bypasses the tribute gate so a decisive loss actually drops temper.
                // Temper-5-locked (Enraged) bears are unaffected — setTemper is blocked by the
                // lock, which is intentional: cub-grief rage doesn't soften from a fight.
                tame.buildingbridges$setTemper(tame.buildingbridges$getTemper() - 1);
                tame.buildingbridges$setDominance(false); // loser relinquishes dominance
            } else {
                tame.buildingbridges$setDominance(true);  // winner earns/keeps dominance
            }
        }

        bear.getNavigation().stop();
        bear.setSprinting(false);

        // Post-standoff damage cap: extend the floor-at-2-HP protection from the events handler
        // for 3 seconds after the fight ends (60 ticks). hurtTime is unreliable here because
        // Naturalist's own hurt() override or bypass-cooldown damage types can skip it.
        // The events handler cap is applied earlier in the damage pipeline and is unconditional.
        tame.buildingbridges$startPostStandoffProtection(60);
        if (opponent != null) ((IBearTameCompanion) opponent).buildingbridges$startPostStandoffProtection(60);

        // Always clear both combat targets unconditionally when the standoff ends (per request).
        // The scripted fight never sets vanilla targets, so this is normally a no-op — but it is a
        // hard safety net: if external harm set a target mid-fight, clearing it here guarantees no
        // lingering BearMeleeAttackGoal aggression after the standoff. (If the bear was genuinely
        // attacked, vanilla HurtByTargetGoal re-acquires the attacker on the next tick.)
        bear.setTarget(null);

        // Clearing the pairing forces IS_STANDOFF=false immediately on both bears.
        tame.buildingbridges$setStandoffOpponent(null);
        if (opponent != null) {
            IBearTameCompanion opponentTame = (IBearTameCompanion) opponent;
            opponentTame.buildingbridges$setStandoffOpponent(null);
            opponent.setTarget(null); // always clear, unconditionally
            opponent.setSprinting(false);
        }
        opponent = null;
    }

    // ------------------------------------------------------------------ //

    private Bear findEligibleOpponent() {
        // Scan only within 2 blocks — bears must already be nose-to-nose for a standoff to
        // initiate.  Using the bounding-box inflate gives a tight AABB for the spatial index
        // query; the distanceToSqr predicate then enforces a strict ≤2-block centre-to-centre
        // check, preventing standoffs between bears that happen to share a chunk but are far apart.
        AABB searchBox = bear.getBoundingBox().inflate(2.0);

        List<Bear> nearby = bear.level().getEntitiesOfClass(Bear.class, searchBox,
            b -> !b.isBaby()
                && b.isAlive()
                && b != (Object) bear
                && b.distanceToSqr(bear) <= 4.0D               // ≤2 blocks centre-to-centre
                && b.getHealth() > DEFEAT_HP
                && !b.isSleeping()                              // never challenge a sleeping bear
                && !((IBearTameCompanion) b).buildingbridges$isTame()
                && !((IBearTameCompanion) b).buildingbridges$hasStandoffPartner() // enforce 1v1
                && isEligible((IBearTameCompanion) b)
                && b.getTarget() == null); // never disrupt a bear already in real combat

        if (nearby.isEmpty()) return null;
        return nearby.get(bear.getRandom().nextInt(nearby.size()));
    }

    /**
     * True for bears eligible to start or accept a standoff.
     * Aggressive (4) always qualifies. Feral (5) only qualifies when LOCKED (Enraged);
     * unlocked Feral is Protective mode — those bears are watching cubs, not picking fights.
     */
    private static boolean isEligible(IBearTameCompanion tame) {
        int temper = tame.buildingbridges$getTemper();
        return temper == 4
            || (temper == 5 && tame.buildingbridges$isTemperLocked());
    }

    /**
     * Returns true if there are at least 3 non-solid blocks directly above the mob's feet.
     * A rearing bear stands roughly 2 blocks tall; 3 blocks of clearance prevents ceiling clips.
     */
    private static boolean hasClearance(PathfinderMob mob) {
        BlockPos feet = mob.blockPosition();
        return !mob.level().getBlockState(feet.above(1)).isSolid()
            && !mob.level().getBlockState(feet.above(2)).isSolid()
            && !mob.level().getBlockState(feet.above(3)).isSolid();
    }
}
