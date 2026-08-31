package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Replaces AM's own {@code CaimanAIMelee} (grab-and-shake: holds the target for 2-300 ticks,
 * pulling it toward the caiman's jaw every tick) with a plain periodic melee bite, per explicit
 * user request: "melee attack with mouth snap animation only, no barrel roll or snatch."
 *
 * <p>Still fires a brief {@code setHeldMobId} pulse on each hit — {@code ModelCaiman}'s own
 * {@code holdProgress}-driven jaw-open pose (ramps to fully open in ~2 ticks at +2.5/tick, closes
 * in ~2 more once cleared) already exists and IS the "mouth snap" visual the user asked for; only
 * the sustained hold/shake behavior is being removed, not the animation infrastructure that
 * happens to be driven by the same field. {@link #SNAP_HOLD_TICKS} is short enough that the jaw
 * never settles into a held-open pose — it snaps and releases on every hit.
 *
 * <p>Damage-source choice (drown for tamed, mobAttack for wild) is copied verbatim from
 * {@code CaimanAIMelee.tick()} — an AM-authored distinction (likely to sidestep shield blocking
 * for a tamed defender), preserved here rather than second-guessed.
 */
public class AMCaimanPlainBiteGoal extends Goal {

    private static final int ATTACK_INTERVAL_TICKS = 20;
    private static final int SNAP_HOLD_TICKS = 3;

    private final EntityCaiman caiman;
    private int attackCooldown;
    private int snapTicksRemaining;

    public AMCaimanPlainBiteGoal(EntityCaiman caiman) {
        this.caiman = caiman;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = caiman.getTarget();
        return target != null && target.isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void stop() {
        caiman.setHeldMobId(-1);
        snapTicksRemaining = 0;
        attackCooldown = 0;
    }

    @Override
    public void tick() {
        LivingEntity target = caiman.getTarget();
        if (target == null) return;

        caiman.getNavigation().moveTo(target, 1.2D);
        caiman.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());

        if (snapTicksRemaining > 0) {
            snapTicksRemaining--;
            if (snapTicksRemaining == 0) {
                caiman.setHeldMobId(-1);
            }
        }

        if (attackCooldown > 0) {
            attackCooldown--;
            return;
        }

        double reach = (caiman.getBbWidth() + target.getBbWidth()) / 2D + 1D;
        if (caiman.distanceTo(target) > reach) {
            return;
        }

        target.hurt(
                caiman.isTame() ? caiman.damageSources().drown() : caiman.damageSources().mobAttack(caiman),
                (float) caiman.getAttributeValue(Attributes.ATTACK_DAMAGE));
        caiman.setHeldMobId(target.getId());
        snapTicksRemaining = SNAP_HOLD_TICKS;
        attackCooldown = ATTACK_INTERVAL_TICKS;
    }
}
