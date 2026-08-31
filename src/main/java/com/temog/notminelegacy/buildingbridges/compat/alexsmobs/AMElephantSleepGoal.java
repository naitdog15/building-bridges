package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.temog.notminelegacy.buildingbridges.client.debug.SleepDebugCommands;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.EnumSet;

/**
 * Night doze for AM's {@link EntityElephant} — standing only, unlike the rhino's 50/50
 * standing/lying siesta (elephants never lie down here; see {@code AMElephantBridgeMixin}
 * for the full-immobility lock that stands in for the rhino's lying-pose-only lock).
 *
 * <h3>Calves sleep only beside a sleeping adult</h3>
 * Exactly like the rhino: a baby elephant never naps on its own — it dozes only while an adult
 * of its own species is already asleep within {@link #NEAR_PARENT_RANGE}. The instant that
 * adult wakes or wanders off, the calf's own {@link #canContinueToUse()} fails and it goes back
 * to following its parent.
 *
 * <h3>Disturbance — calm wake vs. startled fright</h3>
 * Three tiers, checked in order (worst wins), scanned around the elephant itself and, for an
 * adult, around any calf napping nearby too (a threat that's gone quiet right beside the baby
 * shouldn't slip past just because the parent itself is undisturbed):
 * <ol>
 *   <li><b>Fright — a feared species nearby</b> ({@code fears} in
 *       {@code data/buildingbridges/ecosystem/elephant.json}, e.g. a bee) within
 *       {@link #FEAR_RADIUS}. Always frightening, no noise/sneak nuance.</li>
 *   <li><b>Fright — a young_threats predator near a napping calf</b>: the same
 *       {@code young_threats} list {@code AMElephantCalfShelterGoal} reads, within
 *       {@link #YOUNG_THREAT_RADIUS} (matching that goal's own scan radius). Calf-only. Both
 *       goals are registered at goalSelector priority 3, and a running goal can only be
 *       interrupted by a strictly lower priority number, so without the sleep goal yielding
 *       itself here a napping calf could never hand the MOVE/LOOK/JUMP flags over to the shelter
 *       goal once dozing had already started.</li>
 *   <li><b>Fright — a sneaking player too close</b>: within {@link #FRIGHT_RADIUS}, even though
 *       sneaking. Close enough to startle despite being quiet. Exempts this elephant's own
 *       trusted owner ({@link IElephantBridge#buildingbridges$isTrustedPlayer}) — it recognises
 *       its owner sneaking up, even at point-blank range.</li>
 *   <li><b>Calm — any other noisy mover</b> (non-sneaking, above the noise threshold) within
 *       {@link #SOUND_RADIUS}. Elephants are deliberately <i>less</i> sensitive than the rhino
 *       (a higher noise threshold, and sneaking players are invisible to this tier entirely —
 *       "players should be able to sneak up on them") — but unlike the rhino's light-sleeper
 *       check (which only gates the current instant), a calm wake here also applies
 *       {@link IElephantBridge#WAKE_LOCK_TICKS}, so the elephant doesn't nod straight back off
 *       the moment the noise passes.</li>
 * </ol>
 *
 * <h3>Fright reaction</h3>
 * A fright-tier wake (rather than calm) triggers {@link #triggerFright()} from {@link #stop()}:
 * a startled trumpet, then — if a calf of its own species is nearby — a full defensive
 * engagement (persists like {@link AMElephantCalfDefenseGoal}); otherwise a single startled
 * "reflex swipe" at whatever spooked it ({@link IElephantBridge#buildingbridges$queueStompReflex},
 * auto-releases after {@link IElephantBridge#STOMP_REFLEX_TICKS}). Elephants scare much more
 * easily than the rhino, which has no fright system at all — only combat (being actually hit)
 * wakes and angers it.
 */
public class AMElephantSleepGoal extends Goal {

    private static final long   NIGHT_START       = 13000L;   // dusk
    private static final long   NIGHT_END         = 23000L;   // just before dawn
    private static final double NEAR_PARENT_RANGE = 8.0D;     // calf naps within this of a sleeping adult
    private static final double SOUND_RADIUS      = 3.0D;     // calm-wake radius — less sensitive than the rhino's
    private static final double FRIGHT_RADIUS     = 3.0D;     // a sneaking player this close still startles it
    private static final double FEAR_RADIUS       = 6.0D;     // matches AM's own AvoidEntityGoal<Bee> radius
    private static final double YOUNG_THREAT_RADIUS = 16.0D;  // matches AMElephantCalfShelterGoal.THREAT_SCAN_RADIUS
    private static final double MOVE_NOISE_SQ     = 0.01D;    // (~0.1 b/tick)² — below this = "quiet"
    private static final double CALF_NEARBY_RANGE = 20.0D;    // "has a child" check for the fright reaction

    private enum Disturbance { NONE, CALM, FRIGHT }

    private final EntityElephant elephant;
    private final IElephantBridge bridge;
    private final ResourceLocation elephantTypeId;

    // The spot the elephant stopped on — pinned here so it can't drift while asleep.
    private double sleepX;
    private double sleepY;
    private double sleepZ;

    private Disturbance lastDisturbance = Disturbance.NONE;
    private LivingEntity lastFrightSource;

    public AMElephantSleepGoal(EntityElephant elephant) {
        this.elephant       = elephant;
        this.bridge         = (IElephantBridge) elephant;
        this.elephantTypeId = ForgeRegistries.ENTITY_TYPES.getKey(elephant.getType());
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** Safe to be asleep right now, ignoring time-of-day (shared by adult night-doze + calf-near-adult). */
    private boolean isRestable() {
        if (bridge.buildingbridges$hasWakeLock()) return false;         // recently disturbed → stay awake
        if (elephant.getTarget() != null) return false;                 // in combat → awake
        if (!elephant.getPassengers().isEmpty()) return false;          // being ridden → awake
        if (elephant.getControllingVillager() != null) return false;    // trader-mounted → awake
        return elephant.onGround() && !elephant.isInWaterOrBubble();    // not mid-jump / swimming
    }

    /** Adult night doze: restable and inside the night window. */
    private boolean canSleep() {
        if (!isRestable()) return false;
        long dayTime = elephant.level().getDayTime() % 24000L;
        return dayTime > NIGHT_START && dayTime < NIGHT_END;
    }

    /** The {@code /sleep} debug command stamped a forced-sleep deadline into persistent data. */
    private boolean isForcedSleep() {
        return elephant.getPersistentData().getLong(SleepDebugCommands.FORCE_SLEEP_KEY)
                > elephant.level().getGameTime();
    }

    /** The {@code /wake} debug command stamped a forced-wake deadline — overrides everything, incl. the natural cycle. */
    private boolean isForcedWake() {
        return elephant.getPersistentData().getLong(SleepDebugCommands.FORCE_WAKE_KEY)
                > elephant.level().getGameTime();
    }

    /** True if an adult elephant within {@link #NEAR_PARENT_RANGE} is already asleep (calf cue). */
    private boolean hasNearbySleepingAdult() {
        List<EntityElephant> adults = elephant.level().getEntitiesOfClass(
                EntityElephant.class,
                elephant.getBoundingBox().inflate(NEAR_PARENT_RANGE),
                other -> other != elephant
                        && !other.isBaby()
                        && ((IElephantBridge) other).buildingbridges$isSleeping());
        return !adults.isEmpty();
    }

    /** Worst disturbance tier around the elephant itself, and (for an adult) any calf napping nearby. */
    private Disturbance classifyDisturbance() {
        Disturbance self = classifyAround(elephant);
        if (self == Disturbance.FRIGHT) return Disturbance.FRIGHT;
        Disturbance worst = self;
        if (!elephant.isBaby()) {
            for (EntityElephant calf : nearbySleepingCueCalves()) {
                Disturbance near = classifyAround(calf);
                if (near == Disturbance.FRIGHT) return Disturbance.FRIGHT;
                if (near == Disturbance.CALM) worst = Disturbance.CALM;
            }
        }
        return worst;
    }

    /** Classifies the disturbance tier within scan range of {@code center} (self or a nearby calf). */
    private Disturbance classifyAround(LivingEntity center) {
        EcosystemSpec spec = elephantTypeId != null ? EcosystemLoader.get(elephantTypeId) : null;

        if (spec != null && !spec.fears.isEmpty()) {
            List<LivingEntity> feared = center.level().getEntitiesOfClass(LivingEntity.class,
                    center.getBoundingBox().inflate(FEAR_RADIUS),
                    e -> e.isAlive() && spec.isFear(e.getType()));
            if (!feared.isEmpty()) {
                lastFrightSource = feared.get(0);
                return Disturbance.FRIGHT;
            }
        }

        // young_threats near a napping CALF (not the general fears list) — see class javadoc.
        // Scoped to `center == elephant` (this goal's own entity) rather than folding into the
        // nearby-calf scan below: young_threats is a baby-scoped list by design, and the trust
        // check inside buildingbridges$isYoungThreat is bound to this goal's own elephant, so it
        // only answers correctly for that elephant's own trust state, not an arbitrary nearby calf.
        if (center == elephant && elephant.isBaby() && spec != null && !spec.youngThreats.isEmpty()) {
            List<LivingEntity> threats = center.level().getEntitiesOfClass(LivingEntity.class,
                    center.getBoundingBox().inflate(YOUNG_THREAT_RADIUS),
                    e -> e.isAlive() && bridge.buildingbridges$isYoungThreat(e, spec));
            if (!threats.isEmpty()) {
                lastFrightSource = threats.get(0);
                return Disturbance.FRIGHT;
            }
        }

        List<Player> tooClose = center.level().getEntitiesOfClass(Player.class,
                center.getBoundingBox().inflate(FRIGHT_RADIUS),
                p -> p.isShiftKeyDown() && !bridge.buildingbridges$isTrustedPlayer(p));
        if (!tooClose.isEmpty()) {
            lastFrightSource = tooClose.get(0);
            return Disturbance.FRIGHT;
        }

        // Symbiotes (elephant.json's sparrow/finch/crow — oxpecker-style groomers) are exempted
        // from this CALM tier only: a bird perched on/grooming the elephant moves plenty (hops,
        // wingbeats) but isn't a disturbance worth waking for. FRIGHT tiers above are untouched —
        // a symbiote is never a feared species anyway, so this can't mask a real fright cue.
        List<LivingEntity> noisy = center.level().getEntitiesOfClass(LivingEntity.class,
                center.getBoundingBox().inflate(SOUND_RADIUS),
                e -> e != elephant && !(e instanceof EntityElephant)
                        && !(spec != null && spec.isSymbiote(e.getType())) && isNoisy(e));
        if (!noisy.isEmpty()) return Disturbance.CALM;

        return Disturbance.NONE;
    }

    /** Any mover above {@link #MOVE_NOISE_SQ} — a sneaking player is always "quiet" at this (calm) tier. */
    private boolean isNoisy(LivingEntity e) {
        if (e instanceof Player p && p.isShiftKeyDown()) return false;
        return e.getDeltaMovement().horizontalDistanceSqr() > MOVE_NOISE_SQ;
    }

    /** Baby elephants napping within {@link #NEAR_PARENT_RANGE} of this (adult) elephant. */
    private List<EntityElephant> nearbySleepingCueCalves() {
        return elephant.level().getEntitiesOfClass(
                EntityElephant.class,
                elephant.getBoundingBox().inflate(NEAR_PARENT_RANGE),
                other -> other != elephant && other.isBaby());
    }

    @Override
    public boolean canUse() {
        if (isForcedWake()) return false;
        if (isForcedSleep()) return isRestable() && classifyDisturbance() == Disturbance.NONE;
        boolean wantsSleep;
        if (elephant.isBaby()) {
            wantsSleep = isRestable() && hasNearbySleepingAdult();
        } else {
            if (elephant.xxa != 0.0F || elephant.yya != 0.0F || elephant.zza != 0.0F) return false;
            wantsSleep = canSleep() || bridge.buildingbridges$isSleeping();
        }
        return wantsSleep && classifyDisturbance() == Disturbance.NONE;
    }

    @Override
    public boolean canContinueToUse() {
        if (isForcedWake()) return false;
        Disturbance d = classifyDisturbance();
        if (d != Disturbance.NONE) {
            lastDisturbance = d;
            if (d == Disturbance.CALM) {
                bridge.buildingbridges$setWakeLock(IElephantBridge.WAKE_LOCK_TICKS);
            }
            return false;
        }
        if (isForcedSleep()) return isRestable();
        if (elephant.isBaby()) return isRestable() && hasNearbySleepingAdult();
        return canSleep();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        bridge.buildingbridges$setSleeping(true);
        lastDisturbance = Disturbance.NONE;
        this.sleepX = elephant.getX();
        this.sleepY = elephant.getY();
        this.sleepZ = elephant.getZ();
        elephant.setJumping(false);
        elephant.getNavigation().stop();
        elephant.getMoveControl().setWantedPosition(sleepX, sleepY, sleepZ, 0.0);
    }

    @Override
    public void tick() {
        // Hold the elephant on its sleep spot — AM's wander/native pathing must not move it.
        // (The mixin's own tick-TAIL lock additionally pins position + rotation against any
        // external push, since a sleeping elephant must be fully immovable.)
        elephant.setJumping(false);
        elephant.getNavigation().stop();
        elephant.getMoveControl().setWantedPosition(sleepX, sleepY, sleepZ, 0.0);
        Vec3 dm = elephant.getDeltaMovement();
        if (dm.x * dm.x + dm.z * dm.z > 1.0E-4D) {
            elephant.setDeltaMovement(0.0D, dm.y, 0.0D);
        }
    }

    @Override
    public void stop() {
        bridge.buildingbridges$setSleeping(false);
        if (lastDisturbance == Disturbance.FRIGHT && !elephant.isBaby()) {
            triggerFright();
        }
        lastDisturbance = Disturbance.NONE;
        lastFrightSource = null;
    }

    /**
     * Startled reaction to a fright-tier wake: trumpet, then a queued stomp. Elephants scare
     * much more easily than the rhino (which has no fright system — only an actual hit wakes
     * and angers it): a bee wandering close, or a player sneaking within {@link #FRIGHT_RADIUS},
     * is enough. If the elephant has a calf of its own species nearby, it commits to a full
     * defensive engagement; otherwise this is a single reflexive swipe that releases itself.
     */
    private void triggerFright() {
        LivingEntity source = lastFrightSource;
        bridge.buildingbridges$setWakeLock(IElephantBridge.FRIGHT_WAKE_LOCK_TICKS);
        if (elephant.getAnimation() == EntityElephant.NO_ANIMATION) {
            elephant.setAnimation(EntityElephant.ANIMATION_TRUMPET_1);
        }
        if (source == null || !source.isAlive()) return;

        EntityType<?> ownType = elephant.getType();
        boolean hasCalfNearby = !elephant.level().getEntitiesOfClass(EntityElephant.class,
                elephant.getBoundingBox().inflate(CALF_NEARBY_RANGE, 6.0, CALF_NEARBY_RANGE),
                calf -> calf.isBaby() && calf.getType() == ownType).isEmpty();

        if (hasCalfNearby) {
            elephant.setTarget(source); // protecting young — persists, same as AMElephantCalfDefenseGoal
        } else {
            bridge.buildingbridges$queueStompReflex(source); // startled solo swipe, auto-releases
        }
    }
}
