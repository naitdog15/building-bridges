package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantCalfDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantCalfShelterGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantDrinkWaterGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantEcosystemForageGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantMoveToWaterGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantSleepGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MudBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/**
 * Root mixin for the AM × Naturalist Elephant bridge (FX-07c).
 *
 * <p>{@code alexsmobs:elephant} is the canonical elephant (Naturalist's is suppressed by
 * {@code data/buildingbridges/collision/elephant.json} — the decision record is
 * {@code reference/session_context/2026-07-05/elephant-bridge-comparison.md}: Naturalist's
 * taming/riding/inventory are dead code and its breeding is broken, so there is nothing to
 * graft <em>from</em> it; AM's entity simply wins).
 *
 * <h3>What this mixin adds</h3>
 * <ul>
 *   <li><b>Ecosystem block foraging</b> — registers {@link AMElephantEcosystemForageGoal} at
 *       goal priority 5, the same slot as AM's own {@code ElephantAIForageLeaves} but inserted
 *       AFTER it, so at a tie the native leaves goal claims the MOVE flag first and the
 *       hardcoded leaves behaviour stays the default. Ecosystem-listed crops/grasses are a
 *       fallback food source driven entirely by
 *       {@code data/buildingbridges/ecosystem/elephant.json}.</li>
 *   <li><b>Tusk HP-wipe fix</b> — AM's {@code setTusked(true)} force-sets health to 150
 *       (clamped to the 110 max by {@code setHealth}). Because synced data initialises
 *       tusked=false and {@code readAdditionalSaveData} restores Health <em>before</em> calling
 *       {@code setTusked(true)}, every world reload silently full-healed a saved tusked
 *       elephant. We capture health at HEAD and, if the elephant was damaged, restore it at
 *       TAIL (clamped to the new max). A full-health elephant keeps AM's intended
 *       heal-to-new-max on the fresh-spawn false→true transition.</li>
 *   <li><b>Water drinking</b> (grafted from Naturalist's commented-out
 *       {@code ElephantMoveToWaterGoal}/{@code ElephantDrinkWaterGoal} scaffold) —
 *       {@link AMElephantMoveToWaterGoal} + {@link AMElephantDrinkWaterGoal} at goal
 *       priority 8 (drink registered first so it wins the tie once the hand-off happens;
 *       AM's bee-avoid, also 8, is registered before both and stays ahead). Shared state
 *       lives here as server-only fields behind {@link IElephantBridge}.</li>
 *   <li><b>Mud/dust wallow</b> (grafted from Naturalist's commented-out {@code DIRTY_TICKS}
 *       scaffold) — the tick inject rolls a midday dust bath (trunk-scoop animation + dirt
 *       particle burst), holds the dirt coat for 50 s, and washes it off on water/rain
 *       contact. The coat is also applied passively whenever most of the elephant's hitbox is
 *       in or on mud blocks ({@link #bb$isMostOfHitboxInOrOnMud()}), refreshed every tick it
 *       stays and fading once it steps off. Synced as a single boolean EDA
 *       ({@code BB_IS_DIRTY}, transitions only) that drives BuildingBridges' client
 *       mud-overlay layer; the countdown is NBT-persisted.</li>
 *   <li><b>Mud stuck/sink</b> — the same mostly-on-mud signal above also drives a
 *       separate, non-lingering {@code BB_STUCK_IN_MUD} flag: a horizontal-velocity clamp
 *       ({@link #bb$clampMudVelocity()}) makes escaping genuinely difficult, and
 *       {@code AMElephantMudSinkRenderMixin} (client-only) eases the whole rendered model down
 *       into the ground while it holds. Purely a movement/visual effect — no hitbox or
 *       collision change.</li>
 *   <li><b>Young defense</b> — {@link AMElephantCalfDefenseGoal} (targetSelector) makes a
 *       tusked adult charge a {@code young_threats}-listed predator, or an untrusted player,
 *       when a calf of its own species is nearby; {@link AMElephantCalfShelterGoal}
 *       (goalSelector) is the calf's own side — it repositions behind the nearest adult (or
 *       flees if it has none) the moment it spots the same threat. Both read
 *       {@code data/buildingbridges/ecosystem/elephant.json}'s {@code young_threats} list.</li>
 *   <li><b>Sleep</b> — {@link AMElephantSleepGoal} (goalSelector), a standing-only night doze.
 *       The tick inject pins position/rotation and suppresses AM's own ambient tick-driven
 *       animation (random trumpet roll) every tick the synced {@code BB_IS_SLEEPING} flag is
 *       set, and separately counts down the wake lock and the startled "stomp reflex" window
 *       (see {@link IElephantBridge#buildingbridges$queueStompReflex}).</li>
 * </ul>
 *
 * <h3>Guard</h3>
 * Gated on {@code alexsmobs} only in {@code BuildingBridgesMixinPlugin} — Naturalist is not
 * required; the forage extension, HP fix, drinking and wallow are permanent enhancements of
 * AM's entity.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityElephant", remap = false)
public abstract class AMElephantBridgeMixin extends TamableAnimal implements IElephantBridge {

    // ── Wallow dirt coat: synced flag (client overlay) + server-only countdown ──
    @Unique private static EntityDataAccessor<Boolean> BB_IS_DIRTY;
    @Unique private int bb$dirtyCountdown = 0;

    // ── Mud stuck/sink: real-time synced flag, no lingering (see IElephantBridge) ──
    @Unique private static EntityDataAccessor<Boolean> BB_STUCK_IN_MUD;

    // ── Drinking: server-only shared state for the two water goals ─────────────
    @Unique @Nullable private BlockPos bb$waterPos = null;
    @Unique private boolean bb$drinking = false;
    @Unique private int bb$drinkCooldown = 0;

    // ── Herd drinking: live social prompt from a drinking herd member ──────────
    @Unique @Nullable private BlockPos bb$socialDrinkHint = null;
    @Unique private int bb$socialDrinkHintTicks = 0;

    // ── Sleep: synced flag (client closed-eye texture swap) + server-only lock/countdown state ──
    @Unique private static EntityDataAccessor<Boolean> BB_IS_SLEEPING;
    @Unique private int bb$wakeLockTicks = 0;
    // True once the master switch was seen off, so the cleanup runs exactly once per switch-off.
    @Unique private boolean bb$bridgeWasOff = false;
    @Unique private boolean bb$sleepPosLocked = false;
    @Unique private double bb$sleepLockX;
    @Unique private double bb$sleepLockZ;
    @Unique private float bb$sleepLockYaw;

    // ── Fright reflex: a startled solo swipe auto-releases its target after a window ──
    @Unique private int bb$stompReflexTicks = 0;
    @Unique private int bb$stompReflexTargetId = -1;

    protected AMElephantBridgeMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    // ================================================================
    //  0. Synced EDA — registered at EntityElephant class-load so its ID follows
    //     AM's own DATA_* fields (rhino-bridge pattern, proven in-game).
    // ================================================================

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void bb$registerAccessors(CallbackInfo ci) {
        BB_IS_DIRTY = SynchedEntityData.defineId(EntityElephant.class, EntityDataSerializers.BOOLEAN);
        BB_IS_SLEEPING = SynchedEntityData.defineId(EntityElephant.class, EntityDataSerializers.BOOLEAN);
        BB_STUCK_IN_MUD = SynchedEntityData.defineId(EntityElephant.class, EntityDataSerializers.BOOLEAN);
    }

    // NOTE (refmap/SRG fix): every @Inject below that targets a genuine vanilla-declared override
    // (defineSynchedData, registerGoals, tick, getAmbientSound, addAdditionalSaveData,
    // readAdditionalSaveData) uses that method's real SRG name — AM's own compiled EntityElephant
    // override ships under the SRG name even in the "deobfuscated" dev jar (confirmed via javap
    // against run/mods_raw/alexsmobs-*.jar), so the literal readable name fails to bind at runtime
    // with remap=false. setTusked is AM-original (never a vanilla override) and keeps its real,
    // readable name. See NaturalistAlligatorNestTargetVetoMixin's javadoc for the background.
    @Inject(method = {"defineSynchedData", "m_8097_"}, remap = false, at = @At("TAIL"))
    private void bb$initData(CallbackInfo ci) {
        this.entityData.define(BB_IS_DIRTY, false);
        this.entityData.define(BB_IS_SLEEPING, false);
        this.entityData.define(BB_STUCK_IN_MUD, false);
    }

    // ================================================================
    //  1. Goal registration — ecosystem foraging + the grafted water-drinking pair
    // ================================================================

    @Inject(method = {"registerGoals", "m_8099_"}, remap = false, at = @At("TAIL"))
    private void bb$addBridgeGoals(CallbackInfo ci) {
        EntityElephant self = (EntityElephant) (Object) this;
        this.goalSelector.addGoal(5, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantEcosystemForageGoal(self)));
        // Water drinking at priority 8: below tempt/forage/follow/caravan (4–7), above idle
        // wander (9). AM's own AvoidEntityGoal<Bee> shares 8 but is registered first, so
        // fleeing bees still wins its tie; the drink goal is registered before the move goal
        // so that once the shore hand-off happens, drinking claims the MOVE flag at the tie.
        this.goalSelector.addGoal(8, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantDrinkWaterGoal(self)));
        this.goalSelector.addGoal(8, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantMoveToWaterGoal(self)));
        // Young defense: calf-side shelter at priority 3 — same slot rhino used, ties with
        // BreedGoal (never fires for babies) and yields to native PanicGoal (priority 2), so a
        // calf that's actually been hurt still full-panics; a calf that's merely spotted a
        // threat shelters behind the nearest adult instead. Adult-side charge lives in the
        // target selector so it never fights the movement goals above for the MOVE flag.
        this.goalSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantCalfShelterGoal(self)));
        this.targetSelector.addGoal(5, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantCalfDefenseGoal(self)));
        // Sleep at priority 3 too: higher precedence than tempt(4)/forage(5)/follow(6)/
        // caravan(7)/drink(8)/wander(9) so none of those casually steal the MOVE flag mid-doze,
        // but still below native combat/panic (2) and yields to native BreedGoal(3) on the rare
        // tie where a player feeds a love-mode item to a restable elephant at night. NOTE:
        // sharing priority 3 with calf-shelter only settles a COLD-START tie — once sleep is
        // already RUNNING, WrappedGoal.canBeReplacedBy requires a strictly lower priority number
        // to interrupt it, so shelter alone can never take over from a mid-nap calf. The actual
        // guard against a threatened calf staying pinned asleep is AMElephantSleepGoal itself
        // yielding (its own young_threats disturbance check, see that class's javadoc), which
        // frees the MOVE/LOOK/JUMP flags for shelter to claim on the very next tick.
        this.goalSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMElephantSleepGoal(self)));
    }

    // ================================================================
    //  2. Tick — drink-cooldown countdown + the mud/dust wallow cycle
    //     (tick is declared in EntityElephant; TAIL runs after AM's own logic,
    //     including its NO_ANIMATION-gated random trumpet, so a wallow start here
    //     can't fight the entity body over the animation slot this tick.)
    // ================================================================

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("TAIL"))
    private void bb$tickWallowAndThirst(CallbackInfo ci) {
        if (this.level().isClientSide()) return;

        // Master switch off: clear the bridge's visible state once (sleep pose, mud coat and sink, drinking)
        // and leave AM's own behaviour alone. Saved data is kept, so switching back on resumes cleanly.
        if (!AmMegafaunaToggle.on()) {
            if (!bb$bridgeWasOff) {
                bb$bridgeWasOff = true;
                bb$sleepPosLocked = false;
                bb$drinking = false;
                bb$stompReflexTicks = 0;
                this.entityData.set(BB_IS_SLEEPING, false);
                this.entityData.set(BB_STUCK_IN_MUD, false);
                buildingbridges$setDirtyTicks(0);
            }
            if (bb$wakeLockTicks > 0) bb$wakeLockTicks--;
            return;
        }
        bb$bridgeWasOff = false;

        if (this.entityData.get(BB_IS_SLEEPING)) {
            bb$holdSleepPose();
            return; // asleep: no wallow roll, no thirst/reflex bookkeeping until it wakes
        }
        bb$sleepPosLocked = false;

        if (bb$wakeLockTicks > 0) {
            bb$wakeLockTicks--;
        }

        if (bb$stompReflexTicks > 0 && --bb$stompReflexTicks == 0) {
            // Startled solo swipe window expired — release the target unless something else has
            // since taken over (a legitimately-acquired newer target is left alone).
            EntityElephant self = (EntityElephant) (Object) this;
            if (self.getTarget() != null && self.getTarget().getId() == bb$stompReflexTargetId) {
                self.setTarget(null);
            }
        }

        if (bb$drinkCooldown > 0) {
            bb$drinkCooldown--;
        }

        if (bb$socialDrinkHintTicks > 0 && --bb$socialDrinkHintTicks == 0) {
            bb$socialDrinkHint = null;
        }

        // Mud contact: while most of the footprint is in/on mud, (re)apply the dirt coat every
        // tick. Refreshing to full means the elephant carries the mud with it and the coat
        // fades over DIRTY_DURATION_TICKS once it steps off (or washes instantly in open
        // water/rain). Checked before the wash rule so a mud bottom under shallow swamp water
        // still coats. setDirtyTicks only re-broadcasts the synced flag on a false→true edge,
        // so holding still on mud costs no network traffic.
        //
        // BB_STUCK_IN_MUD is a separate, real-time flag (set every tick regardless of branch,
        // unlike the coat which lingers) — it drives the client mud-sink render offset and the
        // movement clamp below. It must not linger like the coat does, or the elephant would
        // stay glued in place for ~50s after actually leaving the mud.
        boolean stuckInMud = bb$isMostOfHitboxInOrOnMud();
        this.entityData.set(BB_STUCK_IN_MUD, stuckInMud);
        if (stuckInMud) {
            buildingbridges$setDirtyTicks(IElephantBridge.DIRTY_DURATION_TICKS);
            bb$clampMudVelocity();
            return;
        }

        if (bb$dirtyCountdown > 0) {
            // Water or rain washes the coat off immediately (Naturalist's wash rule, extended
            // to rain); otherwise it wears off over DIRTY_DURATION_TICKS.
            if (this.isInWaterRainOrBubble()) {
                buildingbridges$setDirtyTicks(0);
            } else if (--bb$dirtyCountdown == 0) {
                this.entityData.set(BB_IS_DIRTY, false);
            }
            return;
        }

        // Clean: roll the midday dust bath. Day-window/ground/chance are Naturalist's
        // scaffold values (its raw getDayTime() comparison is fixed with the % 24000);
        // the idle gates (unridden, no target, animation-idle, not sitting/drinking) keep
        // the bath out of rides, fights and drinks. Babies wallow too — the scaffold had
        // no age gate, and calves are the ones that need the sunscreen.
        if (!(this.level() instanceof ServerLevel serverLevel)) return;
        long dayTime = serverLevel.getDayTime() % 24000L;
        if (dayTime <= IElephantBridge.WALLOW_WINDOW_START || dayTime >= IElephantBridge.WALLOW_WINDOW_END) return;
        if (!this.onGround() || this.isInWaterRainOrBubble()) return;
        if (this.getRandom().nextFloat() >= IElephantBridge.WALLOW_CHANCE) return;

        EntityElephant self = (EntityElephant) (Object) this;
        if (bb$drinking || self.isSitting() || self.getTarget() != null) return;
        if (self.getControllingPassenger() != null || self.getControllingVillager() != null) return;
        if (self.getAnimation() != IAnimatedEntity.NO_ANIMATION) return;

        // Dust bath: trunk-scoop clip (Citadel syncs the start to clients) + a tall dirt
        // particle column, Naturalist's own burst shape widened for AM's bigger hitbox.
        self.setAnimation(EntityElephant.ANIMATION_BREAKLEAVES);
        this.playSound(SoundEvents.ROOTED_DIRT_BREAK, 1.0F, 0.8F);
        buildingbridges$setDirtyTicks(IElephantBridge.DIRTY_DURATION_TICKS);
        serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()),
                this.getX(), this.getY(), this.getZ(), 200, 1.2D, 2.5D, 1.2D, 10.0D);
    }

    /**
     * True when <em>most</em> of the elephant's hitbox is standing in or on mud — at least
     * {@link IElephantBridge#MUD_COVERAGE_THRESHOLD} of the block columns the (trimmed)
     * bounding-box footprint covers have a mud-like block at the support layer directly beneath
     * them. Deliberately a coverage ratio rather than requiring literally every column: an
     * elephant standing slightly off-center on a mud patch, or with one foot over a stray non-mud
     * gap at the fringe, still counts as "in the mud."
     *
     * <p>The support layer is sampled at {@code floor(minY - 0.2)}: that offset lands inside
     * the block bearing the elephant's weight whether it is standing on top of a mud block
     * (mud's collision top is {@code 0.875}) or sunk into one, so the single layer reads mud
     * for both the "on" and "in" cases.
     *
     * <p>The horizontal bounds are trimmed by {@link IElephantBridge#MUD_FOOTPRINT_INSET} (not
     * just an epsilon) before flooring. A literal edge-to-edge scan rounds each edge outward to
     * the next block column whenever it lands past a boundary — for AM's 3.1-wide (3.7 when
     * tusked) elephant hitbox that inflated the footprint check into needing a 4x4-to-6x6 (16-36
     * block) contiguous mud patch, which is why neither the coat nor the sink mechanic was
     * triggering in normal play (see
     * {@code reference/session_context/2026-07-06/elephant-mud-sink-stuck-mechanic.md}). The
     * inset restores the originally-intended ~3x3 footprint; the coverage threshold on top of
     * that is what makes this "most," not "every single column."
     */
    @Unique
    private boolean bb$isMostOfHitboxInOrOnMud() {
        AABB box = this.getBoundingBox();
        int y = Mth.floor(box.minY - 0.2D);
        int minX = Mth.floor(box.minX + IElephantBridge.MUD_FOOTPRINT_INSET);
        int maxX = Mth.floor(box.maxX - IElephantBridge.MUD_FOOTPRINT_INSET);
        int minZ = Mth.floor(box.minZ + IElephantBridge.MUD_FOOTPRINT_INSET);
        int maxZ = Mth.floor(box.maxZ - IElephantBridge.MUD_FOOTPRINT_INSET);
        Level level = this.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int totalColumns = 0;
        int mudColumns = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                totalColumns++;
                if (bb$isMudLike(level.getBlockState(pos.set(x, y, z)))) {
                    mudColumns++;
                }
            }
        }
        return totalColumns > 0 && mudColumns >= totalColumns * IElephantBridge.MUD_COVERAGE_THRESHOLD;
    }

    /**
     * Mud-like ground for the wallow/sink system: any block whose {@code Block} class is (or
     * extends) vanilla's {@link MudBlock} — not just {@code minecraft:mud} itself — plus muddy
     * mangrove roots as a special case, the natural companion block in mangrove swamps that AM's
     * own {@code EntityMudskipper} also treats as equivalent mud. The {@code instanceof} check
     * is what picks up Regions Unexplored's {@code peat_mud}/{@code silt_mud} (both plain
     * {@code new MudBlock(...)} registrations, no subclass) for free, without hardcoding either
     * mod's registry names or gating on {@code ModCompat.isRegionsUnexploredLoaded()} — if the
     * block doesn't exist because the mod isn't loaded, it simply never appears in a world scan.
     */
    @Unique
    private static boolean bb$isMudLike(BlockState state) {
        return state.getBlock() instanceof MudBlock || state.is(Blocks.MUDDY_MANGROVE_ROOTS);
    }

    /**
     * Dampens horizontal velocity every tick most of the hitbox rests on mud — this, not any
     * hitbox/collision change, is what makes escaping "a lot more difficult." Runs at the
     * entity-tick TAIL, after this tick's own AI-driven movement already consumed the
     * undamped velocity, so the clamp compounds over consecutive stuck ticks (steady state
     * converges toward a crawl rather than a hard stop). Vertical velocity is left alone so
     * gravity/jumping still behave normally — only escaping horizontally is resisted.
     */
    @Unique
    private void bb$clampMudVelocity() {
        Vec3 dm = this.getDeltaMovement();
        this.setDeltaMovement(dm.x * IElephantBridge.MUD_STUCK_SPEED_MULT, dm.y,
                dm.z * IElephantBridge.MUD_STUCK_SPEED_MULT);
    }

    /**
     * Cannot be moved, pushed, or rotated while sleeping. Captures the spot + facing the first
     * tick asleep, then hard-reasserts both every tick (this runs at the entity-tick TAIL, after
     * collision-push and body-rotation), mirroring the rhino's lying-pose lock — applied
     * unconditionally here since standing is the elephant's only sleep pose (no separate
     * "standing doze stays pushable" carve-out). Also suppresses AM's own ambient tick-driven
     * animation (the random trumpet roll) so a doze reads as still and quiet rather than
     * randomly trumpeting mid-nap.
     */
    @Unique
    private void bb$holdSleepPose() {
        if (!bb$sleepPosLocked) {
            bb$sleepPosLocked = true;
            bb$sleepLockX = this.getX();
            bb$sleepLockZ = this.getZ();
            bb$sleepLockYaw = this.getYRot();
        }
        if (this.getX() != bb$sleepLockX || this.getZ() != bb$sleepLockZ) {
            this.setPos(bb$sleepLockX, this.getY(), bb$sleepLockZ);  // undo any shove, keep gravity's Y
        }
        Vec3 dm = this.getDeltaMovement();
        if (dm.x != 0.0D || dm.z != 0.0D) {
            this.setDeltaMovement(0.0D, dm.y, 0.0D);
        }
        this.setYRot(bb$sleepLockYaw);
        this.yRotO     = bb$sleepLockYaw;
        this.yBodyRot  = bb$sleepLockYaw;
        this.yBodyRotO = bb$sleepLockYaw;
        this.yHeadRot  = bb$sleepLockYaw;
        this.yHeadRotO = bb$sleepLockYaw;

        EntityElephant self = (EntityElephant) (Object) this;
        if (self.getAnimation() != IAnimatedEntity.NO_ANIMATION) {
            self.setAnimation(IAnimatedEntity.NO_ANIMATION);
            self.setAnimationTick(0);
        }
    }

    // ================================================================
    //  Resting snore — swap the ambient sound for a sleep snore while asleep.
    //  Same reused-fox-snore approach as AMRhinocerosBridgeMixin.bb$sleepAmbientSound,
    //  pitched lower for the elephant's larger size (VariantSoundRegistry.ELEPHANT_SLEEP).
    //  getAmbientSound is declared in EntityElephant (returns ELEPHANT_IDLE) and is played by
    //  Mob.aiStep on the normal ambient interval, which keeps ticking while asleep.
    // ================================================================

    @Inject(method = {"getAmbientSound", "m_7515_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$sleepAmbientSound(CallbackInfoReturnable<SoundEvent> cir) {
        if (this.entityData.get(BB_IS_SLEEPING)) {
            cir.setReturnValue(VariantSoundRegistry.ELEPHANT_SLEEP.get());
        }
    }

    // ================================================================
    //  3. Persistence — the dirt coat survives a relog (Naturalist's scaffold
    //     persisted DirtyTicks too). Drinking state is deliberately transient.
    // ================================================================

    @Inject(method = {"readAdditionalSaveData", "m_7378_"}, remap = false, at = @At("TAIL"))
    private void bb$writeWallowState(CompoundTag tag, CallbackInfo ci) {
        if (bb$dirtyCountdown > 0) {
            tag.putInt("BB_ElephantDirtyTicks", bb$dirtyCountdown);
        }
    }

    @Inject(method = {"addAdditionalSaveData", "m_7380_"}, remap = false, at = @At("TAIL"))
    private void bb$readWallowState(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains("BB_ElephantDirtyTicks", 99)) {
            buildingbridges$setDirtyTicks(tag.getInt("BB_ElephantDirtyTicks"));
        }
    }

    // ================================================================
    //  4. setTusked HP-wipe-on-load fix
    // ================================================================

    @Unique private boolean bb$wasTusked;
    @Unique private float bb$healthBeforeTusk;
    @Unique private float bb$maxHealthBeforeTusk;

    @Inject(method = "setTusked", at = @At("HEAD"), remap = false)
    private void bb$captureHealthBeforeTusk(boolean tusked, CallbackInfo ci) {
        bb$wasTusked           = ((EntityElephant) (Object) this).isTusked();
        bb$healthBeforeTusk    = this.getHealth();
        bb$maxHealthBeforeTusk = this.getMaxHealth();
    }

    @Inject(method = "setTusked", at = @At("TAIL"), remap = false)
    private void bb$fixTuskHealthWipe(boolean tusked, CallbackInfo ci) {
        // Only the false→true transition force-heals in AM's code.
        if (bb$wasTusked || !tusked) return;
        // Was damaged: preserve the damage instead of AM's setHealth(150) full heal.
        // (On load, super.readAdditionalSaveData has already restored both Attributes and
        // Health, so "damaged" here is exactly the saved damage state.)
        if (bb$healthBeforeTusk < bb$maxHealthBeforeTusk - 0.01F) {
            this.setHealth(Math.min(bb$healthBeforeTusk, this.getMaxHealth()));
        }
    }

    // ================================================================
    //  IElephantBridge — interface implementation
    // ================================================================

    @Override
    public boolean buildingbridges$isDrinking() {
        return bb$drinking;
    }

    @Override
    public void buildingbridges$setDrinking(boolean drinking) {
        bb$drinking = drinking;
    }

    @Override
    @Nullable
    public BlockPos buildingbridges$getWaterPos() {
        return bb$waterPos;
    }

    @Override
    public void buildingbridges$setWaterPos(@Nullable BlockPos pos) {
        bb$waterPos = pos;
    }

    @Override
    public boolean buildingbridges$hasDrinkCooldown() {
        return bb$drinkCooldown > 0;
    }

    @Override
    public void buildingbridges$setDrinkCooldown(int ticks) {
        bb$drinkCooldown = ticks;
    }

    @Override
    @Nullable
    public BlockPos buildingbridges$getSocialDrinkHint() {
        return bb$socialDrinkHint;
    }

    @Override
    public void buildingbridges$promptSocialDrink(BlockPos waterPos) {
        if (this.isBaby()) return;                               // only adults drink (scaffold gate)
        if (bb$drinking || bb$waterPos != null) return;          // already on its way
        if (bb$drinkCooldown > IElephantBridge.DRINK_RETRY_COOLDOWN) return; // resting off its own drink
        EntityElephant self = (EntityElephant) (Object) this;
        if (self.getTarget() != null || self.isSitting()) return;
        if (self.getControllingPassenger() != null || self.getControllingVillager() != null) return;
        bb$socialDrinkHint = waterPos.immutable();
        bb$socialDrinkHintTicks = IElephantBridge.SOCIAL_DRINK_PROMPT_TICKS;
    }

    @Override
    public void buildingbridges$clearSocialDrinkHint() {
        bb$socialDrinkHint = null;
        bb$socialDrinkHintTicks = 0;
    }

    @Override
    public boolean buildingbridges$hasDrinkIntent() {
        return bb$drinking || bb$waterPos != null || bb$socialDrinkHint != null;
    }

    @Override
    public boolean buildingbridges$isDirty() {
        return this.entityData.get(BB_IS_DIRTY);
    }

    @Override
    public int buildingbridges$getDirtyTicks() {
        return bb$dirtyCountdown;
    }

    @Override
    public void buildingbridges$setDirtyTicks(int ticks) {
        bb$dirtyCountdown = Math.max(0, ticks);
        this.entityData.set(BB_IS_DIRTY, bb$dirtyCountdown > 0);
    }

    @Override
    public boolean buildingbridges$isStuckInMud() {
        return this.entityData.get(BB_STUCK_IN_MUD);
    }

    @Override
    public boolean buildingbridges$isTrustedPlayer(Player player) {
        return this.isTame() && this.isOwnedBy(player);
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
    public void buildingbridges$queueStompReflex(LivingEntity source) {
        EntityElephant self = (EntityElephant) (Object) this;
        self.setTarget(source);
        bb$stompReflexTicks = IElephantBridge.STOMP_REFLEX_TICKS;
        bb$stompReflexTargetId = source.getId();
    }
}
