package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Species-agnostic NON-DESTRUCTIVE block foraging, fed by the {@code herbivore_food_targets}
 * section of the mob's own {@code data/buildingbridges/ecosystem/<species>.json}.
 *
 * <p>The mirror-image of {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMElephantEcosystemForageGoal}:
 * same {@link MoveToBlockGoal} skeleton (100–300 tick scan cadence, XZ-reach arrival, repath
 * every 30–80 ticks, OUTLINE-clip line of sight), but where the elephant goal only serves the
 * destructive behaviours ({@code eat}/{@code break_and_drop}), this goal only serves the
 * non-destructive ones ({@code browse}/{@code peck}/{@code forage}/{@code nibble}/
 * {@code pollinate}/{@code sip}) — the food block ALWAYS survives the meal. Per the spec
 * contract, a behaviour this goal does not recognise is skipped outright (the
 * {@link EcosystemSpec.HerbivoreFoodTargets#isNonDestructive()} gate rejects it); it never
 * falls back to destroying the block.
 *
 * <p><b>Why this class lives in {@code ecosystem.goal} with zero mod imports:</b> one goal
 * serves Naturalist's giraffe (browse), the five Bird-class songbirds (peck), and the duck
 * (forage) — and any future species that gains a non-destructive section. Everything
 * species-specific arrives through the constructor: movement speed, scan box, reach, the
 * consume sound, and an optional {@code consumeCue} lambda the attach site can point at
 * mod-specific animation state (none of the current species expose one — Naturalist ships no
 * eat/peck controller on Giraffe/Bird/Duck — so today every attach passes {@code null} and the
 * visible "animation" is the look-at-block linger + sound).
 *
 * <p><b>Spec re-fetch:</b> {@link #targets()} resolves the spec through
 * {@link EcosystemLoader#get} on every call, so a datapack reload applies immediately: a spec
 * that vanishes (or flips to a destructive behaviour) mid-forage fails
 * {@link #isValidTarget}/{@code canContinueToUse} and the goal winds down cleanly.
 *
 * <p><b>Babies forage too (deliberate).</b> The elephant goal's adults-only gate mirrored AM's
 * own native forage goal (whose rider/held-item machinery is adult-shaped); it is not a general
 * rule. Here foraging is age-neutral: the Bird class has no baby form at all
 * ({@code isBaby()} hard-returns false), ducklings dabble exactly like adult ducks, and the
 * repo's Bear-cub precedent (cubs bypass every temper gate so they always forage) already
 * establishes that juveniles feeding themselves is the house behaviour.
 *
 * <p><b>Flying mobs are first-class.</b> The songbirds run {@code FlyingPathNavigation} +
 * {@code FlyingMoveControl}; Naturalist's own {@code ButterflyPollinateGoal} proves that
 * combination drives {@code MoveToBlockGoal} fine. Nothing here reads {@code onGround} or
 * assumes a walking gait — arrival is a pure XZ-distance test against
 * {@link #acceptedDistance()} (the constructor {@code reach}), which works identically for a
 * hovering bird and a standing giraffe.
 *
 * <p><b>The one structural divergence from the elephant goal:</b> a destructive meal removes
 * the block, so the elephant's goal ends naturally when {@code isValidTarget} goes false. A
 * non-destructive meal leaves a still-valid target behind — without an extra gate,
 * {@code canContinueToUse()} (which never consults {@code canUse()}'s cooldown) would chain-eat
 * the same block every linger period forever. {@link #canContinueToUse()} therefore re-checks
 * the post-consume cooldown itself.
 */
public class EcosystemNonDestructiveForageGoal extends MoveToBlockGoal {

    /**
     * Ticks spent "eating" at the block before the consume fires (~1 s). Longer than the
     * elephant's 10 because there is no trunk-grab animation to fill the pause — the linger
     * IS the visible behaviour, so it needs to read as a deliberate stop-and-feed.
     */
    private static final int LINGER_TICKS = 20;

    /** 1-in-N chance a {@code pollinate}-flagged visit actually bonemeals the target. */
    private static final int POLLINATE_CHANCE = 5;

    /** Registry id of the mob's own type — the EcosystemLoader lookup key (null = never matches). */
    @Nullable
    private final ResourceLocation typeId;

    /** Arrival radius (XZ) — also returned from {@link #acceptedDistance()} for flying navs. */
    private final double reach;

    /**
     * Vertical band (relative to the mob's feet) inside which a consume may fire. Mirrors the
     * elephant goal's fixed {@code <= 3} sanity check, parameterised: the scan already bounds
     * candidates to this range, but the mob can drift vertically while pathing (a flying bird
     * especially), so the consume re-checks it — better to abandon than to "eat" a block the
     * body language can't plausibly touch.
     */
    private final int verticalReach;

    /** Played at the block on consume; null = silent (attach site's choice, not a fallback). */
    @Nullable
    private final SoundEvent consumeSound;

    /**
     * Attach-site hook fired once per consume, for mod-specific cues (synced animation state,
     * particles) without this package ever importing a mod class. Null = no cue.
     */
    @Nullable
    private final Runnable consumeCue;

    private int idleAtBlockTime = 0;
    private boolean withinReach;
    private int moveCooldown = 0;
    /** mob.tickCount gate set from the spec's cooldown_ticks after each consume. */
    private int eatCooldownUntil = 0;

    public EcosystemNonDestructiveForageGoal(PathfinderMob mob, double speed, int scanRange, int verticalRange,
                                             double reach,
                                             @Nullable SoundEvent consumeSound, @Nullable Runnable consumeCue) {
        super(mob, speed, scanRange, verticalRange);
        this.typeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.reach = reach;
        this.verticalReach = verticalRange;
        this.consumeSound = consumeSound;
        this.consumeCue = consumeCue;
    }

    /**
     * The mob's herbivore section, re-fetched per call (datapack reloads apply live), and
     * pre-filtered to this goal's contract: non-null, non-empty, and NON-destructive. A spec
     * declaring {@code eat}/{@code break_and_drop}/{@code graze} — or any unknown behaviour —
     * returns null here, so a destructive or unrecognised section can never reach the consume
     * path by accident. (The elephant goal applies the exact inverse filter.)
     */
    @Nullable
    private EcosystemSpec.HerbivoreFoodTargets targets() {
        EcosystemSpec spec = typeId != null ? EcosystemLoader.get(typeId) : null;
        EcosystemSpec.HerbivoreFoodTargets targets = spec != null ? spec.herbivoreFoodTargets : null;
        return targets != null && !targets.isEmpty() && targets.isNonDestructive() ? targets : null;
    }

    @Override
    public boolean canUse() {
        if (targets() == null) return false;
        if (mob.tickCount < eatCooldownUntil) return false;
        // Generic composure gates, all vanilla API (no mod imports): a ridden or riding mob
        // shouldn't wander off to feed, and a tamed mob ordered to sit must stay sitting —
        // Bird's SitWhenOrderedToGoal shares this goal's attach priority (3), and equal
        // priorities can never preempt a RUNNING goal (WrappedGoal.canBeReplacedBy is strict),
        // so both canUse() and canContinueToUse() must enforce the sit order themselves.
        if (mob.isVehicle() || mob.isPassenger()) return false;
        if (mob instanceof TamableAnimal tamable && tamable.isOrderedToSit()) return false;
        // No isBaby() gate — see class javadoc: foraging is age-neutral for these species.
        return super.canUse();
    }

    /**
     * Adds the post-consume cooldown to the vanilla continuation check. Essential here where it
     * was unnecessary for the elephant: our meal leaves the block standing and still matching,
     * so vanilla's {@code isValidTarget}-based continuation would happily linger-and-consume
     * the same block back-to-back, ignoring {@code cooldown_ticks} entirely (that gate only
     * lives in {@code canUse()}, which is not consulted while a goal is running).
     */
    @Override
    public boolean canContinueToUse() {
        // Re-check the composure gates mid-run: an equal-priority SitWhenOrderedToGoal (Bird,
        // attach priority 3 vs native 3) cannot preempt a running goal, so a sit order issued
        // mid-forage must make THIS goal yield — same reasoning as the canUse() gates.
        if (mob.isVehicle() || mob.isPassenger()) return false;
        if (mob instanceof TamableAnimal tamable && tamable.isOrderedToSit()) return false;
        return mob.tickCount >= eatCooldownUntil && super.canContinueToUse();
    }

    @Override
    public void start() {
        super.start();
        idleAtBlockTime = 0;
        moveCooldown = 30 + mob.getRandom().nextInt(50);
    }

    @Override
    public void stop() {
        idleAtBlockTime = 0;
    }

    @Override
    public double acceptedDistance() {
        return reach;
    }

    @Override
    public boolean shouldRecalculatePath() {
        return moveCooldown == 0;
    }

    /** Native forage cadence (elephant precedent): re-scan every 100–300 ticks. */
    @Override
    protected int nextStartTick(PathfinderMob mob) {
        return 100 + mob.getRandom().nextInt(200);
    }

    @Override
    protected boolean isReachedTarget() {
        return this.withinReach;
    }

    /** Movement is driven from {@link #tick()} (XZ-reach logic), same as the elephant goal. */
    @Override
    protected void moveMobToBlock() {}

    @Override
    public void tick() {
        if (moveCooldown > 0) {
            moveCooldown--;
        }
        BlockPos target = this.getMoveToTarget();
        if (!isWithinXZDist(target, this.mob.position(), this.acceptedDistance())) {
            this.withinReach = false;
            ++this.tryTicks;
            if (this.shouldRecalculatePath()) {
                moveCooldown = 30 + mob.getRandom().nextInt(50);
                this.mob.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, this.speedModifier);
            }
        } else {
            this.withinReach = true;
            this.tryTicks = 0;
        }

        if (this.isReachedTarget() && Math.abs(mob.getY() - blockPos.getY()) <= verticalReach) {
            // The look-at IS the feeding pose for these species (no native eat controller
            // exists on Giraffe/Bird/Duck) — force it every linger tick so wander/look goals
            // sharing the tick can't yank the head away mid-meal.
            mob.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(blockPos));
            if (this.idleAtBlockTime >= LINGER_TICKS) {
                this.consumeBlock();
            } else {
                ++this.idleAtBlockTime;
            }
        }
    }

    /**
     * The non-destructive consume. All six behaviours (browse/peck/forage/nibble/pollinate/sip)
     * share the core — look (already held by {@link #tick()}), sound, {@link GameEvent#EAT},
     * attach-site cue, heal, cooldown — and the block is NEVER touched. Two data-driven extras:
     * <ul>
     *   <li>{@code forage} + {@code forage_drops:true} — the block's own loot pops while the
     *       block stays put (sugar-glider-style skim). No live species sets it today (duck
     *       declares {@code forage_drops:false}), but the spec defines it so it works here.</li>
     *   <li>{@code pollinate:true} — a 1-in-{@value #POLLINATE_CHANCE} bonemeal nudge on a
     *       {@link BonemealableBlock} target, behind the mob-griefing rule since it mutates
     *       world state (the only part of this goal that does). No live species uses it yet:
     *       butterfly/hummingbird pollination is native-owned and deliberately skipped.</li>
     * </ul>
     */
    private void consumeBlock() {
        // Re-fetch + re-match at the moment of truth: the world (block broken/changed) or the
        // data (reload) may have shifted during the linger. targets() also re-asserts the
        // non-destructive contract, so nothing destructive can ever be consumed here.
        EcosystemSpec.HerbivoreFoodTargets targets = targets();
        BlockState state = mob.level().getBlockState(this.blockPos);
        if (targets == null || !targets.matches(state)) {
            stop();
            return;
        }

        if (consumeSound != null) {
            mob.playSound(consumeSound, 1.0F, mob.getVoicePitch());
        }
        mob.gameEvent(GameEvent.EAT);
        if (consumeCue != null) {
            consumeCue.run();
        }
        if (targets.healAmount > 0.0F) {
            mob.heal(targets.healAmount);
        }

        // Goals only tick server-side, but both extras need ServerLevel-typed loot/bonemeal
        // params anyway — the pattern-match doubles as the !isClientSide guard.
        if (mob.level() instanceof ServerLevel serverLevel) {
            if (targets.forageDrops
                    && EcosystemSpec.HerbivoreFoodTargets.CONSUME_FORAGE.equals(targets.consumeBehavior)) {
                for (ItemStack drop : Block.getDrops(state, serverLevel, this.blockPos, serverLevel.getBlockEntity(this.blockPos))) {
                    Block.popResource(serverLevel, this.blockPos, drop);
                }
            }
            if (targets.pollinate
                    && state.getBlock() instanceof BonemealableBlock bonemealable
                    && mob.getRandom().nextInt(POLLINATE_CHANCE) == 0
                    && bonemealable.isValidBonemealTarget(serverLevel, this.blockPos, state, false)
                    && ForgeEventFactory.getMobGriefingEvent(serverLevel, mob)) {
                bonemealable.performBonemeal(serverLevel, mob.getRandom(), this.blockPos, state);
            }
        }

        eatCooldownUntil = mob.tickCount + Math.max(0, targets.cooldownTicks);
        stop();
    }

    @Override
    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        EcosystemSpec.HerbivoreFoodTargets targets = targets();
        // matches() already rejects immature CropBlocks — herbivores wait for the harvest.
        return targets != null && targets.matches(level.getBlockState(pos)) && canSeeBlock(pos);
    }

    /** Elephant-precedent arrival test: XZ distance only, so tall/flying bodies aren't Y-penalised. */
    private boolean isWithinXZDist(BlockPos blockpos, Vec3 position, double distance) {
        return blockpos.distSqr(new BlockPos((int) position.x(), blockpos.getY(), (int) position.z())) < distance * distance;
    }

    /**
     * Line-of-sight check. Uses OUTLINE (not COLLIDER) because non-destructive food targets are
     * mostly non-colliding plants — grass, ferns, crops, seagrass — that a COLLIDER ray would
     * pass straight through, making them permanently "invisible". Same reasoning (and same
     * implementation) as the elephant goal.
     */
    private boolean canSeeBlock(BlockPos destinationBlock) {
        final Vec3 from = new Vec3(mob.getX(), mob.getEyeY(), mob.getZ());
        final Vec3 to = Vec3.atCenterOf(destinationBlock);
        final BlockHitResult result = mob.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mob));
        return result.getBlockPos().equals(destinationBlock);
    }
}
