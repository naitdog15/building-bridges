package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.AdvancedPathNavigate;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.List;

/**
 * Close-range melee for AM's {@link EntityRhinoceros} — a self-contained port of Naturalist's
 * {@code RhinoMeleeAttackGoal} that <b>owns its own damage</b> instead of trusting AM's native
 * melee. This REPLACES AM's stock {@code MeleeAttackGoal} (removed in
 * {@code AMRhinocerosBridgeMixin.bb$addChargeGoals}).
 *
 * <h3>Why AM's native melee had to go</h3>
 * AM's rhino is {@code sized(2.3, 2.4)}. Its melee is entirely in {@code EntityRhinoceros.tick()}:
 * it sets the SLASH/FLING <em>animation</em> whenever a target is within {@code bbWidth + 3.0}
 * (≈ 5.3 b) but only deals <em>damage</em> within {@code bbWidth + 1.5} (≈ 3.8 b) during a narrow
 * animation-frame window. On AM's Citadel async navigator ({@link AdvancedPathNavigate}), the stock
 * {@code MeleeAttackGoal} fails to reliably close that last block — its {@code createPath} pre-check
 * returns {@code null}, so it stalls at ~3.8–5.3 b, endlessly playing the slash animation while
 * never entering the tighter damage range. Symptom: <i>"the animation plays but no damage lands"</i>.
 * AM's own {@code doHurtTarget} deals nothing (it only queues the animation) — the real damage lives
 * in that tick-window it never reaches.
 *
 * <h3>What this goal does instead</h3>
 * <ul>
 *   <li><b>Chases with AM's own navigator call</b> — {@link AdvancedPathNavigate#moveToLivingEntity}
 *       every tick, the exact request that <em>does</em> move this entity (the charge relies on the
 *       same call). This closes the last block into striking range that the stock goal fumbles.</li>
 *   <li><b>Deals its own damage</b> — a real {@code hurt} + knockback on a fixed cadence when within
 *       reach, so a hit no longer depends on hitting a fragile per-frame animation window. AM's
 *       redundant tick-damage ({@code attackWithPotion} / {@code launch}) is suppressed by the
 *       bridge mixin, so there is no double-hit.</li>
 *   <li><b>Triggers AM's SLASH/FLING swing</b> via {@code doHurtTarget} purely for the visual, then
 *       lands its own damage — the animation the player already sees now actually connects.</li>
 *   <li><b>Honours the shield-block stun</b> (Naturalist {@code blockedByShield} parity) and the
 *       horn potion, exactly like the charge's ram.</li>
 * </ul>
 *
 * <h3>Range hand-off with the charge</h3>
 * Melee runs at goalSelector priority 1 (charge/prepare at 2), so within {@link #ENGAGE_RANGE} it
 * preempts the charge and owns close quarters; a target that flees past {@link #DISENGAGE_RANGE}
 * releases the goal so the charge takes back over at range. Point-blank targets that the charge's
 * own {@code MELEE_RANGE} gate excludes therefore always get a working melee.
 */
public class AMRhinocerosMeleeAttackGoal extends Goal {

    /** Engage (start chasing/attacking) a target within this range, in blocks (centre-to-centre). */
    private static final double ENGAGE_RANGE = 4.5D;
    /** Keep chasing until the target flees past this range, then release it to the charge. */
    private static final double DISENGAGE_RANGE = 5.0D;
    /**
     * Reach past the rhino's half-width at which a swing connects: {@code bbWidth + this}. Sized so
     * the reach (≈ 4.5 b) EQUALS {@link #ENGAGE_RANGE}, deliberately: it means "in engage range" and
     * "in strike range" are the same test, so the moment the goal engages a target it can hit it. The
     * hit therefore never waits on the Citadel navigator physically closing to a tighter distance (a
     * big rhino can stop a touch short of a small target) — that dependence was the whole "slash
     * animation but no damage" failure. Still a hair over AM's own tick-melee reach (bbWidth+1.5), so
     * it reads as a horn-lunge, not a hit from across the room.
     */
    private static final double ATTACK_REACH_BONUS = 2.2D;
    /** Ticks between swings — a slow, heavy attacker (vanilla MeleeAttackGoal's default cadence). */
    private static final int    ATTACK_COOLDOWN = 20;
    /** Modest push per hit: weighty, but not the charge ram's map-launching fling (keeps combat sustained). */
    private static final double MELEE_KNOCKBACK = 0.5D;
    /** AOE radius of the sweep, centred on the TARGET (not the rhino) — a horn-swipe through anything clustered around it. */
    private static final double SWEEP_RADIUS = 2.5D;

    private final EntityRhinoceros rhino;
    private final AdvancedPathNavigate navigation;
    private final IRhinocerosBridge bridge;
    private final double speed;

    private int attackCooldown;

    public AMRhinocerosMeleeAttackGoal(EntityRhinoceros rhino, double speed) {
        this.rhino = rhino;
        this.navigation = (AdvancedPathNavigate) rhino.getNavigation();
        this.bridge = (IRhinocerosBridge) rhino;
        this.speed = speed;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        // Calves don't fight; stand down while any charge phase or a stun owns the entity.
        if (rhino.isBaby()) return false;
        if (bridge.buildingbridges$isCharging()
                || bridge.buildingbridges$isPreparing()
                || bridge.buildingbridges$isStunned()) return false;

        LivingEntity target = rhino.getTarget();
        return isValidTarget(target) && rhino.distanceTo(target) <= ENGAGE_RANGE;
    }

    @Override
    public boolean canContinueToUse() {
        // A charge preempting us (target fled to range) or a stun ends the melee immediately.
        if (bridge.buildingbridges$isCharging() || bridge.buildingbridges$isStunned()) return false;

        LivingEntity target = rhino.getTarget();
        return isValidTarget(target) && rhino.distanceTo(target) <= DISENGAGE_RANGE;
    }

    private boolean isValidTarget(LivingEntity target) {
        return target != null && target.isAlive()
            && !(target instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        // Re-steer and check reach every tick so the rhino tracks a moving target and its swing
        // lands the frame it's in range (running goals otherwise tick at half rate).
        return true;
    }

    @Override
    public void start() {
        attackCooldown = 0;
        LivingEntity target = rhino.getTarget();
        if (target != null) {
            navigation.moveToLivingEntity(target, speed);
        }
    }

    @Override
    public void stop() {
        navigation.stop();
    }

    @Override
    public void tick() {
        LivingEntity target = rhino.getTarget();
        if (target == null) return;

        rhino.getLookControl().setLookAt(target, 30.0F, 30.0F);
        // Chase via AM's own async navigator request (the call proven to move this entity on the
        // Citadel navigator) — idempotent, so it's safe every tick and only re-paths when the
        // target changes block. This is the piece AM's native MeleeAttackGoal fumbles.
        navigation.moveToLivingEntity(target, speed);

        if (attackCooldown > 0) attackCooldown--;

        double reach = rhino.getBbWidth() + ATTACK_REACH_BONUS;
        if (attackCooldown <= 0 && rhino.distanceTo(target) <= reach && rhino.hasLineOfSight(target)) {
            attackCooldown = ATTACK_COOLDOWN;
            performAttack(target);
        }
    }

    /**
     * One melee swing — a "sweep" centred on the target rather than a single-victim hit: AM's
     * SLASH/FLING animation for the visual, then a real {@code hurt} + horn potion + modest
     * knockback applied to EVERY living entity caught within {@link #SWEEP_RADIUS} of the
     * target's position (the target itself always included), and a shield-block stun for parity
     * with the charge ram (and with Naturalist's {@code blockedByShield}). Passive {@link Animal}s
     * other than the target itself are spared, mirroring the charge ram's own collateral rule (so
     * a calf or livestock caught in the swing radius isn't gored). AM's own tick-melee damage is
     * suppressed by the bridge mixin, so this is the sole melee damage source — no double-hit.
     *
     * <p>The stun/shield check is evaluated ONLY against the actual target's block state — a
     * bystander in the sweep blocking (or not) doesn't itself trigger or suppress the stun, so the
     * rhino's "shield stops it cold" reaction stays tied to the thing it's actually fighting.
     */
    private void performAttack(LivingEntity target) {
        // Queue AM's own swing animation for the visual. doHurtTarget on AM's rhino ONLY sets the
        // SLASH/FLING clip and deals no damage — the damage is ours, below.
        rhino.doHurtTarget(target);

        DamageSource src = rhino.damageSources().mobAttack(rhino);
        boolean targetBlocked = target.isDamageSourceBlocked(src);

        List<LivingEntity> victims = rhino.level().getEntitiesOfClass(
            LivingEntity.class,
            target.getBoundingBox().inflate(SWEEP_RADIUS),
            e -> e.isAlive() && e != rhino
                && !(e instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p))
                && (e == target || !(e instanceof Animal)));

        for (LivingEntity victim : victims) {
            boolean victimBlocked = (victim == target) ? targetBlocked : victim.isDamageSourceBlocked(src);
            boolean hurt = victim.hurt(src, (float) rhino.getAttributeValue(Attributes.ATTACK_DAMAGE));

            if (hurt) {
                // Never applied on a blocked hit — a shield stops the effect along with the damage.
                if (!victimBlocked) {
                    applyHornPotion(victim);
                }
                // knockback(strength, x, z) pushes AWAY from (x, z); passing (rhino - victim) shoves
                // the victim directly back off the horn. A shield halves it (Naturalist parity).
                double dx = rhino.getX() - victim.getX();
                double dz = rhino.getZ() - victim.getZ();
                double kb = victimBlocked ? MELEE_KNOCKBACK * 0.5D : MELEE_KNOCKBACK;
                victim.knockback(kb, dx, dz);
            }
        }
        rhino.swing(InteractionHand.MAIN_HAND);

        // A shield-blocked swing (on the actual target) stops the rhino cold — same reaction the
        // charge ram gives (RAVAGER_STUNNED + a full stun via triggerStun), matching Naturalist's
        // blockedByShield.
        if (targetBlocked) {
            bridge.buildingbridges$triggerStun(IRhinocerosBridge.STUN_TICKS);
        }
    }

    /**
     * Applies AM's horn-coated potion to a struck victim — the potion half of
     * {@code EntityRhinoceros.attackWithPotion}, via AM's PUBLIC accessors (no {@code @Shadow}/AT).
     * No-op unless a player has coated the horn. Mirrors {@code AMRhinocerosChargeGoal.applyHornPotion}
     * so melee and charge wear the horn down at the same 15–20-hit rate; the {@code !hasEffect}
     * guard prevents double-incrementing the wear-off counter.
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
        if (rhino.getInflictedCount() > 15 && rhino.getRandom().nextInt(3) == 0
                || rhino.getInflictedCount() > 20) {
            rhino.resetPotion();
        }
    }
}
