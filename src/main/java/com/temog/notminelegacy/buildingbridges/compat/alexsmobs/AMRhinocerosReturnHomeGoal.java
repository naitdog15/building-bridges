package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.AdvancedPathNavigate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * "Return home" — an adult rhino that has strayed from its {@linkplain
 * IRhinocerosBridge#buildingbridges$getHomeAnchor() home anchor} (its own nearest calf, or a
 * herd-mate when it has no calf) walks back to it once it has nothing better to do.
 *
 * <p>This is the other half of the calf leash. The pursuit watchdog + target-guard event stop a
 * mother chasing a threat more than {@link IRhinocerosBridge#HOME_LEASH} blocks from her calf (they
 * drop the target and block re-acquisition while she's out there); this goal is what actually brings
 * her <em>back</em> afterwards, instead of leaving her to wander off from wherever the charge ended.
 * The net effect the player sees: a rhino charges an approaching predator, then trots back to stand
 * over its calf — the calf is never abandoned blocks away.
 *
 * <h3>When it runs</h3>
 * Adult-only, and only when the rhino has <em>no</em> combat target and isn't sleeping / winding up /
 * charging / stunned — so it never interrupts a fight (it also sits at goalSelector priority 4, below
 * melee (1) and the charge (2), as a second guarantee). It engages once the rhino is farther than
 * {@link #RETURN_TRIGGER} from home and disengages once back within {@link #RETURN_SETTLE} — the gap
 * between the two is deliberate hysteresis so it doesn't flicker on/off at a single threshold, and the
 * comfortable band ({@code RETURN_SETTLE}..{@code RETURN_TRIGGER}) is wide enough that ordinary
 * grazing/wandering near the calf never trips it (a calf follows its parent on its own via AM's
 * {@code FollowParentGoal}, so in peacetime the two are already close).
 *
 * <h3>Movement</h3>
 * Drives AM's Citadel navigator through {@link AdvancedPathNavigate#moveToLivingEntity} (the call
 * proven to move this async navigator — raw vanilla {@code moveTo(x,y,z,speed)} no-ops here; see
 * {@link AMRhinocerosChargeGoal} for the full note). Because the anchor is passed as the live entity,
 * the rhino tracks a calf that is itself moving.
 */
public class AMRhinocerosReturnHomeGoal extends Goal {

    /** Farther than this from home (blocks) → start heading back. Must be below {@link IRhinocerosBridge#HOME_LEASH}. */
    private static final double RETURN_TRIGGER = 13.0;
    /** Once back within this (blocks), stop — the hysteresis floor. */
    private static final double RETURN_SETTLE  = 6.0;
    /** A purposeful trot home — a touch quicker than idle wander, far slower than a charge. */
    private static final double SPEED          = 1.15;
    /** Throttle the idle {@link #canUse()} distance check (it reads the cached anchor, so this is cheap anyway). */
    private static final int    CANUSE_INTERVAL = 10;
    /** Re-issue the move order to the live anchor position this often while returning (tracks a moving calf). */
    private static final int    REPATH_INTERVAL = 15;

    private final EntityRhinoceros rhino;
    private final AdvancedPathNavigate navigation;
    private final IRhinocerosBridge bridge;

    private LivingEntity home;
    private int canUseCooldown;
    private int repathCooldown;

    public AMRhinocerosReturnHomeGoal(EntityRhinoceros rhino) {
        this.rhino      = rhino;
        this.navigation = (AdvancedPathNavigate) rhino.getNavigation();
        this.bridge     = (IRhinocerosBridge) rhino;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (rhino.isBaby()) return false;                 // adults return home; calves follow/shelter on their own
        if (canUseCooldown-- > 0) return false;
        canUseCooldown = CANUSE_INTERVAL;

        if (rhino.getTarget() != null) return false;      // a fight comes first
        if (isBusy()) return false;

        LivingEntity anchor = bridge.buildingbridges$getHomeAnchor();
        if (anchor == null) return false;                 // lone rhino — nothing to return to
        if (rhino.distanceTo(anchor) <= RETURN_TRIGGER) return false;

        this.home = anchor;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (rhino.isBaby()) return false;
        if (rhino.getTarget() != null) return false;
        if (isBusy()) return false;

        LivingEntity anchor = bridge.buildingbridges$getHomeAnchor();
        if (anchor == null || !anchor.isAlive()) return false;
        this.home = anchor;                               // follow the live anchor (it may have been repointed)
        return rhino.distanceTo(anchor) > RETURN_SETTLE;
    }

    @Override
    public void start() {
        this.repathCooldown = 0;
    }

    @Override
    public void tick() {
        if (this.home == null) return;
        if (--repathCooldown <= 0) {
            repathCooldown = REPATH_INTERVAL;
            navigation.moveToLivingEntity(this.home, SPEED);
        }
    }

    @Override
    public void stop() {
        this.home = null;
        navigation.stop();
    }

    /** True while the rhino is doing something the return trot must not interrupt. */
    private boolean isBusy() {
        return bridge.buildingbridges$isSleeping()
            || bridge.buildingbridges$isCharging()
            || bridge.buildingbridges$isPreparing()
            || bridge.buildingbridges$isStunned();
    }
}
