package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorBaskGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorSwimMoveControl;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorSwimAnim;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ports vanilla Turtle's amphibious-reptile pattern onto Naturalist's {@code Alligator}: swaps its
 * land-oriented {@code MMPathNavigatorGround} (zero water-column pathfinding, just a zeroed water
 * malus over ground pathfinding) for vanilla's own {@link AmphibiousPathNavigation}
 * ({@link net.minecraft.world.level.pathfinder.AmphibiousNodeEvaluator}-backed real water-column
 * pathing), and its never-overridden default {@code MoveControl} for
 * {@link AlligatorSwimMoveControl} (a near-verbatim port of {@code Turtle.TurtleMoveControl}).
 *
 * <p>Deliberately reuses vanilla's own solution rather than reimplementing Alex's Mobs' proprietary
 * aquatic navigator/move-controller pair — avoids an unwanted hard dependency on Alex's Mobs being
 * installed just for Alligator to swim well. Zero new hard dependency on any mod; gated on
 * {@code naturalist} being loaded like every other Alligator bridge mixin.
 *
 * <p>Also adds an ambient basking goal ({@link AlligatorBaskGoal}, modeled on AM Crocodile's own
 * basking behavior) and tracks a smoothed 0..1 swim-progress value, both exposed to a client-side
 * animation mixin through {@link IAlligatorSwimAnim}.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator")
public abstract class NaturalistAlligatorSwimMixin extends Animal implements IAlligatorSwimAnim {

    @Unique private boolean bb$moveControlReady = false;
    @Unique private float bb$swimProgress = 0f;
    @Unique private boolean bb$basking = false;
    @Unique private int bb$baskingTimer = 0;
    @Unique private int bb$swimTimer = -1000;

    protected NaturalistAlligatorSwimMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // ================================================================
    //  1. Aquatic navigation — swap MMPathNavigatorGround for vanilla's AmphibiousPathNavigation.
    // ================================================================

    @Inject(method = "createNavigation", at = @At("HEAD"), cancellable = true, remap = false)
    private void bb$aquaticNavigation(Level level, CallbackInfoReturnable<PathNavigation> cir) {
        cir.setReturnValue(new AmphibiousPathNavigation((net.minecraft.world.entity.Mob) (Object) this, level));
    }

    // ================================================================
    //  2. Aquatic move control (lazy swap) + smoothed swim-progress tracking.
    // ================================================================

    @Inject(method = "aiStep", at = @At("TAIL"), remap = false)
    private void bb$swimTick(CallbackInfo ci) {
        if (!bb$moveControlReady) {
            this.moveControl = new AlligatorSwimMoveControl((Alligator) (Object) this);
            bb$moveControlReady = true;
        }
        if (this.isInWater()) {
            bb$swimProgress = Math.min(1f, bb$swimProgress + 0.1f);
        } else {
            bb$swimProgress = Math.max(0f, bb$swimProgress - 0.1f);
        }

        // Basking hysteresis bookkeeping (EntityCrocodile.tick() equivalent): swimTimer tracks how
        // long it's been since we were last in water (used by AlligatorBaskGoal to force-stop a
        // bask that's run too long dry); baskingTimer decays back toward zero from its post-bask
        // cooldown regardless of whether the goal is currently running.
        if (this.isInWater()) {
            bb$swimTimer++;
        } else {
            bb$swimTimer--;
        }
        if (bb$baskingTimer < 0) {
            bb$baskingTimer++;
        }
    }

    // ================================================================
    //  3. Ambient basking goal + removal of vanilla's FloatGoal.
    // ================================================================

    /**
     * Naturalist's native {@code registerGoals()} adds vanilla {@link FloatGoal} at priority 0 —
     * appropriate for the old land-navigator Alligator (a land mob accidentally in water needs to
     * periodically hop back to the surface), but actively harmful now that Alligator has a real
     * aquatic move control. {@code FloatGoal.tick()} calls {@code jumpControl.jump()} every tick
     * while submerged; when that fires while the alligator's feet are on the shallow lake/river
     * bed (routine under {@link AmphibiousPathNavigation}, which — like {@code Turtle}'s — lets it
     * walk the bottom), {@code LivingEntity}'s jump-in-fluid logic resolves to the full
     * {@code jumpFromGround()} launch impulse (a real jump, not a gentle swim-up nudge), producing
     * the wild out-of-water hops confirmed live in-game instead of a calm surface float. Neither
     * vanilla {@code Turtle} nor Alex's Mobs {@code Crocodile} register {@code FloatGoal} at all —
     * their dedicated aquatic move controllers make it redundant — so we strip it here to match.
     */
    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void bb$addBaskGoal(CallbackInfo ci) {
        this.goalSelector.removeAllGoals(goal -> goal instanceof FloatGoal);
        this.goalSelector.addGoal(6, new AlligatorBaskGoal((Alligator) (Object) this));
    }

    // ================================================================
    //  N. IAlligatorSwimAnim — interface implementation
    // ================================================================

    @Override
    public float buildingbridges$getSwimProgress() {
        return bb$swimProgress;
    }

    @Override
    public boolean buildingbridges$isBasking() {
        return bb$basking;
    }

    @Override
    public void buildingbridges$setBasking(boolean basking) {
        bb$basking = basking;
    }

    @Override
    public int buildingbridges$getBaskingTimer() {
        return bb$baskingTimer;
    }

    @Override
    public void buildingbridges$setBaskingTimer(int ticks) {
        bb$baskingTimer = ticks;
    }

    @Override
    public int buildingbridges$getSwimTimer() {
        return bb$swimTimer;
    }
}
