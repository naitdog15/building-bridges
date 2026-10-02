package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.temog.notminelegacy.buildingbridges.block.CockroachOothecaBlock;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class CockroachOothecaHelper {
    private static final ResourceLocation ALEX_COCKROACH = new ResourceLocation("alexsmobs", "cockroach");
    private static final ResourceLocation ALEX_OOTHECA = new ResourceLocation("alexsmobs", "cockroach_ootheca");
    private static final String HATCH_TICKS_KEY = "BuildingBridgesContainerOothecaHatchTicks";
    private static final String HATCH_ACTIVE_KEY = "BuildingBridgesContainerOothecaActive";
    private static final String HATCH_SLOT_KEY = "BuildingBridgesContainerOothecaSlot";
    private static final String HATCH_POS_X_KEY = "BuildingBridgesContainerOothecaX";
    private static final String HATCH_POS_Y_KEY = "BuildingBridgesContainerOothecaY";
    private static final String HATCH_POS_Z_KEY = "BuildingBridgesContainerOothecaZ";
    private static final String HATCH_LAST_TICK_KEY = "BuildingBridgesContainerOothecaLastTick";
    private static final int CONTAINER_COUNT_CACHE_TICKS = 10;
    /** Minimum {@link #shelterScore} a candidate needs to count as sheltered for laying/stacking
     *  an ootheca — see {@link #canLayOothecaAt}. */
    private static final int OOTHECA_MIN_SHELTER_SCORE = 2;
    private static final Map<ResourceKey<Level>, Set<BlockPos>> ACTIVE_CONTAINER_OOTHECAS = new HashMap<>();
    private static final int CONTAINER_OOTHECA_BATCH_TICKS = 5;
    private static final int CONTAINER_OOTHECA_SWARM_BATCH_TICKS = 20;
    /** Per-dimension, keyed by BlockPos.asLong(): this count is asked for on every container
     *  candidate during shelter searches, camp entry, maintenance and hatch ticks, and the old
     *  String key ("dim:pos") was built fresh on every call. */
    private static final Map<ResourceKey<Level>, Map<Long, CountCache>> CONTAINER_COUNTS = new HashMap<>();

    private CockroachOothecaHelper() {}

    /** Resolved once: this predicate runs on EVERY ItemEntity tick (mixin HEAD) and on every
     *  container slot of every tracked container each hatch tick, so a registry lookup per call
     *  was measurable churn. Item registry is frozen before any entity ticks, so caching is safe. */
    private static Item cachedAlexsMobsOotheca;

    public static boolean isAlexsMobsOotheca(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = cachedAlexsMobsOotheca;
        if (item == null) {
            item = ForgeRegistries.ITEMS.getValue(ALEX_OOTHECA);
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return false; // Alex's Mobs absent: never cache the registry default
            }
            cachedAlexsMobsOotheca = item;
        }
        return stack.is(item);
    }

    public static ItemStack createAlexsMobsOothecaStack(int count) {
        Item item = ForgeRegistries.ITEMS.getValue(ALEX_OOTHECA);
        return item == null ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    public static boolean tryPlantDroppedOotheca(ServerLevel level, Entity itemEntity) {
        BlockPos pos = itemEntity.blockPosition();
        BlockState existing = level.getBlockState(pos);
        if (existing.is(BuildingBridgesBlocks.COCKROACH_OOTHECA.get())) {
            return tryStackWorldOotheca(level, pos, existing, itemEntity);
        }

        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.is(BuildingBridgesBlocks.COCKROACH_OOTHECA.get())) {
            return tryStackWorldOotheca(level, belowPos, below, itemEntity);
        }

        BlockPos nearbyStack = findNearbyStackableWorldOotheca(level, itemEntity);
        if (nearbyStack != null) {
            return tryStackWorldOotheca(level, nearbyStack, level.getBlockState(nearbyStack), itemEntity);
        }

        if (!isValidWorldOothecaSite(level, pos)) {
            return false;
        }
        level.setBlock(pos, BuildingBridgesBlocks.COCKROACH_OOTHECA.get().defaultBlockState(), 3);
        return shrinkOothecaItem(itemEntity);
    }

    public static boolean canStackWorldOotheca(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BuildingBridgesBlocks.COCKROACH_OOTHECA.get())
                && state.getValue(CockroachOothecaBlock.EGGS) < 3
                && canLayOothecaAt(level, pos);
    }

    /** A4: routes through {@link #canStackWorldOotheca} (which itself routes through {@link
     *  #canLayOothecaAt}) instead of only checking EGGS &lt; 3 — no stacking onto an existing
     *  world ootheca without the full environment/food/shelter/water check passing too. */
    private static boolean tryStackWorldOotheca(ServerLevel level, BlockPos pos, BlockState existing, Entity itemEntity) {
        if (!canStackWorldOotheca(level, pos)) {
            return false;
        }
        int eggs = existing.getValue(CockroachOothecaBlock.EGGS);
        level.setBlock(pos, existing.setValue(CockroachOothecaBlock.EGGS, eggs + 1), 3);
        return shrinkOothecaItem(itemEntity);
    }

    private static boolean shrinkOothecaItem(Entity itemEntity) {
        if (itemEntity instanceof net.minecraft.world.entity.item.ItemEntity item) {
            ItemStack stack = item.getItem();
            stack.shrink(1);
            if (!stack.isEmpty()) {
                item.setItem(stack);
                return false;
            }
        }
        itemEntity.discard();
        return true;
    }

    private static BlockPos findNearbyStackableWorldOotheca(ServerLevel level, Entity itemEntity) {
        BlockPos origin = itemEntity.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (BlockPos check : BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(1, 0, 1))) {
            if (!canStackWorldOotheca(level, check)) {
                continue;
            }
            double distance = itemEntity.position().distanceToSqr(check.getX() + 0.5D, itemEntity.getY(), check.getZ() + 0.5D);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = check.immutable();
            }
        }
        return best;
    }

    public static boolean isValidWorldOothecaSite(Level level, BlockPos pos) {
        return level.getBlockState(pos).isAir() && canLayOothecaAt(level, pos);
    }

    /** Environment-only rules for a single ootheca block position: light/sky, dryness, empty
     *  collision above and a sturdy floor below, and (last — see the class-level cost-order note)
     *  water within {@code OOTHECA_WATER_RADIUS}. Used standalone by block hatching ({@code
     *  CockroachOothecaBlock#buildingbridges$advanceHatch}), which is independent of EGGS/food/
     *  shelter — see {@link #canLayOothecaAt} for the full laying/stacking predicate. */
    public static boolean hasValidEnvironment(Level level, BlockPos pos) {
        if (lightAt(level, pos) > CockroachConfig.OOTHECA_MAX_LIGHT.get() || level.canSeeSky(pos)) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }

        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        if (!above.getCollisionShape(level, pos.above()).isEmpty()
                || !below.isFaceSturdy(level, pos.below(), Direction.UP)) {
            return false;
        }
        // Expensive radius^3 water scan LAST — every cheaper gate above must pass first.
        return hasWaterNear(level, pos);
    }

    /** A4/1a/1b: the ONE canonical predicate for whether an ootheca can be laid (fresh block) or
     *  stacked (existing block, EGGS &lt; 3) at {@code pos} — the roach AI's site search ({@code
     *  AlexsMobsCockroachGapMixin#buildingbridges$isSafeOothecaSite}) and every world-item planting
     *  path ({@link #isValidWorldOothecaSite}, {@link #canStackWorldOotheca}) route through this
     *  same check, so a site the roach picks is always a site an ootheca can actually land on.
     *  Cost order (cheapest first, matching {@link #hasValidEnvironment}'s own order): light /
     *  canSeeSky / fluid dryness / geometry, then nearby food, then shelter score, then the
     *  expensive radius^3 water scan LAST. */
    public static boolean canLayOothecaAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean stackable = state.is(BuildingBridgesBlocks.COCKROACH_OOTHECA.get())
                && state.getValue(CockroachOothecaBlock.EGGS) < 3;
        if (!stackable && !state.isAir()) {
            return false;
        }
        if (lightAt(level, pos) > CockroachConfig.OOTHECA_MAX_LIGHT.get() || level.canSeeSky(pos)) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        if (!above.getCollisionShape(level, pos.above()).isEmpty()
                || !below.isFaceSturdy(level, pos.below(), Direction.UP)) {
            return false;
        }
        if (!hasNearbyFood(level, pos) || shelterScore(level, pos) < OOTHECA_MIN_SHELTER_SCORE) {
            return false;
        }
        return hasWaterNear(level, pos);
    }

    /** 1b: places (flag 3) or stacks (EGGS+1 only, HATCH untouched) an ootheca directly as a
     *  world block — never as a loose {@code ItemEntity}. Used by the roach-side drop gate
     *  ({@code AlexsMobsCockroachGapMixin}'s {@code spawnAtLocation} wrap) so the only way an egg
     *  leaves a roach is already a placed/stacked block on a canonical site. */
    public static boolean tryLayOothecaAt(ServerLevel level, BlockPos pos) {
        if (!canLayOothecaAt(level, pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.is(BuildingBridgesBlocks.COCKROACH_OOTHECA.get())) {
            int eggs = state.getValue(CockroachOothecaBlock.EGGS);
            return level.setBlock(pos, state.setValue(CockroachOothecaBlock.EGGS, eggs + 1), 3);
        }
        return level.setBlock(pos, BuildingBridgesBlocks.COCKROACH_OOTHECA.get().defaultBlockState(), 3);
    }

    public static boolean tryPlaceContainerOotheca(Container container, ServerLevel level, BlockPos containerPos) {
        int slot = findOothecaSlot(container);
        if (slot < 0 || level.random.nextDouble() >= CockroachConfig.CONTAINER_OOTHECA_CHANCE.get()) {
            return false;
        }

        ItemStack stack = container.getItem(slot);
        if (stack.isEmpty()) {
            stack = createAlexsMobsOothecaStack(1);
            if (stack.isEmpty()) {
                return false;
            }
            prepareContainerOotheca(stack, containerPos, slot);
            container.setItem(slot, stack);
        } else {
            stack.grow(1);
            if (!hasContainerOothecaHatch(stack)) {
                prepareContainerOotheca(stack, containerPos, slot);
            }
        }
        container.setChanged();
        BlockEntity blockEntity = level.getBlockEntity(containerPos);
        if (blockEntity != null) {
            blockEntity.setChanged();
            level.sendBlockUpdated(containerPos, level.getBlockState(containerPos), level.getBlockState(containerPos), 3);
        }
        registerActiveContainerOotheca(level, containerPos);
        return true;
    }

    public static void tickTrackedContainerOothecas(ServerLevel level) {
        Set<BlockPos> positions = ACTIVE_CONTAINER_OOTHECAS.get(level.dimension());
        if (positions == null || positions.isEmpty()) {
            return;
        }

        boolean swarming = CockroachSwarmPressure.isSwarming(level);
        long gameTime = level.getGameTime();
        // Hatch progress is advanced in batches, staggered per container so the work spreads
        // across ticks. Swarming already batched by 20; the normal case now batches by 5 instead
        // of walking every slot of every active container every single tick.
        int batch = swarming ? CONTAINER_OOTHECA_SWARM_BATCH_TICKS : CONTAINER_OOTHECA_BATCH_TICKS;
        Set<BlockPos> copy = new HashSet<>(positions);
        for (BlockPos pos : copy) {
            int offset = Math.floorMod(pos.getX() * 31 + pos.getY() * 17 + pos.getZ(), batch);
            if ((gameTime + offset) % batch != 0) {
                continue;
            }
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(level, pos)) {
                positions.remove(pos);
                continue;
            }
            int ticks = batch;
            Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
            if (container == null) {
                positions.remove(pos);
                continue;
            }
            tickContainerOotheca(container, level, pos, ticks);
            if (!hasActiveContainerOotheca(container)) {
                positions.remove(pos);
            }
        }
    }

    public static void tickContainerOotheca(Container container, ServerLevel level, BlockPos containerPos, int ticks) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!isAlexsMobsOotheca(stack)) {
                continue;
            }
            if (!hasContainerOothecaHatch(stack)) {
                continue;
            }
            if (!isContainerOothecaStillValid(stack, level, containerPos, slot)) {
                clearContainerOothecaHatch(stack);
                container.setChanged();
                continue;
            }

            CompoundTag tag = stack.getOrCreateTag();
            long gameTime = level.getGameTime();
            if (tag.getLong(HATCH_LAST_TICK_KEY) == gameTime) {
                continue;
            }
            tag.putLong(HATCH_LAST_TICK_KEY, gameTime);

            int hatchTicks = Math.min(CockroachOothecaBlock.BUILDINGBRIDGES_HATCH_TICKS,
                    tag.getInt(HATCH_TICKS_KEY) + ticks);
            if (hatchTicks < CockroachOothecaBlock.BUILDINGBRIDGES_HATCH_TICKS) {
                tag.putInt(HATCH_TICKS_KEY, hatchTicks);
                continue;
            }
            tag.putInt(HATCH_TICKS_KEY, CockroachOothecaBlock.BUILDINGBRIDGES_HATCH_TICKS);

            if (countContainerCockroaches(level, containerPos) >= CockroachConfig.CONTAINER_HATCH_RESUME_POPULATION.get()) {
                continue;
            }

            stack.shrink(1);
            if (stack.isEmpty()) {
                container.setItem(slot, ItemStack.EMPTY);
            } else {
                clearContainerOothecaHatch(stack);
            }
            spawnBabyCockroaches(level, containerPos, 10 + level.random.nextInt(11), containerPos);
            container.setChanged();
            return;
        }
    }

    public static boolean removeAllContainerOothecaHatchData(Container container) {
        boolean changed = false;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (isAlexsMobsOotheca(stack) && hasContainerOothecaHatch(stack)) {
                clearContainerOothecaHatch(stack);
                changed = true;
            }
        }
        if (changed) {
            container.setChanged();
        }
        return changed;
    }

    public static void registerActiveContainerOotheca(ServerLevel level, BlockPos pos) {
        ACTIVE_CONTAINER_OOTHECAS.computeIfAbsent(level.dimension(), key -> new HashSet<>()).add(pos.immutable());
    }

    public static int countContainerCockroaches(Level level, BlockPos pos) {
        long key = pos.asLong();
        long gameTime = level.getGameTime();
        Map<Long, CountCache> counts = CONTAINER_COUNTS.computeIfAbsent(level.dimension(), ignored -> new HashMap<>());
        CountCache cache = counts.get(key);
        if (cache != null && cache.countedAt() + CONTAINER_COUNT_CACHE_TICKS > gameTime) {
            return cache.count();
        }

        int reserved = CockroachContainerReserve.count(level, pos);
        if (reserved > 0) {
            counts.put(key, new CountCache(gameTime, reserved));
            return reserved;
        }
        Set<Entity> counted = new HashSet<>();
        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos)) {
            AABB searchBox = new AABB(containerPos).inflate(0.75D);
            counted.addAll(level.getEntitiesOfClass(LivingEntity.class, searchBox,
                    entity -> entity instanceof CockroachContainerCampState campState
                            && campState.buildingbridges$isCampingInContainerAt(containerPos)));
        }
        int count = counted.size();
        counts.put(key, new CountCache(gameTime, count));
        if (counts.size() > 512) {
            counts.entrySet().removeIf(entry -> entry.getValue().countedAt() + 200L < gameTime);
        }
        return count;
    }

    public static void spawnBabyCockroaches(ServerLevel level, BlockPos origin, int count, BlockPos containerPos) {
        // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
        // not null, so a null check alone is dead; containsKey gates ids from absent mods.
        EntityType<?> entityType = ForgeRegistries.ENTITY_TYPES.containsKey(ALEX_COCKROACH)
                ? ForgeRegistries.ENTITY_TYPES.getValue(ALEX_COCKROACH) : null;
        if (entityType == null) {
            return;
        }

        for (int i = 0; i < count; i++) {
            Entity entity = entityType.create(level);
            if (!(entity instanceof AgeableMob baby)) {
                continue;
            }
            baby.setBaby(true);
            baby.moveTo(origin.getX() + 0.5D, origin.getY(), origin.getZ() + 0.5D,
                    level.random.nextFloat() * 360.0F, 0.0F);
            if (containerPos != null) {
                CockroachContainerReserve.store(level, containerPos, baby, false);
            } else {
                level.addFreshEntity(baby);
            }
        }
    }

    private static int findOothecaSlot(Container container) {
        int emptySlot = -1;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (isAlexsMobsOotheca(stack) && stack.getCount() < stack.getMaxStackSize()) {
                return slot;
            }
            if (stack.isEmpty() && emptySlot < 0) {
                emptySlot = slot;
            }
        }
        return emptySlot;
    }

    private static void prepareContainerOotheca(ItemStack stack, BlockPos containerPos, int slot) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putBoolean(HATCH_ACTIVE_KEY, true);
        tag.putInt(HATCH_TICKS_KEY, 0);
        tag.putInt(HATCH_SLOT_KEY, slot);
        tag.putInt(HATCH_POS_X_KEY, containerPos.getX());
        tag.putInt(HATCH_POS_Y_KEY, containerPos.getY());
        tag.putInt(HATCH_POS_Z_KEY, containerPos.getZ());
        tag.putLong(HATCH_LAST_TICK_KEY, -1L);
    }

    private static boolean hasContainerOothecaHatch(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(HATCH_ACTIVE_KEY);
    }

    private static boolean hasActiveContainerOotheca(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (isAlexsMobsOotheca(container.getItem(slot)) && hasContainerOothecaHatch(container.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isContainerOothecaStillValid(ItemStack stack, Level level, BlockPos containerPos, int slot) {
        CompoundTag tag = stack.getTag();
        if (tag == null || tag.getInt(HATCH_SLOT_KEY) != slot) {
            return false;
        }

        BlockPos origin = new BlockPos(
                tag.getInt(HATCH_POS_X_KEY),
                tag.getInt(HATCH_POS_Y_KEY),
                tag.getInt(HATCH_POS_Z_KEY));
        return CockroachGapNavigation.getCockroachStorageContainerPositions(level, origin).contains(containerPos.immutable())
                || CockroachGapNavigation.getCockroachStorageContainerPositions(level, containerPos).contains(origin.immutable());
    }

    private static void clearContainerOothecaHatch(ItemStack stack) {
        stack.removeTagKey(HATCH_ACTIVE_KEY);
        stack.removeTagKey(HATCH_TICKS_KEY);
        stack.removeTagKey(HATCH_SLOT_KEY);
        stack.removeTagKey(HATCH_POS_X_KEY);
        stack.removeTagKey(HATCH_POS_Y_KEY);
        stack.removeTagKey(HATCH_POS_Z_KEY);
        stack.removeTagKey(HATCH_LAST_TICK_KEY);
    }

    private static boolean hasWaterNear(Level level, BlockPos pos) {
        int radius = CockroachConfig.OOTHECA_WATER_RADIUS.get();
        for (BlockPos check : BlockPos.betweenClosed(pos.offset(-radius, -radius, -radius), pos.offset(radius, radius, radius))) {
            if (check.distSqr(pos) <= radius * radius && level.getFluidState(check).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private static int lightAt(Level level, BlockPos pos) {
        return Math.max(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
    }

    /** A4: moved out of {@code AlexsMobsCockroachGapMixin} so {@link #canLayOothecaAt} (and the
     *  roach's own site-preference scoring, which still calls this directly) share one copy. */
    public static boolean hasNearbyFood(Level level, BlockPos pos) {
        for (BlockPos check : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 2, 4))) {
            if (isFoodSource(level, check)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isFoodSource(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof CropBlock
                || state.getBlock() instanceof CocoaBlock
                || state.getBlock() instanceof SugarCaneBlock
                || state.is(Blocks.SPAWNER)) {
            return true;
        }

        Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
        if (container == null) {
            return false;
        }

        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (CockroachContainerFoodHelper.isContainerFood(container.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    /** A4: moved out of {@code AlexsMobsCockroachGapMixin} — shared by {@link #canLayOothecaAt}
     *  and the roach's own dark/site-preference scoring (light-shelter search, site ranking). */
    public static int shelterScore(Level level, BlockPos pos) {
        int score = level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty() ? 0 : 2;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(direction);
            if (!level.getBlockState(side).getCollisionShape(level, side).isEmpty()) {
                score++;
            }
        }
        return score;
    }

    private record CountCache(long countedAt, int count) {}
}
