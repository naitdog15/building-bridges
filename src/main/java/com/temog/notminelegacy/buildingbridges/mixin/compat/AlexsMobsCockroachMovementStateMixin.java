package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBurrowState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachFlightWanderGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachGapNavigation;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMoveMode;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMovementState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachWallClimbGoal;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

/**
 * Owns the ONE client/server-synced movement-mode byte (plan §2) and the belt-and-braces server
 * tick that keeps it honest — {@link CockroachMovementState} implemented on the same
 * {@code EntityCockroach} target {@code AlexsMobsCockroachGapMixin} already implements
 * {@link CockroachHeldState}/{@link CockroachBurrowState}/
 * {@code CockroachShelterActivityState} on (two independent mixins on one target, both declaring
 * their own {@code extends Animal} pseudo-superclass for compile-time access — the same pattern
 * {@code NaturalistAlligatorNavigationMixin}/{@code NaturalistAlligatorStateMixin} already use on
 * Naturalist's {@code Alligator}).
 *
 * <p>Frozen after SCAFFOLD (plan §3.3) — the alt-locomotion lanes (flight, climb) only ever READ
 * this mixin's public interface methods, never edit this file.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCockroach")
public abstract class AlexsMobsCockroachMovementStateMixin extends Animal implements CockroachMovementState {

    /** Idle goal classes for {@link #buildingbridges$hasNonIdleRunningGoal()} — plan §1: a roach
     *  whose only running goal(s) are these (and no targetSelector goal is running) is considered
     *  idle and may start an alt-locomotion wander. */
    @Unique
    private static final Set<Class<?>> BUILDINGBRIDGES_IDLE_GOAL_CLASSES = Set.of(
            RandomStrollGoal.class,
            LookAtPlayerGoal.class,
            RandomLookAroundGoal.class,
            CockroachFlightWanderGoal.class,
            CockroachWallClimbGoal.class);

    /** Plan §3.3's orphan guard: an alt goal that goes this many ticks without calling
     *  {@link #buildingbridges$markAltDriven()} is treated as having lost control of the roach and
     *  is force-walked back to WALK on this mixin's own next server tick. */
    @Unique
    private static final int BUILDINGBRIDGES_ALT_DRIVEN_ORPHAN_TICKS = 5;

    /** Packing (plan §2): bits 0-1 = {@link CockroachMoveMode#ordinal()}, bits 2-4 = climb face
     *  {@link Direction#get3DDataValue()} ({@code DOWN} = 0 = "none"). */
    @Unique
    private static final int BUILDINGBRIDGES_MOVE_MODE_MASK = 0b11;
    @Unique
    private static final int BUILDINGBRIDGES_CLIMB_FACE_SHIFT = 2;
    @Unique
    private static final int BUILDINGBRIDGES_CLIMB_FACE_MASK = 0b111;

    @Unique
    private static EntityDataAccessor<Byte> buildingbridges$MOVE_STATE;

    /** Server-only: true while gravity has been turned off for an alt mode. Cleared the instant the
     *  mode returns to WALK, and forced clear on load (see {@link #buildingbridges$loadMoveState})
     *  so a stale value from an old save/reserve can never leave a roach floating. */
    @Unique
    private boolean buildingbridges$altNoGravity;

    /** Server-only heartbeat stamp for {@link #buildingbridges$markAltDriven()} — see
     *  {@link #BUILDINGBRIDGES_ALT_DRIVEN_ORPHAN_TICKS}. */
    @Unique
    private int buildingbridges$lastAltDrivenTick = Integer.MIN_VALUE;

    /** Server-only: the shared per-roach post-wander cooldown gate. */
    @Unique
    private long buildingbridges$altCooldownUntil;

    /** Client-only: the mode last actually observed on the synced byte, and the one before that —
     *  used to derive {@link #buildingbridges$getModeAge} deterministically from the byte alone
     *  (Pattern A: no separate "transition started" packet). */
    @Unique
    private CockroachMoveMode buildingbridges$lastObservedMode = CockroachMoveMode.WALK;
    @Unique
    private CockroachMoveMode buildingbridges$prevMode = CockroachMoveMode.WALK;
    @Unique
    private int buildingbridges$modeChangeTick;
    /** Client-only: the climb face last observed while the mode was CLIMB — kept around so a
     *  blend-out still has a face to rotate back from after the mode byte has already left CLIMB. */
    @Unique
    private Direction buildingbridges$lastClimbFace = Direction.DOWN;

    protected AlexsMobsCockroachMovementStateMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // Naming convention (plan header, post 2026-09-27 fix): <clinit> is an AM-original special
    // method, never a vanilla override, so it keeps remap = false like AMFlyLandedStateMixin's own
    // accessor registration. defineSynchedData/tick/addAdditionalSaveData/readAdditionalSaveData
    // all override a genuine vanilla declaration, so they use the plain readable name with default
    // remap, the same way AlexsMobsCockroachGapMixin's own tick/addAdditionalSaveData/
    // readAdditionalSaveData injectors already do.
    //
    // Reviewed against a finding that these five injectors (this soft/string-targeted class gets no
    // refmap entries for any of them — confirmed against the actual generated
    // build/tmp/compileJava/buildingbridges.refmap.json, same as AlexsMobsCockroachGapMixin's own
    // precedent injectors) could fail to bind in a genuinely SRG-obfuscated production jar, which
    // would crash the whole mixin config at boot with defaultRequire=1 rather than just disabling a
    // feature. No code change followed: (1) this is exactly the convention above already documents
    // as open ("production-jar binding is still an open item"), not a new gap; (2) the one Mixin-
    // level mitigation that doesn't need a real jar to apply — require = 0, so a miss degrades
    // instead of crashing — is this codebase's own established ANTI-pattern here, not a fix:
    // AlexsMobsCockroachRendererMixin's history and every LSO mixin's require = 1 comment both
    // record "require = 0 only ever as a transient debugging aid, restored to loud failure once the
    // real target is confirmed"; and (3) the only other listed remedies (a raw SRG id, or a wider
    // naming-convention change) need a lead ruling this pass isn't authorized to make, or a real
    // built-jar boot this pass has no Gradle access to perform (see plan §4.6 COMPILE). Left as the
    // tracked open item it already was.
    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerMoveStateAccessor(CallbackInfo ci) {
        buildingbridges$MOVE_STATE = SynchedEntityData.defineId(EntityCockroach.class, EntityDataSerializers.BYTE);
    }

    @Inject(method = {"defineSynchedData", "m_8097_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$defineMoveState(CallbackInfo ci) {
        this.entityData.define(buildingbridges$MOVE_STATE, (byte) 0);
    }

    @Unique
    private static byte buildingbridges$pack(CockroachMoveMode mode, Direction climbFace) {
        return (byte) (mode.ordinal() | (climbFace.get3DDataValue() << BUILDINGBRIDGES_CLIMB_FACE_SHIFT));
    }

    @Override
    public CockroachMoveMode buildingbridges$getMoveMode() {
        int packed = this.entityData.get(buildingbridges$MOVE_STATE);
        return CockroachMoveMode.values()[packed & BUILDINGBRIDGES_MOVE_MODE_MASK];
    }

    @Override
    public Direction buildingbridges$getClimbFace() {
        int packed = this.entityData.get(buildingbridges$MOVE_STATE);
        int faceId = (packed >> BUILDINGBRIDGES_CLIMB_FACE_SHIFT) & BUILDINGBRIDGES_CLIMB_FACE_MASK;
        return Direction.from3DDataValue(faceId);
    }

    @Override
    public void buildingbridges$setMoveMode(CockroachMoveMode mode, Direction climbFace) {
        this.entityData.set(buildingbridges$MOVE_STATE, buildingbridges$pack(mode, climbFace));
        if (mode == CockroachMoveMode.WALK) {
            this.setNoGravity(false);
            this.buildingbridges$altNoGravity = false;
        } else {
            this.setNoGravity(true);
            this.buildingbridges$altNoGravity = true;
        }
        // A mode switch (into an alt mode, back to WALK, or a climb-face change) is never itself a
        // fall — AM's cockroach is fall-immune anyway, but this keeps fallDistance from silently
        // accumulating across an alt-mode session for no reason.
        this.resetFallDistance();
    }

    @Override
    public void buildingbridges$forceWalk() {
        if (this.buildingbridges$getMoveMode() == CockroachMoveMode.CLIMB) {
            // Push off the wall (away from the climbed face) and stop any upward climb velocity —
            // gravity then takes over ("land by falling"), per plan §3.2's forceWalk contract.
            Direction face = this.buildingbridges$getClimbFace();
            Vec3 motion = this.getDeltaMovement();
            double x = motion.x * 0.2D - face.getStepX() * 0.08D;
            double z = motion.z * 0.2D - face.getStepZ() * 0.08D;
            double y = Math.min(motion.y, 0.0D);
            this.setDeltaMovement(x, y, z);
        }
        // Idempotent: calling this while already WALK is a harmless re-write of the same mode.
        this.buildingbridges$setMoveMode(CockroachMoveMode.WALK, Direction.DOWN);
    }

    @Override
    public void buildingbridges$markAltDriven() {
        this.buildingbridges$lastAltDrivenTick = this.tickCount;
    }

    @Override
    public boolean buildingbridges$isFleeingOrHurt() {
        if (this.hurtTime > 0 || this.isOnFire()) {
            return true;
        }
        if (CockroachGapNavigation.isEmergencyContainerShelter(this)) {
            return true;
        }
        return this.goalSelector.getRunningGoals().anyMatch(wrapped ->
                wrapped.getGoal() instanceof AvoidEntityGoal<?> || wrapped.getGoal() instanceof PanicGoal);
    }

    @Override
    public boolean buildingbridges$hasNonIdleRunningGoal() {
        if (this.targetSelector.getRunningGoals().findAny().isPresent()) {
            return true;
        }
        return this.goalSelector.getRunningGoals()
                .anyMatch(wrapped -> !BUILDINGBRIDGES_IDLE_GOAL_CLASSES.contains(wrapped.getGoal().getClass()));
    }

    @Override
    public long buildingbridges$getAltCooldownUntil() {
        return this.buildingbridges$altCooldownUntil;
    }

    @Override
    public void buildingbridges$setAltCooldownUntil(long gameTime) {
        this.buildingbridges$altCooldownUntil = gameTime;
    }

    @Override
    public CockroachMoveMode buildingbridges$getPreviousMoveMode() {
        return this.buildingbridges$prevMode;
    }

    @Override
    public float buildingbridges$getModeAge(float partialTick) {
        return (this.tickCount - this.buildingbridges$modeChangeTick) + partialTick;
    }

    @Override
    public Direction buildingbridges$getRenderClimbFace() {
        if (this.buildingbridges$lastObservedMode == CockroachMoveMode.CLIMB) {
            return this.buildingbridges$getClimbFace();
        }
        if (this.buildingbridges$prevMode == CockroachMoveMode.CLIMB) {
            return this.buildingbridges$lastClimbFace;
        }
        return Direction.DOWN;
    }

    /**
     * Server-side belt-and-braces (plan §3.3): goal preemption already interrupts every alt goal
     * (Avoid at 0/2, Panic at 1, the guider at 5 all sit above the alt goals' priority 6), and each
     * alt goal's own {@code stop()} force-walks. This is the backstop for everything else that can
     * legitimately end an alt mode without ever going through a goal's {@code stop()} — held,
     * burrowed/camped, made {@code NoAi}, mounted, dunked in water, or simply orphaned (no
     * {@link #buildingbridges$markAltDriven()} heartbeat for
     * {@value #BUILDINGBRIDGES_ALT_DRIVEN_ORPHAN_TICKS} ticks).
     */
    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("RETURN"))
    private void buildingbridges$enforceMoveModeSafety(CallbackInfo ci) {
        if (this.level().isClientSide || !this.isAlive()) {
            return;
        }
        CockroachMoveMode mode = this.buildingbridges$getMoveMode();
        if (mode == CockroachMoveMode.WALK) {
            if (this.buildingbridges$altNoGravity) {
                this.setNoGravity(false);
                this.buildingbridges$altNoGravity = false;
            }
            return;
        }

        this.resetFallDistance();
        boolean held = ((Object) this instanceof CockroachHeldState heldState) && heldState.buildingbridges$isHeldBySpider();
        boolean burrowedOrCamped = ((Object) this instanceof CockroachBurrowState burrowState) && burrowState.buildingbridges$isBurrowing();
        boolean orphaned = this.tickCount - this.buildingbridges$lastAltDrivenTick > BUILDINGBRIDGES_ALT_DRIVEN_ORPHAN_TICKS;
        if (this.buildingbridges$isFleeingOrHurt() || held || burrowedOrCamped
                || this.isNoAi() || this.isPassenger() || this.isInWater() || orphaned) {
            this.buildingbridges$forceWalk();
        }
    }

    /** Client-side: rederives the render-facing "since when" state purely from the synced byte —
     *  see {@link #buildingbridges$getModeAge}/{@link #buildingbridges$getRenderClimbFace}. */
    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("RETURN"))
    private void buildingbridges$updateClientMoveState(CallbackInfo ci) {
        if (!this.level().isClientSide) {
            return;
        }
        CockroachMoveMode observed = this.buildingbridges$getMoveMode();
        if (observed != this.buildingbridges$lastObservedMode) {
            this.buildingbridges$prevMode = this.buildingbridges$lastObservedMode;
            this.buildingbridges$lastObservedMode = observed;
            this.buildingbridges$modeChangeTick = this.tickCount;
        }
        if (observed == CockroachMoveMode.CLIMB) {
            this.buildingbridges$lastClimbFace = this.buildingbridges$getClimbFace();
        }
    }

    @Inject(method = {"addAdditionalSaveData", "m_7380_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$saveMoveState(CompoundTag tag, CallbackInfo ci) {
        // The mode itself is never persisted (plan §3.3) — only whether gravity needs restoring on
        // load, mirroring how a stale container-camp/burrow NoGravity is already never trusted.
        tag.putBoolean("BuildingBridgesAltNoGravity",
                this.buildingbridges$altNoGravity || this.buildingbridges$getMoveMode() != CockroachMoveMode.WALK);
    }

    @Inject(method = {"readAdditionalSaveData", "m_7378_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$loadMoveState(CompoundTag tag, CallbackInfo ci) {
        if (tag.getBoolean("BuildingBridgesAltNoGravity")) {
            this.setNoGravity(false);
            this.buildingbridges$setMoveMode(CockroachMoveMode.WALK, Direction.DOWN);
        }
    }
}
