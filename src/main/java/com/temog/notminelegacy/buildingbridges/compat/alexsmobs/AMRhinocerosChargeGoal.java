package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.AdvancedPathNavigate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Phase 2 of the rhino charge — the run, ported from Naturalist's
 * {@code RhinoChargeGoal} onto AM's {@link EntityRhinoceros}.
 *
 * <p>Fires when {@link AMRhinocerosPrepareChargeGoal} has wound the shared
 * {@code chargeCooldown} timer down to 0. Unlike the previous implementation this goal is
 * fully self-contained — it deals its OWN damage and knockback rather than delegating to
 * AM's {@code doHurtTarget}, which only sets an animation and deals nothing.
 *
 * <h3>Movement — AM's navigator, not raw vanilla {@code Path}/{@code moveTo}</h3>
 * Naturalist's own {@code RhinoChargeGoal} drives movement with plain vanilla
 * {@code navigation.createPath(...)} + {@code navigation.moveTo(Path, double)}, which works
 * there because Naturalist's Rhino uses a plain {@code GroundPathNavigation}. AM's rhino does
 * NOT — {@code EntityRhinoceros.createNavigation()} returns Citadel's
 * {@link AdvancedPathNavigate} (async, job-queue-based pathfinding: {@code moveTo(Path, double)}
 * on it re-wraps the path into a brand-new object via an internal {@code convertPath()}, so a
 * goal's own {@code Path} reference — and any {@code path.isDone()} check on it — silently goes
 * stale and never reflects the navigator's real progress). Copying Naturalist's call pattern
 * 1:1 was the original "charge never actually moves" bug. The fix: drive movement through AM's
 * OWN native request API instead — {@link AdvancedPathNavigate#moveToLivingEntity} — which
 * funnels into the very same async {@code moveToXYZ} that AM's stock (vanilla)
 * {@code MeleeAttackGoal} chase reaches via {@code moveTo(Entity, double)}, so it's proven to
 * move this navigator in ordinary AM gameplay. It's idempotent (a no-op re-request unless the
 * target has moved to a new block), so it's safe to call every tick — no manual re-steer
 * interval needed. Path-completion is read from the navigator's own {@code isDone()} rather than
 * a locally-held {@code Path}, for the same reason. Every other part of the charge (timing, hit
 * detection, knockback, termination conditions) still follows Naturalist's design exactly.
 *
 * <p><b>Second half of the same bug (the one that survived the movement rewrite above):</b>
 * this goal's {@link #canUse()} used to gate the charge on
 * {@code navigation.createPath(target, 0) != null}. On this async navigator {@code createPath}
 * is hard-coded to return {@code null}, so that gate was <em>never</em> satisfiable and the
 * charge goal could never even start — the rhino wound up forever and never launched, regardless
 * of how movement was driven. That veto is now removed; see {@link #canUse()} for the full note.
 *
 * <p>Per tick:
 * <ol>
 *   <li>Re-request the path toward the (possibly moving) target — cheap/no-op unless it has
 *       moved to a new block, so the charge tracks rather than blasting past a stale position.</li>
 *   <li>Jump when horizontally blocked (Naturalist parity) instead of stunning — the rhino
 *       ploughs over low obstacles rather than freezing on the first block ahead.</li>
 *   <li>Gallop footstep sound + trailing dust cloud + trample fragile terrain underfoot
 *       (all exact Naturalist parity — see below).</li>
 *   <li>Sweep the bounding box for collateral victims → real {@code hurt} + forward knockback,
 *       and — the moment the run closes to {@link IRhinocerosBridge#MELEE_RANGE} of the actual
 *       target — deliver a decisive ram to it and end the charge (its release point; also fires
 *       instantly if the target rushes in, so the rhino rams and disengages instead of
 *       overshooting). A shield-blocked hit stuns the rhino instead (Naturalist parity, adapted
 *       — see {@link #tryToHurt()}).</li>
 * </ol>
 *
 * <h3>Sound/particle/terrain parity with Naturalist</h3>
 * Every one of these was cross-checked against Naturalist's actual decompiled
 * {@code RhinoChargeGoal}/{@code Rhino.blockedByShield}, including resolving the SRG field
 * references in that jar to real names via Mojang's official mappings (not guessed):
 * <ul>
 *   <li>{@code SoundEvents.HOGLIN_STEP} (was SRG {@code f_11963_}) — every 2 ticks during the
 *       charge, volume 0.5, {@code getVoicePitch()}. The galloping footstep.</li>
 *   <li>{@code ParticleTypes.CAMPFIRE_COSY_SMOKE} (was {@code f_123777_}) — 5/tick, small
 *       spread, low speed. The dust trail kicked up by the charge.</li>
 *   <li>Terrain trample: blocks tagged {@code naturalist:rhino_charge_breakable} (crops,
 *       flowers, grass, ferns) within the inflated hitbox are destroyed, gated on the
 *       {@code mobGriefing} game rule — exact Naturalist logic, tag works whether or not
 *       Naturalist itself is loaded (empty/no-match if absent, same as this project's other
 *       tag-based soft integrations).</li>
 *   <li>{@code SoundEvents.RAVAGER_STUNNED} (was {@code f_12362_}) + a stun, when a ram is
 *       shield-blocked. In real Naturalist this is vanilla {@code Mob.blockedByShield}, which
 *       only ever fires from the rhino's *regular* melee (vanilla {@code doHurtTarget} flow) —
 *       the charge's own custom {@code tryToHurt} bypasses that vanilla hook entirely, on both
 *       Naturalist's rhino and this one. Ported the stun reaction onto the charge's own hit
 *       instead, since that's the integration point this bridge actually controls and it fits
 *       the charge thematically at least as well (a shield stops a charging rhino in its
 *       tracks) — a deliberate, documented adaptation, not an oversight.</li>
 * </ul>
 * The "dizzy stars" particle while stunned ({@code ParticleTypes.ENTITY_EFFECT}, grey tint,
 * 1-in-6 chance/tick) lives in {@code AMRhinocerosBridgeMixin}'s tick injection instead of here,
 * since stun is general entity state, not specific to this goal being active.
 *
 * <h3>Termination</h3>
 * The charge ends on any of: hitting the target, the path completing, a
 * {@link #MAX_CHARGE_TICKS} timeout (prevents an endless chase of a fleeing target), the
 * target dying, or a stun. On stop, {@code chargeCooldown} is reset to
 * {@link IRhinocerosBridge#WINDUP_TICKS} so the wind-up cycle restarts.
 *
 * <h3>Future hooks</h3>
 * The AM potion-horn graft remains a documented TODO; not required for the core charge to work.
 */
public class AMRhinocerosChargeGoal extends Goal {

    /** Hard cap on charge duration so a fleeing target can't be chased forever. */
    private static final int    MAX_CHARGE_TICKS = 60;
    /** How far past the bounding box to sweep for ram victims. */
    private static final double HIT_INFLATE      = 0.2;
    /** Same inflate Naturalist uses for the terrain-trample sweep. */
    private static final double TRAMPLE_INFLATE  = 0.2;

    // ── Calf avoidance (don't bulldoze your own young) ────────────────────────────
    /** Perpendicular half-width of the charge corridor: a calf closer than this to the charge line is "in the way". */
    private static final double CALF_CORRIDOR   = 1.6;
    /** How far to the clear side of a blocking calf the detour waypoint is placed. */
    private static final double CALF_CLEARANCE  = 2.6;
    /** Only calves ahead within this run-distance are steered around (no point avoiding one behind or past the target). */
    private static final double CALF_LOOKAHEAD  = 8.0;
    /**
     * Our OWN breakable tag ({@code data/buildingbridges/tags/blocks/rhino_charge_breakable.json}),
     * NOT Naturalist's. It ships the weak-plant set itself (crops, flowers, grass, ferns, dead bush,
     * berry bushes, sugar cane) AND unions in {@code #naturalist:rhino_charge_breakable} when present
     * ({@code required:false}). This makes the charge trample fragile terrain even when Naturalist
     * isn't loaded — the bridge mixin is guarded on {@code alexsmobs} alone, so the charge can run
     * without Naturalist, and previously that meant an empty tag and no block-breaking at all.
     */
    private static final TagKey<Block> CHARGE_BREAKABLE =
        TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "rhino_charge_breakable"));

    /**
     * {@code data/buildingbridges/tags/entity_types/rhino_charge_stopper.json} — species too big to
     * plough through (Wither, Ender Dragon, Naturalist's Elephant, ...). A charge that collaterally
     * collides with one of these ends immediately, same as reaching the actual target — the rhino
     * still gores it once (see {@link #tryToHurt()}) but doesn't try to run straight through.
     */
    private static final TagKey<EntityType<?>> CHARGE_STOPPER =
        TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("buildingbridges", "rhino_charge_stopper"));

    private final EntityRhinoceros rhino;
    private final AdvancedPathNavigate navigation;
    private final IRhinocerosBridge bridge;
    private final double speed;

    private int chargeTick;
    private boolean hitTarget;
    // Entities struck this charge — each is hit at most once per run.
    private final Set<Integer> hitIds = new HashSet<>();

    public AMRhinocerosChargeGoal(EntityRhinoceros rhino, double speed) {
        this.rhino = rhino;
        this.navigation = (AdvancedPathNavigate) rhino.getNavigation();
        this.bridge = (IRhinocerosBridge) rhino;
        this.speed = speed;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (bridge.buildingbridges$isStunned()) return false;
        // The wind-up must be fully spent (timer at 0) before the charge fires.
        if (bridge.buildingbridges$getChargeCooldown() > 0) return false;

        LivingEntity target = rhino.getTarget();
        if (target != null && target.isAlive()
                && !(target instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p))
                && isWithinYRange(target)
                && rhino.distanceTo(target) > IRhinocerosBridge.MELEE_RANGE
                && rhino.hasLineOfSight(target)) {
            // Commit to the charge. The distance gate above means a target that has already
            // closed to melee range never triggers a charge — it gets AM's native slash instead
            // (mirrors the wind-up's own MELEE_RANGE gate; the two stay in lock-step).
            //
            // ⚠ DO NOT gate this on `navigation.createPath(target, 0) != null`. AM's rhino
            // navigates with Citadel's async AdvancedPathNavigate, whose createPath(BlockPos,int)
            // is HARD-CODED to `return null` — it has no synchronous path creation at all (every
            // path is computed off-thread via moveToXYZ/moveToLivingEntity). A `createPath != null`
            // pre-check therefore ALWAYS evaluates false on this navigator, which vetoed EVERY
            // charge and pinned the rhino in an endless wind-up loop (facing the target, foot-
            // scraping, never launching — the "charges never move" bug). Verified against the
            // decompiled Citadel jar; this is a hard fact of the navigator, not a timing quirk.
            //
            // Reachability is instead approximated by the line-of-sight + Y-range checks above
            // (you charge what you can see); a genuinely unreachable target self-corrects via the
            // MAX_CHARGE_TICKS timeout in canContinueToUse(). The actual movement is driven by
            // AdvancedPathNavigate#moveToLivingEntity in start()/tick() (see class javadoc).
            return true;
        }

        // Wind-up finished (cooldown == 0) but the charge cannot launch this eval (no /
        // trusted / occluded / out-of-Y-range target). Re-arm the wind-up timer so the rhino
        // re-tells and retries next cycle, rather than the timer freezing at 0 and later
        // firing a charge with no wind-up. This runs AFTER PrepareChargeGoal's canUse in
        // the start pass (ChargeGoal is inserted second at the same priority), so it never
        // blocks a charge that COULD launch — it only recovers from the stuck-at-0 state.
        bridge.buildingbridges$setChargeCooldown(IRhinocerosBridge.WINDUP_TICKS);
        return false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        // The charge must sweep for ram hits, re-steer, and check obstacles EVERY tick.
        // Without this, a running goal's tick() only fires on even server ticks (half
        // rate) — at charge speed the rhino travels ~1 block between sweeps and can skip
        // straight past a victim, re-creating the "sometimes doesn't hit" bug.
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return bridge.buildingbridges$isCharging()
            && !bridge.buildingbridges$isStunned()
            && !hitTarget
            && chargeTick < MAX_CHARGE_TICKS
            && !navigation.isDone()
            && rhino.getTarget() != null
            && rhino.getTarget().isAlive();
    }

    @Override
    public void start() {
        bridge.buildingbridges$setCharging(true);
        chargeTick = 0;
        hitTarget = false;
        hitIds.clear();
        LivingEntity target = rhino.getTarget();
        if (target != null) {
            driveCharge(target);
        }
    }

    @Override
    public void tick() {
        chargeTick++;
        LivingEntity target = rhino.getTarget();
        if (target != null) {
            rhino.getLookControl().setLookAt(target, 30.0F, 30.0F);
            // Re-request toward the live target position every tick so a moving target is
            // tracked — cheap: AM's own navigator only actually kicks off a new async path
            // job when the destination block changes, otherwise this just returns the
            // in-flight/already-following job untouched. driveCharge() bends this around any
            // of the rhino's own calves caught in the charge corridor (see below).
            driveCharge(target);
        }

        // Jump over obstacles rather than stunning on them (Naturalist parity). The rhino's
        // 1.1 step-height clears single steps automatically; this handles taller blocks.
        if (rhino.horizontalCollision && rhino.onGround()) {
            rhino.getJumpControl().jump();
        }

        trampleTerrain();

        // Dust trail — server-side only, matches Naturalist's own ServerLevel-only send.
        if (!rhino.level().isClientSide() && rhino.level() instanceof ServerLevel serverLevel) {
            double spread = rhino.getBbWidth() / 4.0;
            serverLevel.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                rhino.getX(), rhino.getY(), rhino.getZ(), 5, spread, 0.0, spread, 0.01);
        }

        // Galloping footstep — every other tick, matches Naturalist's own cadence exactly.
        if (rhino.level().getGameTime() % 2L == 0L) {
            rhino.playSound(SoundEvents.HOGLIN_STEP, 0.5F, rhino.getVoicePitch());
        }

        tryToHurt();
    }

    // ── Movement: charge the target, but arc around the rhino's own calves ────────

    /**
     * Drives the charge toward {@code target}, bending the path around any of the rhino's own
     * calves caught in the charge corridor so a charging parent never bulldozes its young.
     *
     * <p>When the lane to the target is clear it's the normal direct chase
     * ({@link AdvancedPathNavigate#moveToLivingEntity}). When a calf sits in the corridor ahead
     * (see {@link #findBlockingCalf}), the navigator is instead aimed at a waypoint beside that
     * calf ({@link #sidestepAround}) via {@link AdvancedPathNavigate#moveToXYZ} — the position-based
     * sibling of the entity chase, funnelling into the same async {@code moveToXYZ} job that
     * {@code moveToLivingEntity} uses, so it's proven to move this navigator. Re-evaluated every
     * tick, so the rhino curves out around the calf and straightens back onto the target the moment
     * it's past — the charge still connects, it just doesn't run its baby over to get there. Calves
     * were already immune to the ram's collateral sweep (it spares {@code Animal}s); this keeps the
     * horn from even shoving them aside on the way through.
     */
    private void driveCharge(LivingEntity target) {
        EntityRhinoceros calf = findBlockingCalf(target);
        if (calf == null) {
            navigation.moveToLivingEntity(target, speed);
        } else {
            Vec3 detour = sidestepAround(calf, target);
            navigation.moveToXYZ(detour.x, detour.y, detour.z, speed);
        }
    }

    /**
     * Finds the nearest of the rhino's own calves standing in the charge corridor — ahead of the
     * rhino, no further than the target, and within {@link #CALF_CORRIDOR} of the straight charge
     * line. Returns {@code null} when the lane is clear. Scoped to baby {@code EntityRhinoceros} of
     * the rhino's own type: this is specifically about a rhino not trampling its young, not general
     * pathing.
     */
    private EntityRhinoceros findBlockingCalf(LivingEntity target) {
        double dirX = target.getX() - rhino.getX();
        double dirZ = target.getZ() - rhino.getZ();
        double len  = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1.0E-4) return null;
        dirX /= len; dirZ /= len;

        List<EntityRhinoceros> calves = rhino.level().getEntitiesOfClass(
            EntityRhinoceros.class,
            rhino.getBoundingBox().inflate(CALF_LOOKAHEAD),
            c -> c.isBaby() && c.isAlive() && c.getType() == rhino.getType());

        EntityRhinoceros nearest = null;
        double nearestAlong = Double.MAX_VALUE;
        double maxAlong = Math.min(len, CALF_LOOKAHEAD);
        for (EntityRhinoceros c : calves) {
            double dx = c.getX() - rhino.getX();
            double dz = c.getZ() - rhino.getZ();
            double along = dx * dirX + dz * dirZ;                 // projection onto the charge line
            if (along <= 0.3 || along > maxAlong) continue;       // behind, underfoot, or past the target
            double perp = Math.abs(dx * -dirZ + dz * dirX);       // perpendicular offset from the line
            if (perp > CALF_CORRIDOR) continue;                   // off to the side — not in the way
            if (along < nearestAlong) { nearestAlong = along; nearest = c; }
        }
        return nearest;
    }

    /**
     * Computes a waypoint beside {@code calf} on the side away from where it sits relative to the
     * charge line, so aiming the run there carries the rhino wide around the calf rather than
     * through it. A calf dead-centre on the line defaults to a consistent side.
     */
    private Vec3 sidestepAround(EntityRhinoceros calf, LivingEntity target) {
        double dirX = target.getX() - rhino.getX();
        double dirZ = target.getZ() - rhino.getZ();
        double len  = Math.sqrt(dirX * dirX + dirZ * dirZ);
        dirX /= len; dirZ /= len;
        double perpX = -dirZ, perpZ = dirX;                       // left-hand unit perpendicular

        // Which side of the line is the calf on? Steer to the OPPOSITE side to pass it wide.
        double side = (calf.getX() - rhino.getX()) * perpX + (calf.getZ() - rhino.getZ()) * perpZ;
        double sign = side >= 0 ? -1.0 : 1.0;                     // calf on the left → veer right, and vice versa

        double wx = calf.getX() + perpX * CALF_CLEARANCE * sign;
        double wz = calf.getZ() + perpZ * CALF_CLEARANCE * sign;
        return new Vec3(wx, calf.getY(), wz);
    }

    /**
     * Tramples fragile terrain underfoot — exact Naturalist parity ({@code RhinoChargeGoal}'s
     * own {@code mobGriefing}-gated block-breaking sweep over {@code rhino_charge_breakable}).
     */
    private void trampleTerrain() {
        if (!rhino.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;

        AABB box = rhino.getBoundingBox().inflate(TRAMPLE_INFLATE);
        BlockPos.betweenClosedStream(
                Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))
            .forEach(pos -> {
                BlockState state = rhino.level().getBlockState(pos);
                if (state.is(CHARGE_BREAKABLE)) {
                    rhino.level().destroyBlock(pos.immutable(), true, rhino);
                }
            });
    }

    @Override
    public void stop() {
        bridge.buildingbridges$setCharging(false);
        // Reset the shared timer to the full wind-up so PrepareCharge re-arms for the next run.
        bridge.buildingbridges$setChargeCooldown(IRhinocerosBridge.WINDUP_TICKS);
        rhino.getNavigation().stop();
        hitIds.clear();
    }

    // ── Damage ──────────────────────────────────────────────────────────────────

    /**
     * Resolves the charge's damage each tick, in two parts:
     * <ol>
     *   <li><b>Collateral</b> — anything the rhino physically runs through (tight bounding-box
     *       sweep) gets gored: the target always, bystanders only if they aren't passive Animals
     *       (mirrors AM's own charge, which spares livestock/calves/pets).</li>
     *   <li><b>Decisive target connect</b> — the moment the charge closes to
     *       {@link IRhinocerosBridge#MELEE_RANGE} of the actual target, the target is rammed and
     *       the charge ends (via {@code hitTarget} → {@link #canContinueToUse()}). This is the
     *       charge's release point: a charging rhino's horn catches the target just before
     *       contact, and — crucially — a target that <em>rushes in</em> to melee range during the
     *       charge triggers this immediately, so the rhino rams and disengages rather than
     *       overshooting. Without it a blanket "release at melee range" would stop the run a
     *       block short of the bounding-box sweep and the ram would never land.</li>
     * </ol>
     * Both paths funnel through {@link #ram(LivingEntity)}; {@code hitIds} guarantees each victim
     * is struck at most once per charge, so the target can't be double-hit by both paths.
     * AM's {@code doHurtTarget} is deliberately NOT used — it only triggers an animation and deals
     * no damage, which was the root cause of the original "sometimes hits" bug.
     */
    private void tryToHurt() {
        final LivingEntity target = rhino.getTarget();

        // (1) Collateral sweep — the tight bounding box catches whatever the rhino ploughs through.
        List<LivingEntity> nearby = rhino.level().getEntitiesOfClass(
            LivingEntity.class,
            rhino.getBoundingBox().inflate(HIT_INFLATE),
            e -> e != rhino && e.isAlive()
                && !hitIds.contains(e.getId())
                && !(e instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p))  // never gore trusted players
                // The actual charge target is always rammable (even another rhino, so the
                // charge can connect and end). Bystanders only take collateral if they are
                // NOT passive animals — mirroring AM's own charge, which spares Animals — so
                // a charge through a farm doesn't gore livestock, calves, or tamed pets.
                && (e == target || !(e instanceof Animal)));

        for (LivingEntity victim : nearby) {
            ram(victim);
            // Ending the charge here on the real target is the normal release point (see class
            // javadoc). Ending it on a CHARGE_STOPPER-tagged bystander is new: something that big
            // stops the run cold instead of being ploughed through, mirroring how the target itself
            // ends the charge on contact.
            if (victim == target || victim.getType().is(CHARGE_STOPPER)) hitTarget = true;
        }

        // (2) Decisive target connect / release at melee range — see method javadoc.
        if (target != null && !hitTarget && !hitIds.contains(target.getId())
                && !(target instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p))
                && rhino.distanceTo(target) <= IRhinocerosBridge.MELEE_RANGE) {
            ram(target);
            hitTarget = true;
        }
    }

    /**
     * Applies one ram to a single victim — a real {@code hurt}, the horn potion (if coated),
     * forward knockback along the live charge line, the swing animation, and a shield-block
     * stun. Mirrors Naturalist's {@code RhinoChargeGoal.tryToHurt} per-victim logic. Records the
     * victim in {@code hitIds} so it is never struck twice in one charge.
     */
    private void ram(LivingEntity victim) {
        hitIds.add(victim.getId());

        DamageSource src = rhino.damageSources().mobAttack(rhino);
        // Computed BEFORE hurt()/the potion so both can be gated on it — a shield block should
        // reduce the damage (vanilla's own blocking already zeroes/shrinks it inside hurt()) and
        // skip the horn-potion effect entirely, while still stunning the rhino (below).
        boolean blocked = victim.isDamageSourceBlocked(src);
        victim.hurt(src, (float) rhino.getAttributeValue(Attributes.ATTACK_DAMAGE));

        // Potion-horn: if a player has coated the rhino's horn with a potion, the ram
        // delivers that effect too — full parity with AM's native slash attack. Never applied
        // on a blocked hit (a shield stops the effect along with the damage).
        if (!blocked) {
            applyHornPotion(victim);
        }

        // Forward knockback: knockback(strength, x, z) pushes AWAY from (x, z), so
        // passing (rhino - victim) sends the victim forward along the charge vector.
        // Direction is recomputed per-hit from live positions (never stale).
        Vec3 dir = new Vec3(rhino.getX() - victim.getX(), 0.0, rhino.getZ() - victim.getZ()).normalize();
        float kbSpeed  = Mth.clamp(rhino.getSpeed() * 1.65F, 0.2F, 3.0F);
        float shieldMod = blocked ? 0.5F : 1.0F;
        victim.knockback(shieldMod * kbSpeed * 2.0, dir.x, dir.z);
        // A little lift, scaled by the victim's knockback resistance (Naturalist parity).
        double kbRes = Math.max(0.0, 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        victim.setDeltaMovement(victim.getDeltaMovement().add(0.0, 0.4 * kbRes, 0.0));

        rhino.swing(InteractionHand.MAIN_HAND);

        // Shield block stops the rhino cold — Naturalist parity for
        // Mob.blockedByShield (RAVAGER_STUNNED + a stun), adapted onto the charge's own
        // hit path since that's the integration point this bridge controls (see class
        // javadoc for why Naturalist's own trigger point doesn't carry over directly).
        if (blocked) {
            bridge.buildingbridges$triggerStun(IRhinocerosBridge.STUN_TICKS);
        }
    }

    /**
     * Applies AM's horn-coated potion effect to a rammed victim — the potion half of
     * {@code EntityRhinoceros.attackWithPotion}. The damage was already dealt above, so we
     * replicate only the effect-application + horn wear-off, using AM's PUBLIC accessors
     * (no {@code @Shadow}/AT needed — only {@code attackWithPotion} itself is private).
     *
     * <p>No-op unless a player has coated the horn (right-click with a potion). The
     * {@code !hasEffect} guard means it never double-increments the wear-off counter when
     * AM's own tick-slash lands the same effect on the same victim — whichever applies it
     * first, the other is a no-op, so the horn wears off at the same 15–20-hit rate as AM.
     */
    private void applyHornPotion(LivingEntity victim) {
        if (rhino.getAppliedPotionId().isEmpty()) return;   // horn not coated

        MobEffect potion = rhino.getPotionEffect();
        if (potion != null) {
            MobEffectInstance instance =
                new MobEffectInstance(potion, rhino.getPotionDuration(), rhino.getPotionLevel());
            if (!victim.hasEffect(potion) && victim.addEffect(instance)) {
                rhino.setInflictedCount(rhino.getInflictedCount() + 1);
            }
        }
        // Horn wears off after 15–20 inflictions (exact parity with AM's attackWithPotion).
        if (rhino.getInflictedCount() > 15 && rhino.getRandom().nextInt(3) == 0
                || rhino.getInflictedCount() > 20) {
            rhino.resetPotion();
        }
    }

    private boolean isWithinYRange(LivingEntity target) {
        return Math.abs(target.getY() - rhino.getY()) < 4.0;
    }
}
