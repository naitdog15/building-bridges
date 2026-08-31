package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.github.alexthe666.alexsmobs.misc.AMTagRegistry;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Data-driven block foraging for AM's canonical elephant, fed by the
 * {@code herbivore_food_targets} section of {@code data/buildingbridges/ecosystem/elephant.json}.
 *
 * <p>A close mirror of AM's own {@code ElephantAIForageLeaves} (movement cadence, the
 * trunk-grab {@code ANIMATION_BREAKLEAVES} while reaching, rearing for high blocks) so the
 * two goals read as one behaviour in-game — but the block eligibility comes from ecosystem
 * data instead of the hardcoded {@code alexsmobs:elephant_foodblocks} tag.
 *
 * <p>Division of labour with the native goal (both run at goal priority 5, native first):
 * <ul>
 *   <li>Any block in {@code alexsmobs:elephant_foodblocks} is explicitly REJECTED here —
 *       the native goal owns leaves/hay/melon/berry bushes end-to-end, including its
 *       1-in-30 Acacia Blossom bonus drop. Registering this goal after the native one means
 *       the native goal also wins the MOVE flag whenever both find a target.</li>
 *   <li>Ecosystem-listed blocks are consumed per {@code consume_behavior}:
 *       {@code "eat"} destroys the block with no drop, plays {@code ANIMATION_EAT} +
 *       AM's own Strider-eat cue, and heals {@code heal_amount};
 *       {@code "break_and_drop"} mirrors the native goal's drop-the-block-item flow so AM's
 *       {@code CreatureAITargetItems} pipeline (held-item eat animation, 10 HP heal) takes
 *       over — only sensible for blocks whose item form is in
 *       {@code alexsmobs:elephant_foodstuffs}.</li>
 * </ul>
 *
 * <p>Scan range is 16×4 (native uses 32×5) — a second {@code MoveToBlockGoal} area scan on a
 * large mob is not free, and the smaller radius keeps the addition cheap. Scans re-fire every
 * 100–300 ticks (native cadence) plus the data-driven {@code cooldown_ticks} after a consume.
 */
public class AMElephantEcosystemForageGoal extends MoveToBlockGoal {

    private static final double EAT_REACH = 4.0D;

    private final EntityElephant elephant;
    @Nullable
    private final ResourceLocation elephantTypeId;
    private int idleAtBlockTime = 0;
    private boolean withinReach;
    private int moveCooldown = 0;
    /** elephant.tickCount gate set from the spec's cooldown_ticks after each consume. */
    private int eatCooldownUntil = 0;

    public AMElephantEcosystemForageGoal(EntityElephant elephant) {
        super(elephant, 0.7D, 16, 4);
        this.elephant = elephant;
        this.elephantTypeId = ForgeRegistries.ENTITY_TYPES.getKey(elephant.getType());
    }

    @Nullable
    private EcosystemSpec.HerbivoreFoodTargets targets() {
        EcosystemSpec spec = elephantTypeId != null ? EcosystemLoader.get(elephantTypeId) : null;
        return spec != null ? spec.herbivoreFoodTargets : null;
    }

    @Override
    public boolean canUse() {
        EcosystemSpec.HerbivoreFoodTargets targets = targets();
        if (targets == null || targets.isEmpty()) return false;
        if (elephant.tickCount < eatCooldownUntil) return false;
        // Same eligibility gates as the native forage goal: adults only, unridden,
        // empty-handed, and not already walking to a dropped item.
        return !elephant.isBaby() && elephant.getControllingPassenger() == null
                && elephant.getControllingVillager() == null
                && elephant.getMainHandItem().isEmpty() && !elephant.aiItemFlag
                && super.canUse();
    }

    @Override
    public void stop() {
        idleAtBlockTime = 0;
    }

    @Override
    public void start() {
        super.start();
        moveCooldown = 30 + elephant.getRandom().nextInt(50);
    }

    @Override
    public double acceptedDistance() {
        return EAT_REACH;
    }

    @Override
    public boolean shouldRecalculatePath() {
        return moveCooldown == 0;
    }

    @Override
    protected int nextStartTick(PathfinderMob mob) {
        return 100 + mob.getRandom().nextInt(200);
    }

    @Override
    protected boolean isReachedTarget() {
        return this.withinReach;
    }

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
                moveCooldown = 30 + elephant.getRandom().nextInt(50);
                this.mob.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, this.speedModifier);
            }
        } else {
            this.withinReach = true;
            this.tryTicks = 0;
        }

        if (this.isReachedTarget() && Math.abs(elephant.getY() - blockPos.getY()) <= 3) {
            elephant.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(blockPos.getX() + 0.5D, blockPos.getY(), blockPos.getZ() + 0.5D));
            if (elephant.getY() + 2 < blockPos.getY()) {
                if (elephant.getAnimation() == IAnimatedEntity.NO_ANIMATION) {
                    elephant.setAnimation(EntityElephant.ANIMATION_BREAKLEAVES);
                }
                elephant.setStanding(true);
                elephant.maxStandTime = 15;
            } else {
                elephant.setAnimation(EntityElephant.ANIMATION_BREAKLEAVES);
                elephant.setStanding(false);
            }
            if (this.idleAtBlockTime >= 10) {
                this.consumeBlock();
            } else {
                ++this.idleAtBlockTime;
            }
        }
    }

    private void consumeBlock() {
        if (!ForgeEventFactory.getMobGriefingEvent(elephant.level(), elephant)) return;
        EcosystemSpec.HerbivoreFoodTargets targets = targets();
        BlockState state = elephant.level().getBlockState(this.blockPos);
        if (targets == null || !targets.matches(state)) {
            stop();
            return;
        }

        // This goal eats destructively; non-destructive behaviours (browse/peck/forage/...)
        // belong to their own future consumers and must never fell the block here.
        if (targets.isNonDestructive()) {
            stop();
            return;
        }

        // destroyBlock(pos, false) plays the vanilla break effect but drops nothing itself.
        elephant.level().destroyBlock(this.blockPos, false);

        if (EcosystemSpec.HerbivoreFoodTargets.CONSUME_BREAK_AND_DROP.equals(targets.consumeBehavior)) {
            // Native-forage parity: drop the block's item so AM's own item-pickup/eat pipeline
            // (CreatureAITargetItems → held-item ANIMATION_EAT → heal) finishes the meal.
            final RandomSource rand = elephant.getRandom();
            ItemStack stack = new ItemStack(state.getBlock().asItem());
            if (!stack.isEmpty()) {
                ItemEntity drop = new ItemEntity(elephant.level(),
                        blockPos.getX() + rand.nextFloat(), blockPos.getY() + rand.nextFloat(), blockPos.getZ() + rand.nextFloat(),
                        stack);
                drop.setDefaultPickUpDelay();
                elephant.level().addFreshEntity(drop);
            }
        } else {
            // "eat" (and the reserved "graze", until a dedicated consumer exists): grazed on
            // the spot — no drop, direct eat animation + sound + heal.
            if (!"none".equals(targets.animation)) {
                elephant.setAnimation(EntityElephant.ANIMATION_EAT);
            }
            elephant.playSound(SoundEvents.STRIDER_EAT, 1.0F, elephant.getVoicePitch());
            elephant.gameEvent(GameEvent.EAT);
            if (targets.healAmount > 0.0F) {
                elephant.heal(targets.healAmount);
            }
        }

        eatCooldownUntil = elephant.tickCount + Math.max(0, targets.cooldownTicks);
        stop();
    }

    @Override
    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        if (elephant.aiItemFlag) return false;
        BlockState state = level.getBlockState(pos);
        // The native ElephantAIForageLeaves owns everything in alexsmobs:elephant_foodblocks —
        // never compete with it for the same block (keeps its Acacia Blossom economy intact).
        if (state.is(AMTagRegistry.ELEPHANT_FOODBLOCKS)) return false;
        EcosystemSpec.HerbivoreFoodTargets targets = targets();
        return targets != null && targets.matches(state) && canSeeBlock(pos);
    }

    private boolean isWithinXZDist(BlockPos blockpos, Vec3 position, double distance) {
        return blockpos.distSqr(new BlockPos((int) position.x(), blockpos.getY(), (int) position.z())) < distance * distance;
    }

    /**
     * Line-of-sight check. Uses OUTLINE (not the native goal's COLLIDER) because ecosystem
     * food targets include non-colliding plants — grass, ferns, crops — that a COLLIDER ray
     * would pass straight through, making them permanently "invisible".
     */
    private boolean canSeeBlock(BlockPos destinationBlock) {
        final Vec3 from = new Vec3(elephant.getX(), elephant.getEyeY(), elephant.getZ());
        final Vec3 to = Vec3.atCenterOf(destinationBlock);
        final BlockHitResult result = elephant.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, elephant));
        return result.getBlockPos().equals(destinationBlock);
    }
}
