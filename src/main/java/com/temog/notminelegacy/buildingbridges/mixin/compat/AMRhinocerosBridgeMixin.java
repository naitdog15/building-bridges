package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosCalfDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosCalfShelterGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosChargeGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosHerdAssistGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosMeleeAttackGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosPrepareChargeGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosReturnHomeGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosSleepGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMRhinocerosThreatGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;

/**
 * Root mixin for the AM × Naturalist Rhinoceros bridge (Tier 2).
 *
 * <p>AM's {@code EntityRhinoceros} is the canonical entity (Nat's Rhino is suppressed by
 * the generic collision JSON). This mixin grafts Naturalist's signature charge mechanic
 * onto the canonical entity as a base template for further expansion.
 *
 * <h3>What this mixin adds</h3>
 * <ul>
 *   <li>Three synced EDAs: BB_IS_PREPARING, BB_IS_CHARGING, BB_IS_STUNNED
 *       (follow AM's own DATA_* fields sequentially via the {@code <clinit>} inject).</li>
 *   <li>Two server-only fields: {@code bb$stunnedTick} and {@code bb$chargeCooldown}
 *       (never networked — only the boolean IS_STUNNED is synced). {@code bb$chargeCooldown}
 *       is the single wind-up/rest timer (cooldown-as-windup, mirroring Naturalist).</li>
 *   <li>A full combat goal set replacing AM's native melee, inserted via {@code registerGoals}
 *       TAIL: AM's stock {@code MeleeAttackGoal} is removed, and in its place go our own
 *       {@code AMRhinocerosMeleeAttackGoal} (priority 1, close range) plus PrepareCharge +
 *       ChargeGoal (priority 2, at range). Our goals own ALL rhino combat, deal their own
 *       damage, and — critically — chase via the Citadel navigator's {@code moveToLivingEntity}
 *       (the only call proven to move this entity), fixing AM's "slash animation but no damage"
 *       melee that couldn't close range on the async navigator.</li>
 *   <li>Neutralisation of AM's redundant tick-driven melee: HEAD-cancels on its private
 *       {@code attackWithPotion} (damage) and {@code launch} (fling), so it never double-hits
 *       our goals or flings a ram target out of the sweep. Its SLASH/FLING <em>animation</em>
 *       is left intact for the visual.</li>
 *   <li>Tick injection in {@code m_8119_} (AM's per-tick override, confirmed present) to
 *       decrement the stun/cooldown counters and freeze the rhino while stunned (a shield block
 *       stops it cold).</li>
 *   <li>Push immunity while charging/winding up (via {@code AMRhinocerosChargeEvents} on
 *       {@code LivingKnockBackEvent}; {@code m_6094_}/isPushable isn't declared in
 *       EntityRhinoceros, so a mixin inject on it is impossible in Mixin 0.8.5).</li>
 * </ul>
 *
 * <h3>Guard</h3>
 * Gated on {@code alexsmobs} modId only in {@code BuildingBridgesMixinPlugin}. Naturalist
 * does not need to be present — the charge is a permanent enhancement of AM's entity.
 *
 * <h3>Expansion hooks (see goal class TODOs)</h3>
 * Block breaking, charge knockback, potion-horn graft, Citadel animation wiring,
 * BodyRotationControl override, trusted-player awareness.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityRhinoceros", remap = false)
public abstract class AMRhinocerosBridgeMixin extends Animal implements IRhinocerosBridge {

    @Unique private static final Logger LOGGER = LogUtils.getLogger();

    // ── Synced EDAs (drive client animations) ─────────────────────────────────
    @Unique private static EntityDataAccessor<Boolean> BB_IS_PREPARING;
    @Unique private static EntityDataAccessor<Boolean> BB_IS_CHARGING;
    @Unique private static EntityDataAccessor<Boolean> BB_IS_STUNNED;
    @Unique private static EntityDataAccessor<Boolean> BB_IS_SLEEPING;
    // True = standing doze (texture only), false = lying/resting sleep (model lowered + legs folded).
    @Unique private static EntityDataAccessor<Boolean> BB_SLEEP_STANDING;

    // ── Server-only state (never synced) ──────────────────────────────────────
    // bb$chargeCooldown is the single wind-up/rest timer (cooldown-as-windup model):
    // topped up while idle, wound down to 0 during PREPARE, reset after a charge.
    // It is owned + decremented by AMRhinocerosPrepareChargeGoal — the tick inject
    // deliberately does NOT decrement it (that would corrupt the wind-up).
    @Unique private int     bb$stunnedTick    = 0;
    @Unique private int     bb$chargeCooldown = 0;
    // Sleep-cycle wake lock: counts down after a disturbance (self hurt, or a calf of this
    // rhino's own hurt/defended nearby). While > 0, AMRhinocerosSleepGoal cannot re-enter the
    // siesta — the "reset sleep cycle" behaviour. Owned entirely by this tick inject + the
    // bridge setter; nothing else decrements it.
    @Unique private int     bb$wakeLockTicks  = 0;
    // True once the master switch was seen off, so the wake-up cleanup runs exactly once per switch-off.
    @Unique private boolean bb$bridgeWasOff   = false;

    // ── Target pursuit watchdog + grudge memory ───────────────────────────────
    // Fixes the "infinite chase" bug: a target set by ANY path (native AM hurt-by-target,
    // our threat/calf-defense/herd-assist goals, or the calf-hurt event handler which calls
    // rhino.setTarget() directly, bypassing all TargetGoal machinery) used to persist forever —
    // nothing ever capped how far or how long the rhino would keep winding up/charging at it.
    // This watchdog (ticked every server tick in bb$tickCountdowns) is the single place that
    // enforces a hard leash on EVERY target-acquisition path at once, rather than patching each
    // call site separately.
    @Unique private static final int    MAX_PURSUIT_TICKS   = 600;   // 30 s hard cap on continuous OUT-OF-MELEE chasing
    @Unique private static final double MAX_PURSUIT_RANGE   = 40.0D; // give up if the target is ever this far away
    @Unique private static final double MELEE_ENGAGED_RANGE = 6.0D;  // beyond AMRhinocerosMeleeAttackGoal's own 5.0 DISENGAGE_RANGE, with a little slack
    @Unique private static final int    GRUDGE_TICKS        = 1200;  // 60 s memory of a lost target before it's fully forgotten
    @Unique private static final double RE_AGGRO_RANGE      = 20.0D; // remembered target re-engages if it comes back this close

    @Unique private int  bb$pursuitTicks    = 0;
    @Unique private int  bb$pursuitTargetId = -1;
    @Unique private UUID bb$grudgeTarget    = null;
    @Unique private int  bb$grudgeTicks     = 0;

    // Lying-sleep immovability lock: a belly-down rhino is "too heavy to shove", so once it lies
    // down we capture its spot + facing and reassert them every tick (see the tick inject) so a
    // collision push can't slide it and nothing can spin it while it rests. Cleared when it wakes
    // or if the sleep happens to be a standing doze (those stay normally movable).
    @Unique private boolean bb$lyingLocked = false;
    @Unique private double  bb$lyingLockX;
    @Unique private double  bb$lyingLockZ;
    @Unique private float   bb$lyingLockYaw;

    // ── Home anchor (calf / herd cohesion) ────────────────────────────────────
    // The point this rhino stays tethered to: its own nearest CALF (a mother anchors to her young),
    // else — calfless — a same-type adult HERD-mate (a rhino stays with its crash), else null (a lone
    // rhino, free to roam). Resolved server-side and cached here, refreshed every HOME_ANCHOR_RESCAN
    // ticks (kept between scans only while still alive), so the per-tick leash check and the return-home
    // goal both read one consistent value cheaply instead of entity-scanning every tick. Consumed by
    // bb$tickTargetWatchdog (the HOME_LEASH pursuit cap) and AMRhinocerosReturnHomeGoal.
    @Unique private static final int    HOME_ANCHOR_RESCAN = 20;    // re-scan cadence (1 s)
    @Unique private static final double HOME_CALF_SCAN     = 28.0D; // look this far for an own calf to anchor to
    @Unique private static final double HOME_HERD_SCAN     = 20.0D; // else this far for a same-type adult herd-mate
    @Unique private EntityRhinoceros bb$homeAnchor;
    @Unique private int              bb$homeAnchorCooldown = 0;

    // ── Shadow of AM's private trusts() ──────────────────────────────────────
    // EntityRhinoceros.trusts(UUID) checks DATA_TRUSTED_ID_0/1 to see whether
    // a UUID is in the rhino's trusted-player list. It is declared (not inherited)
    // in EntityRhinoceros so the @Shadow resolves correctly in Mixin 0.8.5.
    @Shadow(remap = false)
    private boolean trusts(UUID uuid) { return false; }

    // Mixin requires a matching super constructor (never called in practice).
    protected AMRhinocerosBridgeMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    // ================================================================
    //  1. Register EDA IDs at EntityRhinoceros class-load
    //     IDs are allocated sequentially after AM's own static fields,
    //     so they never collide with AM's existing DATA_* accessors.
    // ================================================================

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void bb$registerAccessors(CallbackInfo ci) {
        var clazz = EntityRhinoceros.class;
        BB_IS_PREPARING = SynchedEntityData.defineId(clazz, EntityDataSerializers.BOOLEAN);
        BB_IS_CHARGING  = SynchedEntityData.defineId(clazz, EntityDataSerializers.BOOLEAN);
        BB_IS_STUNNED     = SynchedEntityData.defineId(clazz, EntityDataSerializers.BOOLEAN);
        BB_IS_SLEEPING    = SynchedEntityData.defineId(clazz, EntityDataSerializers.BOOLEAN);
        BB_SLEEP_STANDING = SynchedEntityData.defineId(clazz, EntityDataSerializers.BOOLEAN);
        LOGGER.info("[BuildingBridges] AM Rhinoceros bridge mixin initialised (5 EDAs registered)");
    }

    // ================================================================
    //  2. Default values per-instance
    //     defineSynchedData — declared in EntityRhinoceros (m_8097_ in SRG, tick at runtime)
    // ================================================================

    // NOTE (refmap/SRG fix): every @Inject below that targets a genuine vanilla-declared
    // override (defineSynchedData, registerGoals, tick, addAdditionalSaveData,
    // readAdditionalSaveData, getAmbientSound) uses that method's real SRG name — AM's own
    // compiled EntityRhinoceros override ships under the SRG name even in the "deobfuscated"
    // dev jar (confirmed via javap against run/mods_raw/alexsmobs-*.jar), so the literal
    // readable name fails to bind at runtime. attackWithPotion/launch are AM-original private
    // methods (never vanilla overrides) and keep their real, readable names, as does trusts().
    // See NaturalistAlligatorNestTargetVetoMixin's javadoc for the general background.
    @Inject(method = {"defineSynchedData", "m_8097_"}, remap = false, at = @At("TAIL"))
    private void bb$initData(CallbackInfo ci) {
        this.entityData.define(BB_IS_PREPARING, false);
        this.entityData.define(BB_IS_CHARGING,  false);
        this.entityData.define(BB_IS_STUNNED,   false);
        this.entityData.define(BB_IS_SLEEPING,  false);
        this.entityData.define(BB_SLEEP_STANDING, false);
    }

    // ================================================================
    //  3. Replace AM's melee + add the charge goals
    //     registerGoals — declared in EntityRhinoceros (m_8099_ in SRG)
    //     Goal layout after this inject (mirrors Naturalist's own rhino ordering, melee 1 /
    //     prepare+charge 2): OUR AMRhinocerosMeleeAttackGoal at priority 1 (close range),
    //     PrepareCharge + ChargeGoal at priority 2 (at range). Priority 1 melee is load-bearing:
    //     it PREEMPTS the charge/wind-up (2) when a target is within its engage range, so close
    //     quarters is melee and only the runway beyond it is the charge's. AM's own stock
    //     MeleeAttackGoal is REMOVED first (see below) — on the async Citadel navigator its
    //     createPath pre-check returns null, so it never reliably closes into AM's tick-damage
    //     range: it just latched at ~3.8–5.3 b slashing air (the "animation but no damage" bug).
    //     Our replacement chases with moveToLivingEntity and deals its own damage. MOVE+LOOK
    //     flags on all three — no conflict with FloatGoal (JUMP only).
    // ================================================================

    @Inject(method = {"registerGoals", "m_8099_"}, remap = false, at = @At("TAIL"))
    private void bb$addChargeGoals(CallbackInfo ci) {
        EntityRhinoceros self = (EntityRhinoceros)(Object) this;
        // Drop AM's stock MeleeAttackGoal (priority 1). On AM's Citadel async navigator it can't
        // reliably close the last block into damage range, so it stalls at ~3.8–5.3 b playing the
        // slash animation while never landing a hit (AM's real melee damage lives in a tick-window
        // it never reaches). Our own melee goal below chases with moveToLivingEntity — the call
        // proven to move this navigator — and deals its own damage. AM's redundant tick-melee
        // damage is separately neutralised (see bb$cancelNativePotionAttack / bb$cancelNativeLaunch).
        // Keep the removed native melee goal alive, active only while the bridge is switched off.
        SwitchedGoal.replaceNative(this.goalSelector, goal -> goal instanceof MeleeAttackGoal, AmMegafaunaToggle::on);
        this.goalSelector.addGoal(1, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosMeleeAttackGoal(self, 1.4D)));
        // Charge goals — priority 2, BELOW our melee (1) so melee owns close range and only the
        // charge's own runway (target beyond melee reach) belongs to us. Same ordering Naturalist's
        // own rhino uses (melee 1, prepare/charge 2/3).
        this.goalSelector.addGoal(2, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosPrepareChargeGoal(self)));
        this.goalSelector.addGoal(2, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosChargeGoal(self, 2.0)));
        // Calf self-preservation — priority 3 (baby-only): when a young-threat predator is near, a
        // calf keeps its parent between itself and the danger (or flees if it has no guardian). Sits
        // below AM's AnimalAIPanicBaby (2) so a hurt calf still panics outright, above follow/wander.
        this.goalSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosCalfShelterGoal(self)));
        // Return home — priority 4 (adult-only): once a rhino has no fight, walk back to its home
        // anchor (own calf, else herd-mate) if it has strayed. Below melee (1) and the charge (2), so
        // it never interrupts combat; ties with AM's TemptGoal (4, added first → tempt wins, so a fed
        // rhino still follows the player) and preempts our sleep (5) + AM's wander (6). Pairs with the
        // HOME_LEASH pursuit cap below to stop a protective mother charging off and abandoning her calf.
        this.goalSelector.addGoal(4, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosReturnHomeGoal(self)));
        // Targeting goals — priority 2 (threat: apex predators always) / 3 (calf defense: situational).
        this.targetSelector.addGoal(2, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosThreatGoal(self)));
        this.targetSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosCalfDefenseGoal(self)));
        // Herd mutual defense — priority 5 (lowest urgency: only fills in when nothing else, native
        // or ours, already gave this rhino a target). 7-block radius, adults only. See its own
        // javadoc; it reuses the same pursuit watchdog as every other target-acquisition path.
        this.targetSelector.addGoal(5, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosHerdAssistGoal(self)));
        // Midday siesta (adapted from Naturalist's Lion sleep). Priority 5 beats idle wander
        // (AM's AnimalAIWanderRanged is 6) but yields to tempt/breed/panic/combat (0–4), and
        // its canSleep() requires no target, so any threat/charge preempts it — a rhino wakes
        // to charge. Nat's rhino has NO sleep of its own; this mirrors the Lion's SleepGoal.
        this.goalSelector.addGoal(5, SwitchedGoal.on(AmMegafaunaToggle::on, new AMRhinocerosSleepGoal(self)));
    }

    // ================================================================
    //  4. Tick stun countdown + charge cooldown + "dizzy stars" particle
    //     tick — AM's per-tick override (m_8119_ in SRG); declared in EntityRhinoceros,
    //     runs animation and AI updates. Guard with isClientSide so we only decrement
    //     counters on the server side.
    // ================================================================

    // Naturalist's exact stunEffect() colour (a grey-blue, sampled from the real jar):
    // ParticleTypes.ENTITY_EFFECT (was SRG f_123811_, resolved via Mojang's official
    // mappings) interprets its "velocity" triple as RGB when spawned with count=0.
    // While asleep, allow only ~1-in-N of AM's head-shake starts through (vs. every one when
    // awake) so a resting rhino twitches noticeably less often than an alert one.
    @Unique private static final int BB$SLEEP_SHAKE_DIVISOR = 3;

    @Unique private static final double BB$STUN_R = 0.4980392156862745D;
    @Unique private static final double BB$STUN_G = 0.5137254901960784D;
    @Unique private static final double BB$STUN_B = 0.5725490196078431D;

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("TAIL"))
    private void bb$tickCountdowns(CallbackInfo ci) {
        if (this.level().isClientSide()) return;

        // Master switch off: wake and calm the animal once (the synched sleep/stun/charge flags drive the
        // client poses), then leave AM's own behaviour alone. Saved data (home, target memory) is kept.
        if (!AmMegafaunaToggle.on()) {
            if (!bb$bridgeWasOff) {
                bb$bridgeWasOff = true;
                bb$stunnedTick = 0;
                bb$lyingLocked = false;
                this.entityData.set(BB_IS_STUNNED, false);
                this.entityData.set(BB_IS_SLEEPING, false);
                this.entityData.set(BB_SLEEP_STANDING, false);
                this.entityData.set(BB_IS_PREPARING, false);
                this.entityData.set(BB_IS_CHARGING, false);
            }
            if (bb$wakeLockTicks > 0) bb$wakeLockTicks--;
            return;
        }
        bb$bridgeWasOff = false;

        if (bb$wakeLockTicks > 0) {
            bb$wakeLockTicks--;
        }

        bb$refreshHomeAnchor();
        bb$tickTargetWatchdog();

        if (bb$stunnedTick > 0) {
            bb$stunnedTick--;
            if (bb$stunnedTick == 0) {
                this.entityData.set(BB_IS_STUNNED, false);
            }
            // Freeze the dazed rhino in place — Naturalist's stunned rhino is isImmobile(), but that
            // method is inherited (not declared in EntityRhinoceros), so Mixin 0.8.5 can't override
            // it. Zeroing horizontal drift + stopping navigation each tick reproduces the effect, so
            // a shield-blocked charge/melee visibly stops the rhino for the full stun (the whole
            // point of the shield counter) rather than letting it keep wandering.
            this.getNavigation().stop();
            Vec3 stunDm = this.getDeltaMovement();
            if (stunDm.x * stunDm.x + stunDm.z * stunDm.z > 1.0E-6D) {
                this.setDeltaMovement(0.0D, stunDm.y, 0.0D);
            }
            bb$stunDizzyStars();
        }

        // While asleep, keep AM's own tick-driven behaviour from surfacing. AM queues its ambient
        // ear-flick / eat-grass animations directly in tick() (goal-independent), and this inject
        // runs at the TAIL — after that code — so cancelling the animation here stops it from ever
        // playing (and stops eat-grass from advancing to its block-eat/heal frame). Also kill any
        // residual horizontal drift as a belt-and-suspenders alongside the sleep goal's move pin.
        if (this.entityData.get(BB_IS_SLEEPING)) {
            IAnimatedEntity animated = (IAnimatedEntity) (Object) this;
            var anim = animated.getAnimation();
            if (anim == EntityRhinoceros.ANIMATION_FLICK_EARS) {
                // Keep the ambient ear-flick / head-shake while asleep (a twitch), but LESS often
                // than awake: when a fresh shake begins (animationTick 0 — AM sets it this tick,
                // its updateAnimations having already run), let only ~1/N through, suppress the rest.
                if (animated.getAnimationTick() == 0
                        && this.random.nextInt(BB$SLEEP_SHAKE_DIVISOR) != 0) {
                    animated.setAnimation(IAnimatedEntity.NO_ANIMATION);
                    animated.setAnimationTick(0);
                }
            } else if (anim != IAnimatedEntity.NO_ANIMATION) {
                // Cancel everything else — notably EAT_GRASS, so a sleeping rhino never grazes.
                animated.setAnimation(IAnimatedEntity.NO_ANIMATION);
                animated.setAnimationTick(0);
            }
            Vec3 dm = this.getDeltaMovement();
            if (dm.x * dm.x + dm.z * dm.z > 1.0E-4D) {
                this.setDeltaMovement(0.0D, dm.y, 0.0D);
            }

            // Lying (belly-down) rhinos are immovable — too heavy to shove. Capture the spot +
            // facing the first tick down, then hard-reassert both every tick (this runs at the
            // entity-tick TAIL, after collision-push and body-rotation) so nothing can slide or
            // spin a resting rhino. A standing doze stays normally movable. It still wakes — and
            // becomes movable again — when something noisy comes within ~3 blocks (see
            // AMRhinocerosSleepGoal.hasNearbyDisturbance()).
            if (!this.entityData.get(BB_SLEEP_STANDING)) {
                if (!bb$lyingLocked) {
                    bb$lyingLocked  = true;
                    bb$lyingLockX   = this.getX();
                    bb$lyingLockZ   = this.getZ();
                    bb$lyingLockYaw = this.getYRot();
                }
                if (this.getX() != bb$lyingLockX || this.getZ() != bb$lyingLockZ) {
                    this.setPos(bb$lyingLockX, this.getY(), bb$lyingLockZ);  // undo any shove, keep gravity's Y
                }
                this.setYRot(bb$lyingLockYaw);
                this.yRotO     = bb$lyingLockYaw;
                this.yBodyRot  = bb$lyingLockYaw;
                this.yBodyRotO = bb$lyingLockYaw;
                this.yHeadRot  = bb$lyingLockYaw;
                this.yHeadRotO = bb$lyingLockYaw;
            } else {
                bb$lyingLocked = false;   // standing doze: leave it pushable
            }
        } else {
            bb$lyingLocked = false;       // awake: normal physics
        }
        // NOTE: bb$chargeCooldown is intentionally NOT decremented here. In the
        // cooldown-as-windup model the PrepareChargeGoal is the sole owner of that
        // counter — it winds it down only while actively winding up, and tops it back
        // up while idle. Decrementing it here as well would let the timer drain during
        // idle/charge and produce charges with no visible wind-up.
    }

    /**
     * "Dizzy stars" while stunned — exact Naturalist {@code stunEffect()} parity: a 1-in-6
     * chance per tick to spawn a single grey-tinted {@code ENTITY_EFFECT} particle near the
     * head, offset by body-yaw so it reads as circling the rhino's head rather than its feet.
     * {@code count=0} on {@code sendParticles} is the standard vanilla trick for sending an
     * exact (non-randomised) velocity/colour triple — the same mechanism potion-splash colour
     * particles use — matching Naturalist's own precise-colour {@code addParticle} call.
     */
    @Unique
    private void bb$stunDizzyStars() {
        if (this.random.nextInt(6) != 0) return;
        if (!(this.level() instanceof ServerLevel serverLevel)) return;

        double yawRad = this.yBodyRot * ((float) Math.PI / 180F);
        double x = this.getX() - this.getBbWidth() * Math.sin(yawRad) + (this.random.nextDouble() * 0.6D - 0.3D);
        double y = this.getY() + this.getBbHeight() - 0.3D;
        double z = this.getZ() + this.getBbWidth() * Math.cos(yawRad) + (this.random.nextDouble() * 0.6D - 0.3D);
        serverLevel.sendParticles(ParticleTypes.ENTITY_EFFECT, x, y, z, 0, BB$STUN_R, BB$STUN_G, BB$STUN_B, 1.0D);
    }

    /**
     * Enforces the pursuit leash on whatever {@link #getTarget()} currently holds, regardless of
     * which goal (or event handler) set it. Three independent caps, any one clears the live
     * target immediately via {@code setTarget(null)}:
     * <ul>
     *   <li>{@link #MAX_PURSUIT_RANGE} — distance to the target, checked every tick. Ends the
     *       chase no matter what the rhino is doing (charging, winding up, or already meleeing —
     *       though in practice a target this far away can't be in melee).</li>
     *   <li>{@link #MAX_PURSUIT_TICKS} — ticks spent continuously OUT of melee reach
     *       ({@link #MELEE_ENGAGED_RANGE}) of the SAME target identity ({@code
     *       bb$pursuitTargetId}, an entity id — resets to 0 the instant the target changes, so a
     *       fresh target after a long chase doesn't inherit the old one's elapsed time). This
     *       counter is deliberately reset to 0 every tick the rhino IS within melee reach, so it
     *       only caps "failing to close the distance," never an ongoing toe-to-toe fight — a
     *       rhino trading blows with a tough, tanky target for a long time is normal combat, not
     *       the infinite-chase bug this exists to fix, and must not be cut short by a clock.</li>
     *   <li>{@link #bb$isBeyondHomeLeash()} — for a rhino that has a home anchor (a calf, or a
     *       herd-mate), straying past {@link IRhinocerosBridge#HOME_LEASH} from it. This is the calf
     *       tether: it ends a charge the moment a protective mother pulls too far from her young,
     *       and re-acquisition is then held off by the target-guard event until she has returned
     *       ({@code AMRhinocerosReturnHomeGoal}). A rhino with no anchor is never cut by this one.</li>
     * </ul>
     * Clearing via {@code setTarget(null)} is deliberately the ONLY action taken — every
     * combat goal ({@code AMRhinocerosPrepareChargeGoal}, {@code AMRhinocerosChargeGoal},
     * {@code AMRhinocerosMeleeAttackGoal}) already checks {@code target == null} first in its own
     * {@code canContinueToUse()}, and all three override {@code requiresUpdateEveryTick()}, so
     * whichever one is active unwinds itself (goal {@code stop()}, cooldown reset, navigation
     * stop) via the normal goal system within the same or next tick. No need to reach into
     * BB_IS_CHARGING/BB_IS_PREPARING or the charge cooldown from here.
     *
     * <p>While there's no live target, this also owns the "grudge" — a remembered UUID +
     * countdown ({@code bb$grudgeTarget}/{@code bb$grudgeTicks}, NBT-persisted, see
     * {@link #bb$writeTargetMemory}/{@link #bb$readTargetMemory}) refreshed to a full
     * {@link #GRUDGE_TICKS} every tick a target IS live. Once the live target clears (for any
     * reason — leash, death, trust), the grudge ticks down; if the remembered entity comes back
     * within {@link #RE_AGGRO_RANGE} before it expires, the rhino re-targets it immediately with
     * no need to be hit again. When the countdown reaches 0 the grudge itself is forgotten
     * ("something removes the stored target" — the requested decay).
     */
    @Unique
    private void bb$tickTargetWatchdog() {
        LivingEntity target = this.getTarget();
        if (target != null) {
            int targetId = target.getId();
            if (targetId != bb$pursuitTargetId) {
                bb$pursuitTargetId = targetId;
                bb$pursuitTicks = 0;
            }

            double dist = this.distanceTo(target);
            if (dist > MELEE_ENGAGED_RANGE) {
                bb$pursuitTicks++;          // still chasing — clock is running
            } else {
                bb$pursuitTicks = 0;        // in melee reach — this is a fight, not a chase; don't clock it
            }

            // Refresh the grudge every tick while actively engaged, so it always starts its full
            // memory window from the moment the live chase actually ends.
            bb$grudgeTarget = target.getUUID();
            bb$grudgeTicks = GRUDGE_TICKS;

            // Three independent caps, any one drops the target: the global give-up range, the global
            // failed-to-close timeout, and — for a rhino that has a calf/herd — the tight HOME_LEASH
            // around its anchor (this is what stops a protective mother charging blocks away and
            // leaving her calf; re-acquisition while still out there is blocked by the target-guard
            // event, and AMRhinocerosReturnHomeGoal then walks her back).
            if (dist > MAX_PURSUIT_RANGE || bb$pursuitTicks > MAX_PURSUIT_TICKS || bb$isBeyondHomeLeash()) {
                this.setTarget(null);
            }
        } else {
            bb$pursuitTicks = 0;
            bb$pursuitTargetId = -1;

            if (bb$grudgeTicks > 0 && --bb$grudgeTicks == 0) {
                bb$grudgeTarget = null;
            } else if (bb$grudgeTarget != null && this.level() instanceof ServerLevel sl) {
                Entity remembered = sl.getEntity(bb$grudgeTarget);
                if (remembered instanceof LivingEntity le && le.isAlive()
                        && this.distanceTo(le) <= RE_AGGRO_RANGE
                        && !bb$isBeyondHomeLeash()   // don't re-aggro a grudge while strayed from the calf/herd
                        && !(le instanceof Player p && this.buildingbridges$isTrustedPlayer(p))) {
                    this.setTarget(le);
                }
            }
        }
    }

    /**
     * Refreshes {@link #bb$homeAnchor} — this rhino's calf/herd tether — server-side, throttled to
     * once per {@link #HOME_ANCHOR_RESCAN} ticks. Between scans the cached anchor is kept but dropped
     * the instant it dies/despawns; the periodic re-scan re-picks calf-vs-herd and follows the nearest
     * one as the group shuffles. A calf (a baby of this rhino's own type within {@link #HOME_CALF_SCAN})
     * always wins over a herd-mate; a full-grown lone rhino with neither nearby resolves to null.
     */
    @Unique
    private void bb$refreshHomeAnchor() {
        // Drop a stale cache immediately (dead / removed), regardless of the scan throttle.
        if (bb$homeAnchor != null && (!bb$homeAnchor.isAlive() || bb$homeAnchor.isRemoved())) {
            bb$homeAnchor = null;
        }
        if (bb$homeAnchorCooldown-- > 0) return;
        bb$homeAnchorCooldown = HOME_ANCHOR_RESCAN;

        if (!(this.level() instanceof ServerLevel sl)) return;
        EntityRhinoceros self = (EntityRhinoceros) (Object) this;
        EntityType<?> ownType = self.getType();

        // Prefer the nearest own calf (a mother tethers to her young)...
        EntityRhinoceros anchor = bb$nearestRhino(sl, self, ownType, HOME_CALF_SCAN, true);
        // ...else the nearest same-type adult herd-mate (stay with the crash).
        if (anchor == null) {
            anchor = bb$nearestRhino(sl, self, ownType, HOME_HERD_SCAN, false);
        }
        bb$homeAnchor = anchor;
    }

    /**
     * Nearest living same-type rhino to {@code self} within {@code radius}, filtered to babies
     * ({@code wantBaby == true}) or to non-baby adults ({@code wantBaby == false}); {@code self} is
     * always excluded. Null when none match.
     */
    @Unique
    private EntityRhinoceros bb$nearestRhino(ServerLevel sl, EntityRhinoceros self, EntityType<?> ownType,
                                             double radius, boolean wantBaby) {
        List<EntityRhinoceros> found = sl.getEntitiesOfClass(EntityRhinoceros.class,
            self.getBoundingBox().inflate(radius, 6.0, radius),
            r -> r != self && r.isAlive() && r.getType() == ownType && r.isBaby() == wantBaby);

        EntityRhinoceros nearest = null;
        double best = Double.MAX_VALUE;
        for (EntityRhinoceros r : found) {
            double d = self.distanceToSqr(r);
            if (d < best) { best = d; nearest = r; }
        }
        return nearest;
    }

    /**
     * True when this rhino has a home anchor and has strayed past {@link IRhinocerosBridge#HOME_LEASH}
     * from it — the single "too far from the calf/herd to be fighting" test shared by the pursuit
     * watchdog (which drops the current target) and the target-guard event (which blocks re-acquisition
     * while it holds). A rhino with no anchor is never beyond leash, so it fights/roams unrestricted.
     */
    @Unique
    private boolean bb$isBeyondHomeLeash() {
        return bb$homeAnchor != null && this.distanceTo(bb$homeAnchor) > IRhinocerosBridge.HOME_LEASH;
    }

    /**
     * Restores the grudge memory across a chunk reload/relog. Only written while a grudge is
     * actually held ({@code bb$grudgeTicks > 0}) — an expired/absent grudge simply omits the tag.
     */
    @Inject(method = {"readAdditionalSaveData", "m_7378_"}, remap = false, at = @At("TAIL"))
    private void bb$writeTargetMemory(CompoundTag tag, CallbackInfo ci) {
        if (bb$grudgeTarget != null && bb$grudgeTicks > 0) {
            tag.putUUID("BB_RhinoGrudgeTarget", bb$grudgeTarget);
            tag.putInt("BB_RhinoGrudgeTicks", bb$grudgeTicks);
        }
    }

    @Inject(method = {"addAdditionalSaveData", "m_7380_"}, remap = false, at = @At("TAIL"))
    private void bb$readTargetMemory(CompoundTag tag, CallbackInfo ci) {
        if (tag.hasUUID("BB_RhinoGrudgeTarget")) {
            bb$grudgeTarget = tag.getUUID("BB_RhinoGrudgeTarget");
            bb$grudgeTicks  = tag.getInt("BB_RhinoGrudgeTicks");
        }
    }

    // ================================================================
    //  5. Neutralise AM's native tick-driven melee combat.
    //     AM's rhino resolves all its melee in EntityRhinoceros.tick() (m_8119_), goal-independent:
    //     it calls the private attackWithPotion(target, dmg) to deal the hit and launch(entity,
    //     angle, scale) to fling the victim. Our own goals now own ALL rhino combat — the charge's
    //     ram and AMRhinocerosMeleeAttackGoal both deal their own hurt() + knockback + horn potion.
    //     AM's tick-melee is therefore fully redundant and actively harmful here: on the Citadel
    //     navigator it can't reliably close into its own damage range (the "slash animation but no
    //     damage" bug — the reason we replaced its MeleeAttackGoal), and its SLASH launch ejects a
    //     ram target sideways out of the charge sweep. So we cancel BOTH at HEAD, unconditionally on
    //     the server. The animation-setting half of AM's tick-melee (the SLASH/FLING clip, chosen
    //     earlier in tick() before these calls) is untouched, so the visual swing still plays — our
    //     goals just supply the damage behind it. Both methods are declared (not inherited) in
    //     EntityRhinoceros, so these HEAD injects are safe in Mixin 0.8.5.
    // ================================================================

    @Inject(method = "attackWithPotion(Lnet/minecraft/world/entity/LivingEntity;F)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void bb$cancelNativePotionAttack(net.minecraft.world.entity.LivingEntity target, float dmg, CallbackInfo ci) {
        // Our goals own melee/charge damage (+ the horn potion via their own applyHornPotion) — kill
        // AM's redundant tick-melee damage so it never double-hits or hits from its own broken range.
        if (AmMegafaunaToggle.on() && !this.level().isClientSide()) {
            ci.cancel();
        }
    }

    @Inject(method = "launch(Lnet/minecraft/world/entity/Entity;FF)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void bb$cancelNativeLaunch(Entity victim, float angle, float scale, CallbackInfo ci) {
        // launch() is only ever called by AM's tick-melee (which we've replaced), so suppress it
        // outright — its perpendicular SLASH fling has no place now that our goals do the knockback.
        if (AmMegafaunaToggle.on() && !this.level().isClientSide()) {
            ci.cancel();
        }
    }

    // ================================================================
    //  Resting snore — swap the ambient sound for a sleep snore while asleep.
    //  Naturalist has no rhino sleep sound (its only sleeper sound, bear_sleep, is itself the
    //  vanilla fox snore reused generically), so VariantSoundRegistry.RHINOCEROS_SLEEP is our
    //  own deep-pitched fox-snore with a proper "Rhinoceros snores" subtitle. getAmbientSound
    //  is declared in EntityRhinoceros (returns RHINOCEROS_IDLE) and is played by Mob.aiStep on
    //  the normal ambient interval, which keeps ticking while asleep.
    // ================================================================

    @Inject(method = {"getAmbientSound", "m_7515_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$sleepAmbientSound(CallbackInfoReturnable<SoundEvent> cir) {
        if (this.entityData.get(BB_IS_SLEEPING)) {
            cir.setReturnValue(VariantSoundRegistry.RHINOCEROS_SLEEP.get());
        }
    }

    // ================================================================
    //  Push immunity — handled by AMRhinocerosChargeEvents (LivingKnockBackEvent).
    //     m_6094_ (isPushable) is NOT declared in EntityRhinoceros so a mixin inject
    //     would fail at runtime (Mixin 0.8.5 cannot target inherited methods).
    //     The Forge event approach is cleaner: no mixin needed, no class-load risk.
    // ================================================================

    // ================================================================
    //  IRhinocerosBridge — interface implementation
    // ================================================================

    @Override
    public boolean buildingbridges$isPreparing() {
        return this.entityData.get(BB_IS_PREPARING);
    }

    @Override
    public void buildingbridges$setPreparing(boolean preparing) {
        this.entityData.set(BB_IS_PREPARING, preparing);
    }

    @Override
    public boolean buildingbridges$isCharging() {
        return this.entityData.get(BB_IS_CHARGING);
    }

    @Override
    public void buildingbridges$setCharging(boolean charging) {
        this.entityData.set(BB_IS_CHARGING, charging);
    }

    @Override
    public boolean buildingbridges$isStunned() {
        return this.entityData.get(BB_IS_STUNNED);
    }

    @Override
    public void buildingbridges$triggerStun(int durationTicks) {
        bb$stunnedTick = Math.max(bb$stunnedTick, durationTicks);
        this.entityData.set(BB_IS_STUNNED, true);
        // Clear the active charge so the goals stand down immediately while stunned.
        if (this.entityData.get(BB_IS_CHARGING)) {
            this.entityData.set(BB_IS_CHARGING, false);
        }
        // Full Naturalist Rhino.blockedByShield parity (SoundEvents.RAVAGER_STUNNED — was SRG
        // f_12362_, resolved via Mojang's official mappings; Naturalist's own rhino stun reuses
        // this exact vanilla sound). Stop navigation and re-arm a full wind-up for next time,
        // same as any other charge-ending path.
        this.getNavigation().stop();
        this.playSound(SoundEvents.RAVAGER_STUNNED, 1.0F, 1.0F);
        bb$chargeCooldown = IRhinocerosBridge.WINDUP_TICKS;
    }

    @Override
    public int buildingbridges$getChargeCooldown() {
        return bb$chargeCooldown;
    }

    @Override
    public boolean buildingbridges$hasChargeCooldown() {
        return bb$chargeCooldown > 0;
    }

    @Override
    public void buildingbridges$setChargeCooldown(int ticks) {
        bb$chargeCooldown = ticks;
    }

    @Override
    public boolean buildingbridges$isSleeping() {
        return this.entityData.get(BB_IS_SLEEPING);
    }

    @Override
    public void buildingbridges$setSleeping(boolean sleeping) {
        this.entityData.set(BB_IS_SLEEPING, sleeping);
    }

    @Override
    public boolean buildingbridges$isSleepStanding() {
        return this.entityData.get(BB_SLEEP_STANDING);
    }

    @Override
    public void buildingbridges$setSleepStanding(boolean standing) {
        this.entityData.set(BB_SLEEP_STANDING, standing);
    }

    @Override
    public boolean buildingbridges$isTrustedPlayer(Player player) {
        return trusts(player.getUUID());
    }

    @Override
    public int buildingbridges$getWakeLockTicks() {
        return bb$wakeLockTicks;
    }

    @Override
    public boolean buildingbridges$hasWakeLock() {
        return bb$wakeLockTicks > 0;
    }

    @Override
    public void buildingbridges$setWakeLock(int ticks) {
        bb$wakeLockTicks = Math.max(bb$wakeLockTicks, ticks);
    }

    @Override
    public LivingEntity buildingbridges$getHomeAnchor() {
        return bb$homeAnchor;
    }
}
