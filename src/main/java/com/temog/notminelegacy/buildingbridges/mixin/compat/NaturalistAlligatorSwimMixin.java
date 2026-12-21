package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorBaskGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorSwimMoveControl;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorSwimAnim;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} rather than the string-targeted {@code Alligator} —
 * {@code aiStep}/{@code registerGoals} are genuine vanilla overrides and Mixin's refmap AP does
 * not cover a vanilla-inherited method reached through a third-party class reference (see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). {@code createNavigation} is handled
 * separately by {@code NaturalistAlligatorNavigationMixin} — Alligator's own override never calls
 * {@code super.createNavigation()} (it constructs Naturalist's proprietary
 * {@code MMPathNavigatorGround} directly), so a TAIL/HEAD inject on a shared vanilla ancestor
 * would never fire; that mixin uses a plain merged override scoped to the {@code Alligator}
 * target directly instead (same technique already used by this codebase for
 * {@code canBeAffected}/{@code canMate} in {@code NaturalistSnakeCockroachPredationMixin}).
 *
 * <p>Not {@code extends Mob}: Mixin rejects a mixin whose Java supertype IS its own exact
 * {@code @Mixin} target ("Super class of mixin was not found in the hierarchy of target class",
 * confirmed empirically) — the declared supertype must be a proper ancestor, never the same
 * class.
 *
 * <p><b>Correction (caught by an actual smoke-tested boot with a forced {@code --rerun-tasks}
 * rebuild, not by compileJava):</b> {@code isInWater()} is declared on {@code Entity}, not
 * {@code Mob} (confirmed absent from {@code Mob}'s own block in
 * {@code build/createMcpToSrg/output.tsrg}) — {@code @Shadow}ing it against a {@code Mob} target
 * throws the same FATAL "@Shadow ... was not located in the target class" that
 * {@code entityData} did in the other Alligator/Bear mixins. Fixed by {@code extends LivingEntity}
 * (a genuine ancestor of {@code Mob}) instead of no supertype, reaching {@code isInWater()} via
 * ordinary inheritance. {@code goalSelector}/{@code moveControl} stay {@code @Shadow} — both
 * confirmed genuinely declared on {@code Mob} via the same TSRG cross-reference.
 */
@Mixin(Mob.class)
public abstract class NaturalistAlligatorSwimMixin extends LivingEntity implements IAlligatorSwimAnim {

    protected NaturalistAlligatorSwimMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Unique private boolean bb$moveControlReady = false;
    // The move control Naturalist installed, kept so switching the bridge off can put it back.
    @Unique private MoveControl bb$origMoveControl;
    @Unique private float bb$swimProgress = 0f;
    @Unique private boolean bb$basking = false;
    @Unique private int bb$baskingTimer = 0;
    @Unique private int bb$swimTimer = -1000;

    @Shadow public GoalSelector goalSelector;
    @Shadow public MoveControl moveControl;

    // ================================================================
    //  2. Aquatic move control (lazy swap) + smoothed swim-progress tracking.
    // ================================================================

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void bb$swimTick(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator)) return;
        // Master switch off (server-mirrored on the client too, so swim animation state also stops): hand the original
        // move control back, stop the bask/swim bookkeeping and leave Naturalist's own movement in charge.
        if (!NaturalistAlligatorToggle.onMirrored()) {
            if (bb$moveControlReady) {
                if (bb$origMoveControl != null) this.moveControl = bb$origMoveControl;
                bb$moveControlReady = false;
                bb$basking = false;
                bb$baskingTimer = 0;
                bb$swimProgress = 0f;
                bb$swimTimer = -1000;
            }
            return;
        }
        if (!bb$moveControlReady) {
            bb$origMoveControl = this.moveControl;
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
     * bed (routine under {@code AmphibiousPathNavigation}, which — like {@code Turtle}'s — lets it
     * walk the bottom), {@code LivingEntity}'s jump-in-fluid logic resolves to the full
     * {@code jumpFromGround()} launch impulse (a real jump, not a gentle swim-up nudge), producing
     * the wild out-of-water hops confirmed live in-game instead of a calm surface float. Neither
     * vanilla {@code Turtle} nor Alex's Mobs {@code Crocodile} register {@code FloatGoal} at all —
     * their dedicated aquatic move controllers make it redundant — so we strip it here to match.
     */
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$addBaskGoal(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        // Keep the native FloatGoal alive for when the bridge is switched off (it is only right with the
        // original move control, which the swim tick above restores at the same moment).
        SwitchedGoal.replaceNative(this.goalSelector, goal -> goal instanceof FloatGoal, NaturalistAlligatorToggle::on);
        this.goalSelector.addGoal(6, SwitchedGoal.on(NaturalistAlligatorToggle::on, new AlligatorBaskGoal(self)));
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
