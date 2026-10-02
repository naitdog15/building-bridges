package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Species-agnostic dropped-item scavenging goal, data-driven off
 * {@link EcosystemSpec.ScavengeItems} ({@code scavenge_items} in ecosystem JSON).
 *
 * <p>Shape is a deliberate mirror of AM's own {@code CreatureAITargetItems} (recon: digest
 * scavenge-items.txt) — same 9-block scan radius, same "item must be at least 10 ticks old"
 * gate (so a still-airborne toss can't be snatched the instant it lands), same
 * scan-every-N-ticks cadence rather than a per-tick area query, same ~1.2-block eat-reach.
 * Matching the native shape means a data-driven scavenger reads identically to a native AM
 * forager in-game, and — for the one species that already has a native version of this goal
 * (Triops) — makes the two goals easy to reason about side by side rather than fighting over
 * timing assumptions the implementer would otherwise have to rediscover.
 *
 * <p>This class carries NO mod-class imports (package {@code ecosystem.goal} is compat-free by
 * repo convention): every species-specific wrinkle is threaded through the constructor instead
 * of being hardcoded here, so the same class backs Naturalist's snail, AM's banana slug, and
 * AM's triops without a compile-time dependency on any of them.
 * <ul>
 *   <li>{@code exclude} lets the attach site carve items back OUT of {@code spec.scavengeItems}
 *       at the call site — needed for Triops, whose native {@code CreatureAITargetItems} already
 *       owns the carrot-family + mosquito-larva items at a different (richer) heal value; the
 *       attach lambda excludes those two so this goal only ever claims the delta item
 *       (rotten flesh) instead of duplicating/competing over items the native goal already eats.</li>
 *   <li>{@code onConsumedExtra} is an unconditional post-consume hook, fired on every successful
 *       eat regardless of {@code triggersBreeding} — the only avenue available for a
 *       non-{@link Animal} species like Triops ({@code WaterAnimal} → {@code PathfinderMob}, no
 *       {@code setInLove}/{@code canFallInLove} at all) to run its own breeding side effect
 *       (Triops's public {@code fedCarrot} field, guarded on {@code breedCooldown == 0} by the
 *       attach lambda itself — this class never needs to know that field exists).</li>
 * </ul>
 */
public class EcosystemScavengeItemsGoal extends Goal {

    /** Matches AM's own {@code CreatureAITargetItems} default scan radius. */
    private static final double RADIUS = 9.0D;

    /** Matches the native "don't snatch a still-airborne toss" age gate. */
    private static final int MIN_ITEM_AGE_TICKS = 10;

    /** ~1.2 blocks — matches the native goal's {@code getMaxDistToItem()}-shaped reach. */
    private static final double EAT_DIST_SQ = 1.2D * 1.2D;

    /** Re-scan cadence; a throttled area query rather than a per-tick one (digest recommendation). */
    private static final int SCAN_INTERVAL_TICKS = 10;

    private final PathfinderMob mob;

    /** Resolved once — the mob's own type never changes across its lifetime. */
    @Nullable
    private final ResourceLocation mobTypeId;

    /** Species-specific carve-out from the spec's item set (Triops excludes the native goal's items). */
    @Nullable
    private final Predicate<ItemStack> exclude;

    /** Unconditional post-consume hook — Triops's fedCarrot breeding path lives entirely here. */
    @Nullable
    private final Consumer<ItemStack> onConsumedExtra;

    @Nullable
    private ItemEntity targetEntity;
    private int scanCooldown;
    private int repathCooldown;
    private int eatCooldownUntil;

    public EcosystemScavengeItemsGoal(PathfinderMob mob, @Nullable Predicate<ItemStack> exclude,
                                       @Nullable Consumer<ItemStack> onConsumedExtra) {
        this.mob = mob;
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.exclude = exclude;
        this.onConsumedExtra = onConsumedExtra;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    /**
     * Re-fetched on every call, never cached — a datapack reload must take effect without a
     * relog, matching every other ecosystem-data consumer in the repo (e.g.
     * {@code AMElephantEcosystemForageGoal.targets()}).
     */
    @Nullable
    private EcosystemSpec.ScavengeItems spec() {
        EcosystemSpec s = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        return s != null ? s.scavengeItems : null;
    }

    @Override
    public boolean canUse() {
        if (EcosystemTameGuard.mustNotAct(mob)) return false;
        EcosystemSpec.ScavengeItems items = spec();
        if (items == null || items.isEmpty()) return false;
        if (mob.tickCount < eatCooldownUntil) return false;

        if (scanCooldown > 0) {
            scanCooldown--;
            // Between scans, keep whatever was already found as long as it's still valid —
            // avoids re-querying the area every single tick while a target is being approached.
            return targetEntity != null && targetEntity.isAlive();
        }
        // -1 because this tick already consumed the scan: the counter gates the NEXT
        // SCAN_INTERVAL_TICKS-1 ticks, giving a true every-N-ticks cadence (not N+1).
        scanCooldown = SCAN_INTERVAL_TICKS - 1;

        AABB area = mob.getBoundingBox().inflate(RADIUS);
        List<ItemEntity> found = mob.level().getEntitiesOfClass(ItemEntity.class, area,
                candidate -> isEligible(candidate, items));
        if (found.isEmpty()) {
            targetEntity = null;
            return false;
        }
        found.sort(Comparator.comparingDouble(mob::distanceToSqr));
        targetEntity = found.get(0);
        return true;
    }

    private boolean isEligible(ItemEntity item, EcosystemSpec.ScavengeItems items) {
        if (!item.isAlive() || item.tickCount <= MIN_ITEM_AGE_TICKS) return false;
        ItemStack stack = item.getItem();
        if (stack.isEmpty() || !items.matches(stack)) return false;
        return exclude == null || !exclude.test(stack);
    }

    @Override
    public boolean canContinueToUse() {
        if (EcosystemTameGuard.mustNotAct(mob)) return false;
        EcosystemSpec.ScavengeItems items = spec();
        return items != null && !items.isEmpty() && targetEntity != null && targetEntity.isAlive();
    }

    @Override
    public void start() {
        repathCooldown = 0;
        if (targetEntity != null) {
            mob.getNavigation().moveTo(targetEntity.getX(), targetEntity.getY(), targetEntity.getZ(), 1.0D);
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        targetEntity = null;
    }

    @Override
    public void tick() {
        if (targetEntity == null || !targetEntity.isAlive()) return;

        if (mob.distanceToSqr(targetEntity) <= EAT_DIST_SQ) {
            consume();
            return;
        }
        // Slow scavengers (snail 0.1 speed, etc.) are fine here — re-issue the path only when
        // the navigation actually finished or stalled, not every tick.
        if (repathCooldown > 0) {
            repathCooldown--;
        } else if (mob.getNavigation().isDone()) {
            mob.getNavigation().moveTo(targetEntity.getX(), targetEntity.getY(), targetEntity.getZ(), 1.0D);
            repathCooldown = 30 + mob.getRandom().nextInt(40);
        }
    }

    private void consume() {
        EcosystemSpec.ScavengeItems items = spec();
        if (items == null || targetEntity == null) {
            stop();
            return;
        }

        ItemStack stack = targetEntity.getItem();
        stack.shrink(1);
        mob.playSound(SoundEvents.GENERIC_EAT, 1.0F, mob.getVoicePitch());
        mob.gameEvent(GameEvent.EAT);
        if (items.healAmount > 0.0F) {
            mob.heal(items.healAmount);
        }

        // Standard Animal love-mode path — no-ops harmlessly for species this doesn't apply to
        // (triggersBreeding is false for both current Animal consumers, Snail and Banana Slug).
        if (items.triggersBreeding && mob instanceof Animal animal
                && animal.getAge() == 0 && animal.canFallInLove()) {
            animal.setInLove(null);
        }
        // Always fires independent of the branch above — the only breeding hook available to a
        // non-Animal species (Triops); the attach lambda owns whatever that side effect is.
        if (onConsumedExtra != null) {
            onConsumedExtra.accept(stack);
        }

        eatCooldownUntil = mob.tickCount + Math.max(0, items.cooldownTicks);
        stop();
    }
}
