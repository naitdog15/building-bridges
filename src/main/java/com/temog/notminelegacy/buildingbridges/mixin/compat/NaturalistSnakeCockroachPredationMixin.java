package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.collision.CollisionLoader;
import com.temog.notminelegacy.buildingbridges.collision.CollisionSpec;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderHolder;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderPredation;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.SnakeWarnThreatGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.SnakeYoungHuntGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Predation + targeting owner for Naturalist's shared {@code Snake} class (snake,
 * coral_snake, rattlesnake). Three responsibilities:
 *
 * <ol>
 *   <li><b>Neutralize the native {@code canRattle()} target-stomp.</b> Naturalist's
 *       {@code Snake.aiStep} calls {@code canRattle()} every tick, and that method
 *       force-sets the target to the nearest player within 4 blocks (rattlesnake) or
 *       to {@code null} (every other case — including plain/coral snakes, every tick).
 *       That stomps ALL goal-based targeting: the native SNAKE_HOSTILES goal, our
 *       cockroach goal, and any prey goal never survive a tick. The HEAD-cancel below
 *       reimplements the check side-effect-free. It also cadence-gates the server-side
 *       return (sound-only consumer) so the rattle sound plays every 2 s instead of
 *       every tick; the client-side return (GeckoLib rattle animation predicate) stays
 *       continuous.</li>
 *   <li><b>Ecosystem-driven prey targeting.</b> Replaces the old hardcoded
 *       Rabbit/Bird/Jerboa goals with one goal reading {@code small_prey} from
 *       {@code data/buildingbridges/ecosystem/&lt;snake_type&gt;.json}, keyed per snake
 *       variant. A separate close-range defensive strike goal (rattlesnake only)
 *       replaces the native canRattle player-targeting it disabled. A third goal,
 *       {@link SnakeYoungHuntGoal}, reads the same spec's {@code fears} list for all three
 *       variants: adults of a feared species (big herbivores, apex predators) are avoided,
 *       but their babies are opportunistic prey — a nearby noticing adult breaks off the
 *       hunt into a flee, capped at 5 flees or 600 ticks before the snake gives up. A hit
 *       landed by that adult mid-flee earns one reflexive bite back without ever stopping
 *       the flee itself.</li>
 *   <li><b>Cockroach held-prey pipeline</b> (pre-existing): grab on contact, pin at
 *       the mouth, poison + chip damage; dropped when the snake is hurt or climbs.
 *       Acquisition is the priority-1 target goal; the vanilla melee goal handles the
 *       chase now that targets survive.</li>
 *   <li><b>FX-07f Phase 2 — AM rattlesnake behaviour grafts.</b> Serious venom
 *       (Poison 15 s / amp 2, amp 4 from babies — AM's baby-venom joke), poison
 *       immunity, the roadrunner "meepMeep" courtesy (flat 1.0 dmg, no poison),
 *       roadrunners provoking the rattle display, sculk-visible
 *       {@code GameEvent.ENTITY_ROAR} on the rattle cadence, the warning-stare goal
 *       ({@link SnakeWarnThreatGoal}), a 3-block strike radius (AM parity), and
 *       AM hurt/death sounds via the collision spec's {@code sound_overrides}.
 *       Skipped by design: the curl pose (no curl anim in Nat's set) and AM's
 *       baby damage doubling (only the venom half of the joke is grafted).</li>
 *   <li><b>Breeding for all three Nat snake variants</b> (upstream
 *       {@code getBreedOffspring} returns null and registers no breed goals):
 *       same-type offspring, mating gated to the exact {@code EntityType} via a
 *       merged {@code canMate} override (all variants share the {@code Snake} Java
 *       class, which is all vanilla's {@code BreedGoal}/{@code canMate} check —
 *       without the gate a rattlesnake could court a coral snake). Breed food =
 *       Nat's own tempt items ({@code isFood} is untouched). Babies render at half
 *       scale via {@code NaturalistSnakeBabyScaleMixin} (client).</li>
 *   <li><b>"Step on a snake, get bitten."</b> Any grounded, legged living entity — player
 *       or mob, excluding the snake's own {@code neutral} list — whose bounding box overlaps
 *       or is immediately adjacent to this snake's own takes a quarter-heart chip bite in
 *       retaliation, throttled to once every 20 ticks. Floating/flying creatures and
 *       legless/low-profile ones (slimes, silverfish, other snakes) are excluded
 *       structurally — {@code onGround()} plus a minimum bounding-box height, not a
 *       hardcoded species list — rather than by name, so it applies to any current or
 *       future mob automatically.</li>
 * </ol>
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Snake")
public abstract class NaturalistSnakeCockroachPredationMixin extends Animal implements CockroachSpiderHolder {

    @Unique
    private static final ResourceLocation BUILDINGBRIDGES_RATTLESNAKE_ID =
            new ResourceLocation("naturalist", "rattlesnake");

    @Unique
    private static final ResourceLocation BUILDINGBRIDGES_ROADRUNNER_ID =
            new ResourceLocation("alexsmobs", "roadrunner");

    /** AM's strike trigger (~3 blocks); the 4-block rattle display warns first. */
    @Unique
    private static final double BUILDINGBRIDGES_STRIKE_RANGE_SQ = 9.0D;

    /** Nat's signature rattle radius (native canRattle used 4 blocks). */
    @Unique
    private static final double BUILDINGBRIDGES_RATTLE_RANGE = 4.0D;

    /** AM's WarnPredatorsGoal radius. */
    @Unique
    private static final double BUILDINGBRIDGES_WARN_RANGE = 5.0D;

    @Unique
    private static final int BUILDINGBRIDGES_RATTLE_SOUND_INTERVAL = 40;

    /** AM venom: Poison 300 ticks (15 s), amp 2 — amp 4 from babies (the venom joke). */
    @Unique
    private static final int BUILDINGBRIDGES_VENOM_TICKS = 300;

    /**
     * Minimum bounding-box height a stepper must have to count as "a legged creature actually
     * standing on the snake" rather than a legless/low-profile one (slimes ~0.5, silverfish/
     * endermites ~0.3, another snake ~0.3-0.4 all fall below this and are excluded).
     */
    @Unique
    private static final double BUILDINGBRIDGES_STEP_MIN_HEIGHT = 0.6D;

    /** Quarter-heart chip damage from being stepped on. */
    @Unique
    private static final float BUILDINGBRIDGES_STEP_DAMAGE = 0.5F;

    /** Throttle so standing on the snake doesn't shred it every tick. */
    @Unique
    private static final int BUILDINGBRIDGES_STEP_COOLDOWN_TICKS = 20;

    @Unique
    private LivingEntity buildingbridges$heldCockroach;

    @Unique
    private int buildingbridges$stepCooldown;

    protected NaturalistSnakeCockroachPredationMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    // ── canRattle: side-effect-free reimplementation ─────────────────────────

    @Inject(method = "canRattle", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$pureCanRattle(CallbackInfoReturnable<Boolean> cir) {
        boolean rattling = buildingbridges$isRattlesnake() && buildingbridges$isRattleThreatNearby();
        // Server-side canRattle only feeds the aiStep rattle sound; client-side it
        // feeds the animation predicate, which needs the continuous value.
        if (!this.level().isClientSide) {
            rattling = rattling && this.tickCount % BUILDINGBRIDGES_RATTLE_SOUND_INTERVAL == 0;
            if (rattling && !this.isSleeping()) {
                // AM parity: the rattle loop is sculk-visible. Safe here because the
                // server-side caller is aiStep's once-per-tick sound line only.
                this.gameEvent(GameEvent.ENTITY_ROAR);
            }
        }
        cir.setReturnValue(rattling);
    }

    /**
     * Players (native check, creative included — upstream rattled at them too) or, per
     * the AM rivalry graft, roadrunners inside the 4-block rattle radius.
     */
    @Unique
    private boolean buildingbridges$isRattleThreatNearby() {
        List<Player> players = this.level().getNearbyPlayers(
                TargetingConditions.forNonCombat().range(BUILDINGBRIDGES_RATTLE_RANGE), this,
                this.getBoundingBox().inflate(BUILDINGBRIDGES_RATTLE_RANGE, 2.0D, BUILDINGBRIDGES_RATTLE_RANGE));
        if (!players.isEmpty()) {
            return true;
        }
        return !this.level().getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(BUILDINGBRIDGES_RATTLE_RANGE, 2.0D, BUILDINGBRIDGES_RATTLE_RANGE),
                entity -> entity.isAlive()
                        && BUILDINGBRIDGES_ROADRUNNER_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))
        ).isEmpty();
    }

    @Unique
    private boolean buildingbridges$isRattlesnake() {
        return BUILDINGBRIDGES_RATTLESNAKE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(this.getType()));
    }

    // ── Goal registration ─────────────────────────────────────────────────────

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addEcosystemTargeting(CallbackInfo ci) {
        // Cockroach: bespoke held-prey mechanic. Registered at priority 5 so the native
        // HurtByTargetGoal (priority 1) can preempt cockroach-hunting when the snake is hurt.
        Class<? extends LivingEntity> cockroachClass = CockroachSpiderPredation.getCockroachClass();
        if (cockroachClass != null) {
            this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(
                    this,
                    cockroachClass,
                    5,
                    true,
                    false,
                    entity -> this.getMainHandItem().isEmpty()
                            && CockroachSpiderPredation.isCockroach(entity)
                            && !buildingbridges$isCockroachHeld(entity)
            ));
        }

        // Ecosystem prey — small_prey from this snake variant's own spec. Live lookup
        // so data-pack reloads apply without re-registering goals.
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
                target -> {
                    if (!this.getMainHandItem().isEmpty()) return false; // digesting — no hunting
                    EcosystemSpec spec = EcosystemLoader.get(ForgeRegistries.ENTITY_TYPES.getKey(this.getType()));
                    if (spec == null || spec.hasNoPrey()) return false;
                    if (spec.isNeutral(target.getType())) return false;
                    return spec.isAnyPrey(target.getType()) && !buildingbridges$isCockroachHeld(target);
                }));

        // Breeding graft (all three snake variants; upstream registers no breed goals).
        // Priorities mind the native ties: BreedGoal at 1 (registered after native melee,
        // so melee wins the tie while a target exists) rather than AM's 2, where native
        // SearchForItemsGoal — inserted first, same MOVE flag — could starve it (the
        // cub goal-priority-tie pitfall). FollowParentGoal at 3 rather than AM's 4 for
        // the same reason: native WaterAvoidingRandomStroll owns 4.
        this.goalSelector.addGoal(1, new BreedGoal(this, 1.0D));
        this.goalSelector.addGoal(3, new FollowParentGoal(this, 1.1D));

        // Adult-fear / baby-hunt asymmetry, all three variants: this snake's own `fears` list
        // (elephant/rhino calves, apex predator cubs, etc.) is dangerous as adults but
        // opportunistic prey as babies. Ties with native SearchForItemsGoal (and, on
        // rattlesnakes, SnakeWarnThreatGoal) at the same priority are acceptable.
        this.goalSelector.addGoal(2, new SnakeYoungHuntGoal(this));

        if (buildingbridges$isRattlesnake()) {
            // AM warning display: stop and stare down players/roadrunners before striking
            // (goal 2, AM parity; ties with native SearchForItemsGoal are acceptable —
            // a snake mid-walk to food keeps walking, exactly the AM-native tie behaviour).
            this.goalSelector.addGoal(2, new SnakeWarnThreatGoal(this, BUILDINGBRIDGES_WARN_RANGE));

            // Rattlesnake defensive strike — proper-goal replacement for the native
            // canRattle player-targeting disabled above. 3-block trigger and baby
            // exclusion per AM; the 4-block rattle display warns before the strike.
            this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                    entity -> entity instanceof Player player
                            && !player.isCreative()
                            && !player.isSpectator()
                            && !this.isBaby()
                            && this.distanceToSqr(player) <= BUILDINGBRIDGES_STRIKE_RANGE_SQ));
        }
    }

    // ── FX-07f Phase 2: AM behaviour grafts ──────────────────────────────────

    /**
     * Roadrunner "meepMeep" courtesy (HEAD, cancels): a rattlesnake bite on a roadrunner
     * deals a flat 1.0 damage and skips both the native 2 s poison and the serious venom
     * below (the RETURN inject never runs on a cancelled call).
     */
    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$roadrunnerCourtesy(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (buildingbridges$isRattlesnake() && entity instanceof LivingEntity living
                && BUILDINGBRIDGES_ROADRUNNER_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(living.getType()))) {
            cir.setReturnValue(living.hurt(this.damageSources().mobAttack(this), 1.0F));
        }
    }

    /**
     * Serious venom: upgrade the rattlesnake's native token 2 s / amp 0 poison (applied
     * before super in the native method, so it's already on the target) to AM's
     * 15 s / amp 2 — amp 4 from babies. Higher amplifier replaces lower outright.
     * Only on a landed hit, unlike the native unconditional application.
     */
    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void buildingbridges$seriousVenom(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (buildingbridges$isRattlesnake() && cir.getReturnValueZ() && entity instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, BUILDINGBRIDGES_VENOM_TICKS,
                    this.isBaby() ? 4 : 2));
        }
    }

    /**
     * Breeding graft: upstream returns null (snakes can never breed). Offspring is a
     * fresh entity of this snake's own exact type.
     */
    @Inject(method = "getBreedOffspring", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$breedOffspring(ServerLevel level, AgeableMob partner,
                                                CallbackInfoReturnable<AgeableMob> cir) {
        Entity child = this.getType().create(level);
        if (child instanceof AgeableMob ageable) {
            cir.setReturnValue(ageable);
        }
    }

    /**
     * Collision-spec "hurt" sound override. The generic CollisionSoundOverrideMixin
     * targets LivingEntity.getHurtSound and never fires here because Snake overrides
     * the method; this mirrors it at the override. "death" needs no twin — nothing in
     * Snake's hierarchy overrides getDeathSound, so the generic mixin handles it.
     */
    @Inject(method = "getHurtSound", at = @At("RETURN"), cancellable = true)
    private void buildingbridges$collisionHurtSound(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) {
        CollisionSpec spec = CollisionLoader.getByCanonical(this.getType());
        if (spec == null || spec.soundOverrides == null) return;
        ResourceLocation rl = spec.soundOverrides.get("hurt");
        if (rl == null) return;
        SoundEvent override = ForgeRegistries.SOUND_EVENTS.getValue(rl);
        if (override != null) cir.setReturnValue(override);
    }

    /**
     * AM parity: rattlesnakes are immune to poison. Merged override — Snake doesn't
     * declare canBeAffected, so an @Inject would fail at runtime (inherited-method
     * pitfall); a plain method merges in as Snake's own override.
     */
    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        if (buildingbridges$isRattlesnake() && effect.getEffect() == MobEffects.POISON) {
            return false;
        }
        return super.canBeAffected(effect);
    }

    /**
     * All three Nat snake variants share the Snake Java class, and vanilla's
     * canMate/BreedGoal only compare classes — without this merged override the
     * breeding graft would let a rattlesnake court a coral snake.
     */
    @Override
    public boolean canMate(Animal otherAnimal) {
        return otherAnimal.getType() == this.getType() && super.canMate(otherAnimal);
    }

    // ── Step-on-snake retaliation ─────────────────────────────────────────────

    /**
     * "Step on a snake, get bitten." Runs every tick (throttled internally by
     * {@link #buildingbridges$stepCooldown}) rather than gating on any goal, since this is a
     * passive reflex that should fire regardless of what the snake's AI is currently doing —
     * hunting, fleeing, sleeping, or idle.
     */
    @Inject(method = "aiStep", at = @At("TAIL"))
    private void buildingbridges$tickStepOnSnake(CallbackInfo ci) {
        if (this.level().isClientSide || !this.isAlive()) {
            return;
        }
        if (this.buildingbridges$stepCooldown > 0) {
            this.buildingbridges$stepCooldown--;
            return;
        }

        LivingEntity stepper = this.buildingbridges$findStepper();
        if (stepper == null) {
            return;
        }

        this.buildingbridges$stepCooldown = BUILDINGBRIDGES_STEP_COOLDOWN_TICKS;
        this.hurt(this.damageSources().mobAttack(stepper), BUILDINGBRIDGES_STEP_DAMAGE);
        this.doHurtTarget(stepper);
    }

    /**
     * Nearest qualifying stepper: alive, on the ground, tall enough to be a genuine legged
     * creature (excludes floating/flying and legless/low-profile mobs structurally rather than
     * by species name), not creative/spectator if a player, and not in this snake's own
     * {@code neutral} list (own kind, allies).
     */
    @Unique
    private LivingEntity buildingbridges$findStepper() {
        EcosystemSpec spec = EcosystemLoader.get(ForgeRegistries.ENTITY_TYPES.getKey(this.getType()));
        AABB checkBox = this.getBoundingBox().inflate(0.3D, 0.4D, 0.3D);
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(LivingEntity.class, checkBox,
                entity -> entity != this
                        && entity.isAlive()
                        && entity.onGround()
                        && entity.getBbHeight() >= BUILDINGBRIDGES_STEP_MIN_HEIGHT
                        && !(entity instanceof Player player && (player.isCreative() || player.isSpectator()))
                        && (spec == null || !spec.isNeutral(entity.getType())));

        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double dist = this.distanceToSqr(candidate);
            if (dist < best) {
                best = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }

    // ── Cockroach hold mechanics ──────────────────────────────────────────────

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void buildingbridges$tickCockroachPredation(CallbackInfo ci) {
        if (this.level().isClientSide || !this.isAlive()) {
            return;
        }

        if (this.buildingbridges$heldCockroach != null) {
            this.buildingbridges$tickHeldCockroach();
            return;
        }

        LivingEntity target = this.getTarget();
        if (target != null && CockroachSpiderPredation.isCockroach(target)) {
            if (!buildingbridges$isValidCockroachTarget(target)) {
                this.setTarget(null);
            } else if (this.distanceToSqr(target) <= 1.35D) {
                this.buildingbridges$holdCockroach(target);
                return;
            }
        }

        // Opportunistic grab of any cockroach already in reach, even mid-hunt.
        AABB grabBox = this.getBoundingBox().inflate(0.35D, 0.15D, 0.35D);
        List<LivingEntity> nearbyCockroaches = this.level().getEntitiesOfClass(
                LivingEntity.class,
                grabBox,
                entity -> entity.isAlive()
                        && CockroachSpiderPredation.isCockroach(entity)
                        && !buildingbridges$isCockroachHeld(entity)
        );
        if (!nearbyCockroaches.isEmpty()) {
            this.buildingbridges$holdCockroach(nearbyCockroaches.get(0));
        }
    }

    @Override
    public void buildingbridges$onSpiderHurt() {
        if (!this.level().isClientSide && this.buildingbridges$heldCockroach != null) {
            this.buildingbridges$dropCockroach(true);
        }
    }

    @Unique
    private void buildingbridges$tickHeldCockroach() {
        LivingEntity cockroach = this.buildingbridges$heldCockroach;
        if (!cockroach.isAlive() || cockroach.level() != this.level()) {
            this.buildingbridges$dropCockroach(false);
            return;
        }

        if (this.horizontalCollision || this.onClimbable()) {
            this.buildingbridges$dropCockroach(true);
            return;
        }

        this.getNavigation().stop();
        this.setTarget(cockroach);
        cockroach.stopRiding();
        if (cockroach instanceof Mob cockroachMob) {
            cockroachMob.getNavigation().stop();
        }
        cockroach.setPos(this.buildingbridges$getMouthPosition());
        cockroach.setDeltaMovement(Vec3.ZERO);
        cockroach.setYRot(this.getYRot());
        cockroach.setXRot(this.getXRot());
        cockroach.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0, false, true));

        if (this.tickCount % 20 == 0) {
            cockroach.hurt(this.damageSources().mobAttack(this), 1.0F);
        }
    }

    @Unique
    private void buildingbridges$holdCockroach(LivingEntity cockroach) {
        this.buildingbridges$heldCockroach = cockroach;
        this.getNavigation().stop();
        this.setTarget(cockroach);
        if (cockroach instanceof CockroachHeldState heldState) {
            heldState.buildingbridges$setHeldBySpider(this);
        }
    }

    @Unique
    private void buildingbridges$dropCockroach(boolean throwCockroach) {
        LivingEntity cockroach = this.buildingbridges$heldCockroach;
        this.buildingbridges$heldCockroach = null;
        if (cockroach == null) {
            return;
        }

        if (cockroach instanceof CockroachHeldState heldState) {
            heldState.buildingbridges$setHeldBySpider(null);
        }
        if (throwCockroach && cockroach.isAlive()) {
            Vec3 look = this.getLookAngle().multiply(0.24D, 0.0D, 0.24D);
            cockroach.setDeltaMovement(look.x, 0.14D, look.z);
            cockroach.hurtMarked = true;
        }
    }

    @Unique
    private Vec3 buildingbridges$getMouthPosition() {
        Vec3 look = this.getLookAngle().multiply(0.36D, 0.0D, 0.36D);
        return new Vec3(this.getX() + look.x, this.getY() + this.getBbHeight() * 0.35D, this.getZ() + look.z);
    }

    @Unique
    private static boolean buildingbridges$isValidCockroachTarget(LivingEntity entity) {
        return entity != null
                && entity.isAlive()
                && CockroachSpiderPredation.isCockroach(entity)
                && !buildingbridges$isCockroachHeld(entity);
    }

    @Unique
    private static boolean buildingbridges$isCockroachHeld(LivingEntity entity) {
        return entity instanceof CockroachHeldState heldState && heldState.buildingbridges$isHeldBySpider();
    }
}
