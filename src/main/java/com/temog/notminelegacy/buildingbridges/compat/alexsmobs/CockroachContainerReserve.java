package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class CockroachContainerReserve {
    private static final String RESERVE_KEY = "BuildingBridgesCockroachReserve";
    private static final String ENTITY_KEY = "Entity";
    private static final String ENTRY_TIME_KEY = "EntryTime";
    private static final String CAMP_TICKS_KEY = "CampTicks";
    private static final String NO_FOOD_TICKS_KEY = "NoFoodTicks";
    private static final String FOOD_SLOT_KEY = "FoodSlot";
    private static final String SCAN_ORDER_KEY = "ScanOrder";
    private static final String SCAN_INDEX_KEY = "ScanIndex";
    private static final String SCAN_TICKS_KEY = "ScanTicks";
    private static final String EMERGENCY_KEY = "EmergencyShelter";
    private static final String ENTRY_FACE_KEY = "EntryFace";
    private static final String RELEASE_NEXT_TICK_KEY = "ReleaseOnNextTick";
    private static final String QUEUE_OOTHECA_AFTER_RELEASE_KEY = "QueueOothecaAfterRelease";
    private static final String LAST_TICK_KEY = "BuildingBridgesCockroachReserveLastTick";
    private static final String CONTAINER_SIGNATURE_KEY = "BuildingBridgesCockroachReserveSignature";
    private static final int SCAN_TICKS_PER_SLOT = 10;
    private static final int MAX_HEAVY_ACTIONS_PER_TICK = 2;
    private static final int CONTAINER_EFFECT_INTERVAL = 5;
    private static final int QUEUED_RELEASE_INTERVAL = 5;
    private static final ResourceLocation ALEX_COCKROACH = new ResourceLocation("alexsmobs", "cockroach");
    private static final Map<String, Long> CONTAINER_EFFECT_TIMES = new HashMap<>();

    private CockroachContainerReserve() {}

    public static boolean store(ServerLevel level, BlockPos pos, LivingEntity cockroach, boolean emergencyShelter) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return false;
        }
        CompoundTag data = blockEntity.getPersistentData();
        ListTag reserve = data.getList(RESERVE_KEY, Tag.TAG_COMPOUND);
        if (reserve.size() >= CockroachConfig.CONTAINER_MAX_POPULATION.get()) {
            return false;
        }

        CompoundTag entityTag = new CompoundTag();
        cockroach.saveWithoutId(entityTag);
        ResourceLocation typeId = EntityType.getKey(cockroach.getType());
        if (typeId != null) {
            entityTag.putString("id", typeId.toString());
        }
        entityTag.remove("UUID");
        entityTag.remove("Pos");
        entityTag.remove("Motion");

        CompoundTag entry = new CompoundTag();
        entry.put(ENTITY_KEY, entityTag);
        entry.putLong(ENTRY_TIME_KEY, level.getGameTime());
        entry.putInt(CAMP_TICKS_KEY, 0);
        entry.putInt(NO_FOOD_TICKS_KEY, 0);
        entry.putInt(FOOD_SLOT_KEY, -1);
        entry.putBoolean(EMERGENCY_KEY, emergencyShelter);
        entry.putString(ENTRY_FACE_KEY, CockroachGapNavigation.getEntryFace(pos, cockroach.position()).getName());
        reserve.add(entry);
        data.put(RESERVE_KEY, reserve);
        data.putLong(LAST_TICK_KEY, level.getGameTime());
        Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
        ensureContainerFoodScan(data, container);
        data.putInt(CONTAINER_SIGNATURE_KEY, containerSignature(container));
        markChanged(level, pos, blockEntity);
        register(level, pos);
        playContainerEffects(level, pos);
        return true;
    }

    public static void tickTracked(ServerLevel level) {
        for (BlockPos pos : CockroachContainerReserveTracker.positions(level)) {
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(level, pos)) {
                CockroachContainerReserveTracker.unregister(level, pos);
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity == null) {
                CockroachContainerReserveTracker.unregister(level, pos);
                continue;
            }
            int count = getReserve(blockEntity).size();
            if (count <= 0) {
                CockroachContainerReserveTracker.unregister(level, pos);
                continue;
            }

            long gameTime = level.getGameTime();
            long lastTick = blockEntity.getPersistentData().getLong(LAST_TICK_KEY);
            if (lastTick <= 0L) {
                blockEntity.getPersistentData().putLong(LAST_TICK_KEY, gameTime);
                markChanged(level, pos, blockEntity, false);
                continue;
            }

            long elapsed = gameTime - lastTick;
            // Cheap gate first: every possible interval is >= the smaller of the queued-release
            // interval and the maintenance interval, so below that we can skip without walking
            // the reserve list twice (hasQueuedReleases + hasScanningEntries) for every tracked
            // container on every server tick. Same outcome, far fewer NBT walks.
            int maintenance = maintenanceInterval(level, count);
            if (elapsed < Math.min(QUEUED_RELEASE_INTERVAL, maintenance)) {
                continue;
            }
            int interval = hasQueuedReleases(blockEntity)
                    ? QUEUED_RELEASE_INTERVAL
                    : hasScanningEntries(blockEntity) ? SCAN_TICKS_PER_SLOT : maintenance;
            if (elapsed < interval) {
                continue;
            }
            blockEntity.getPersistentData().putLong(LAST_TICK_KEY, gameTime);
            tick(level, pos, (int) Math.min(elapsed, 2400L));
            if (getReserve(blockEntity).isEmpty()) {
                CockroachContainerReserveTracker.unregister(level, pos);
            }
        }
    }

    public static void tick(ServerLevel level, BlockPos pos, int ticks) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return;
        }
        ListTag reserve = getReserve(blockEntity);
        if (reserve.isEmpty()) {
            return;
        }

        Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
        boolean changed = false;
        boolean updateClients = false;
        boolean hasScanningEntries = false;
        int heavyActions = 0;
        int signature = containerSignature(container);
        CompoundTag data = blockEntity.getPersistentData();
        if (data.getInt(CONTAINER_SIGNATURE_KEY) != signature) {
            handleContainerChanged(level, pos, reserve, container, data);
            data.putInt(CONTAINER_SIGNATURE_KEY, signature);
            changed = true;
            updateClients = true;
        }

        for (int i = reserve.size() - 1; i >= 0; i--) {
            CompoundTag entry = reserve.getCompound(i);
            if (!CockroachConfig.bridgeEnabled()) {
                // Bridge master off: release without consuming food or queueing an ootheca.
                entry.putBoolean(QUEUE_OOTHECA_AFTER_RELEASE_KEY, false);
                entry.putBoolean(RELEASE_NEXT_TICK_KEY, true);
            }
            if (entry.getBoolean(RELEASE_NEXT_TICK_KEY)) {
                if (heavyActions >= MAX_HEAVY_ACTIONS_PER_TICK) {
                    continue;
                }
                release(level, pos, entry, true, i);
                reserve.remove(i);
                changed = true;
                updateClients = true;
                heavyActions++;
                continue;
            }
            tickStoredAge(entry, ticks);
            int foodSlot = entry.getInt(FOOD_SLOT_KEY);

            if (foodSlot < 0) {
                hasScanningEntries = true;
                changed = true;
                continue;
            }

            if (!isClaimedFoodSlotStillValid(container, reserve, entry, foodSlot)) {
                if (level.random.nextDouble() < 0.2D) {
                    if (heavyActions >= MAX_HEAVY_ACTIONS_PER_TICK) {
                        continue;
                    }
                    release(level, pos, entry, true, i);
                    reserve.remove(i);
                    updateClients = true;
                    heavyActions++;
                } else {
                    entry.putInt(FOOD_SLOT_KEY, -1);
                    entry.putInt(CAMP_TICKS_KEY, 0);
                    resetContainerFoodScan(data, container);
                }
                changed = true;
                continue;
            }

            int campTicks = entry.getInt(CAMP_TICKS_KEY) + ticks;
            entry.putInt(CAMP_TICKS_KEY, campTicks);
            if (campTicks < CockroachConfig.containerFoodTicks()) {
                changed = true;
                continue;
            }
            if (heavyActions >= MAX_HEAVY_ACTIONS_PER_TICK) {
                changed = true;
                continue;
            }
            if (!consumeContainerFood(container, foodSlot)) {
                entry.putInt(FOOD_SLOT_KEY, -1);
                resetContainerFoodScan(data, container);
                changed = true;
                continue;
            }
            data.putInt(CONTAINER_SIGNATURE_KEY, containerSignature(container));
            updateClients = true;
            heavyActions++;

            entry.putInt(CAMP_TICKS_KEY, 0);
            if (isStoredBaby(entry)) {
                entry.getCompound(ENTITY_KEY).putInt("Age", 0);
                if (level.random.nextDouble() < 0.4D) {
                    release(level, pos, entry, false, i);
                    reserve.remove(i);
                    updateClients = true;
                }
            } else {
                // Fix 1f: queue instead of dropping a loose item at the release position — roll
                // BEFORE release() and stamp the flag onto `entry` (the same entity tag release()
                // reads), the same QUEUE_OOTHECA_AFTER_RELEASE_KEY hook release() already checks and
                // acts on (nothing ever set it true before now). release() then calls
                // buildingbridges$queueOothecaAfterContainerRelease on the freshly-released roach,
                // which walks it to a validated site instead of an ootheca ItemEntity ever spawning.
                if (level.random.nextDouble() < CockroachConfig.containerOothecaChance()) {
                    entry.putBoolean(QUEUE_OOTHECA_AFTER_RELEASE_KEY, true);
                }
                release(level, pos, entry, false, i);
                reserve.remove(i);
                updateClients = true;
            }
            changed = true;
        }

        if (hasScanningEntries && tickContainerFoodScan(level, reserve, container, data, ticks)) {
            changed = true;
        }

        if (changed) {
            blockEntity.getPersistentData().put(RESERVE_KEY, reserve);
            markChanged(level, pos, blockEntity, updateClients);
        }
    }

    public static int count(Level level, BlockPos pos) {
        int count = 0;
        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos)) {
            BlockEntity blockEntity = level.getBlockEntity(containerPos);
            if (blockEntity != null) {
                count += getReserve(blockEntity).size();
            }
        }
        return count;
    }

    public static int countTracked(ServerLevel level) {
        int count = 0;
        for (BlockPos pos : CockroachContainerReserveTracker.positions(level)) {
            count += count(level, pos);
        }
        return count;
    }

    public static boolean hasReserve(BlockEntity blockEntity) {
        return blockEntity != null && !getReserve(blockEntity).isEmpty();
    }

    public static int releaseRandom(Level level, Iterable<BlockPos> positions, double chancePerCockroach, boolean frantic) {
        return releaseRandom(level, positions, chancePerCockroach, frantic, false);
    }

    private static int releaseRandom(Level level, Iterable<BlockPos> positions, double chancePerCockroach, boolean frantic, boolean immediate) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return 0;
        }
        int released = 0;
        for (BlockPos pos : positions) {
            BlockEntity blockEntity = serverLevel.getBlockEntity(pos);
            if (blockEntity == null) {
                continue;
            }
            ListTag reserve = getReserve(blockEntity);
            boolean changed = false;
            for (int i = reserve.size() - 1; i >= 0; i--) {
                if (chancePerCockroach < 1.0D && serverLevel.random.nextDouble() >= chancePerCockroach) {
                    continue;
                }
                CompoundTag entry = reserve.getCompound(i);
                if (immediate) {
                    release(serverLevel, pos, entry, frantic, i);
                    reserve.remove(i);
                } else {
                    entry.putBoolean(RELEASE_NEXT_TICK_KEY, true);
                }
                released++;
                changed = true;
            }
            if (changed) {
                blockEntity.getPersistentData().put(RESERVE_KEY, reserve);
                markChanged(serverLevel, pos, blockEntity, true);
            }
        }
        return released;
    }

    public static int releaseAll(ServerLevel level, BlockPos pos, boolean frantic) {
        return releaseRandom(level, CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos), 1.0D, frantic, true);
    }

    public static void register(ServerLevel level, BlockPos pos) {
        CockroachContainerReserveTracker.register(level, pos);
    }

    private static Vec3 release(ServerLevel level, BlockPos pos, CompoundTag entry, boolean frantic, int index) {
        Optional<Entity> created = EntityType.create(entry.getCompound(ENTITY_KEY), level);
        Entity entity = created.orElseGet(() -> {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            EntityType<?> fallbackType = ForgeRegistries.ENTITY_TYPES.containsKey(ALEX_COCKROACH)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(ALEX_COCKROACH) : null;
            return fallbackType == null ? null : fallbackType.create(level);
        });
        if (!(entity instanceof LivingEntity cockroach)) {
            return null;
        }
        Vec3 spawnPos = findReleasePosition(level, pos, Direction.byName(entry.getString(ENTRY_FACE_KEY)), index);
        cockroach.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, level.random.nextFloat() * 360.0F, 0.0F);
        if (entry.getBoolean(QUEUE_OOTHECA_AFTER_RELEASE_KEY)
                && cockroach instanceof CockroachContainerCampState campState) {
            campState.buildingbridges$queueOothecaAfterContainerRelease(pos);
        }
        if (frantic) {
            double dx = spawnPos.x - (pos.getX() + 0.5D);
            double dz = spawnPos.z - (pos.getZ() + 0.5D);
            cockroach.setDeltaMovement(dx * 0.35D, 0.0D, dz * 0.35D);
        }
        level.addFreshEntity(cockroach);
        // Released next to the container it just left — without this, the fresh entity re-passes
        // buildingbridges$canEnterContainerCamp on its very next tick (it round-trips through NBT,
        // so any per-entity cooldown would not survive this anyway).
        CockroachGapNavigation.markContainerExited(level, pos);
        playContainerEffects(level, pos);
        return spawnPos;
    }

    private static Vec3 findReleasePosition(ServerLevel level, BlockPos pos, Direction preferredFace, int index) {
        List<Direction> directions = new ArrayList<>();
        if (preferredFace != null) {
            directions.add(preferredFace);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (direction != preferredFace) {
                directions.add(direction);
            }
        }
        for (Direction direction : directions) {
            BlockPos base = pos.relative(direction);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos candidate = base.above(dy);
                Vec3 target = new Vec3(
                        candidate.getX() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D,
                        candidate.getY(),
                        candidate.getZ() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D);
                AABB bounds = new AABB(target.x - 0.2D, target.y, target.z - 0.2D,
                        target.x + 0.2D, target.y + 0.35D, target.z + 0.2D);
                if (level.noCollision(bounds) && level.getFluidState(candidate).isEmpty()) {
                    return target;
                }
            }
        }
        return new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
    }

    private static int maintenanceInterval(ServerLevel level, int count) {
        int interval = Math.max(1, CockroachConfig.CONTAINER_MAINTENANCE_INTERVAL.get());
        if (count >= CockroachSwarmPressure.CONTAINER_FULLNESS_PRESSURE_THRESHOLD) {
            interval *= 4;
        }
        return Math.min(interval, 2400);
    }

    private static void tickStoredAge(CompoundTag entry, int ticks) {
        CompoundTag entity = entry.getCompound(ENTITY_KEY);
        int age = entity.getInt("Age");
        if (age < 0) {
            entity.putInt("Age", Math.min(0, age + ticks));
        } else if (age > 0) {
            entity.putInt("Age", Math.max(0, age - ticks));
        }
    }

    private static boolean isStoredBaby(CompoundTag entry) {
        return entry.getCompound(ENTITY_KEY).getInt("Age") < 0;
    }

    private static boolean tickContainerFoodScan(ServerLevel level, ListTag reserve,
            Container container, CompoundTag data, int ticks) {
        if (container == null || container.getContainerSize() <= 0) {
            queueUnassignedScannersForRelease(reserve);
            return false;
        }
        if (!data.contains(SCAN_ORDER_KEY, Tag.TAG_INT_ARRAY)
                || data.getIntArray(SCAN_ORDER_KEY).length != container.getContainerSize()) {
            resetContainerFoodScan(data, container);
        }

        boolean changed = false;
        int[] order = data.getIntArray(SCAN_ORDER_KEY);
        int index = data.getInt(SCAN_INDEX_KEY);
        int scanTicks = data.getInt(SCAN_TICKS_KEY) + ticks;
        while (scanTicks >= SCAN_TICKS_PER_SLOT && index < order.length) {
            scanTicks -= SCAN_TICKS_PER_SLOT;
            int slot = order[index++];
            if (!isContainerFoodSlotValid(container, slot)) {
                continue;
            }
            int available = container.getItem(slot).getCount() - countClaimants(reserve, slot, null);
            if (available <= 0) {
                continue;
            }
            changed |= assignScanningEntriesToSlot(level, reserve, slot, available);
            if (!hasScanningEntries(reserve)) {
                break;
            }
        }
        data.putInt(SCAN_INDEX_KEY, index);
        data.putInt(SCAN_TICKS_KEY, scanTicks);
        if (index >= order.length && hasScanningEntries(reserve)) {
            queueUnassignedScannersForRelease(reserve);
            changed = true;
        }
        return changed;
    }

    private static void ensureContainerFoodScan(CompoundTag data, Container container) {
        int size = container == null ? 0 : container.getContainerSize();
        if (!data.contains(SCAN_ORDER_KEY, Tag.TAG_INT_ARRAY)
                || data.getIntArray(SCAN_ORDER_KEY).length != size) {
            resetContainerFoodScan(data, container);
        }
    }

    private static void resetContainerFoodScan(CompoundTag data, Container container) {
        int size = container == null ? 0 : container.getContainerSize();
        List<Integer> slots = new ArrayList<>(size);
        for (int slot = 0; slot < size; slot++) {
            slots.add(slot);
        }
        Collections.shuffle(slots);
        int[] order = new int[size];
        for (int i = 0; i < size; i++) {
            order[i] = slots.get(i);
        }
        data.put(SCAN_ORDER_KEY, new IntArrayTag(order));
        data.putInt(SCAN_INDEX_KEY, 0);
        data.putInt(SCAN_TICKS_KEY, 0);
    }

    private static boolean assignScanningEntriesToSlot(ServerLevel level, ListTag reserve, int slot, int available) {
        boolean changed = false;
        int start = reserve.isEmpty() ? 0 : level.random.nextInt(reserve.size());
        for (int pass = 0; pass < reserve.size() && available > 0; pass++) {
            CompoundTag entry = reserve.getCompound((start + pass) % reserve.size());
            if (entry.getBoolean(RELEASE_NEXT_TICK_KEY) || entry.getInt(FOOD_SLOT_KEY) >= 0) {
                continue;
            }
            entry.putInt(FOOD_SLOT_KEY, slot);
            entry.putInt(CAMP_TICKS_KEY, 0);
            entry.putInt(NO_FOOD_TICKS_KEY, 0);
            available--;
            changed = true;
        }
        return changed;
    }

    private static void queueUnassignedScannersForRelease(ListTag reserve) {
        for (int i = 0; i < reserve.size(); i++) {
            CompoundTag entry = reserve.getCompound(i);
            if (entry.getInt(FOOD_SLOT_KEY) < 0) {
                entry.putBoolean(RELEASE_NEXT_TICK_KEY, true);
            }
        }
    }

    private static void handleContainerChanged(ServerLevel level, BlockPos pos, ListTag reserve, Container container, CompoundTag data) {
        boolean resetScan = false;
        for (int i = 0; i < reserve.size(); i++) {
            CompoundTag entry = reserve.getCompound(i);
            int foodSlot = entry.getInt(FOOD_SLOT_KEY);
            if (foodSlot < 0) {
                resetScan = true;
            } else if (!isClaimedFoodSlotStillValid(container, reserve, entry, foodSlot)) {
                if (level.random.nextDouble() < 0.2D) {
                    entry.putBoolean(RELEASE_NEXT_TICK_KEY, true);
                } else {
                    entry.putInt(FOOD_SLOT_KEY, -1);
                    entry.putInt(CAMP_TICKS_KEY, 0);
                    resetScan = true;
                }
            }
        }
        if (resetScan) {
            resetContainerFoodScan(data, container);
        }
    }

    private static boolean hasScanningEntries(BlockEntity blockEntity) {
        return hasScanningEntries(getReserve(blockEntity));
    }

    private static boolean hasQueuedReleases(BlockEntity blockEntity) {
        ListTag reserve = getReserve(blockEntity);
        for (int i = 0; i < reserve.size(); i++) {
            if (reserve.getCompound(i).getBoolean(RELEASE_NEXT_TICK_KEY)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasScanningEntries(ListTag reserve) {
        for (int i = 0; i < reserve.size(); i++) {
            CompoundTag entry = reserve.getCompound(i);
            if (!entry.getBoolean(RELEASE_NEXT_TICK_KEY) && entry.getInt(FOOD_SLOT_KEY) < 0) {
                return true;
            }
        }
        return false;
    }

    private static ListTag getReserve(BlockEntity blockEntity) {
        return blockEntity.getPersistentData().getList(RESERVE_KEY, Tag.TAG_COMPOUND);
    }

    private static boolean isContainerFoodSlotValid(Container container, int slot) {
        return container != null
                && slot >= 0
                && slot < container.getContainerSize()
                && CockroachContainerFoodHelper.isContainerFood(container.getItem(slot));
    }

    private static boolean isClaimableFoodSlot(Container container, ListTag reserve, int slot) {
        if (!isContainerFoodSlotValid(container, slot)) {
            return false;
        }
        return countClaimants(reserve, slot, null) < container.getItem(slot).getCount();
    }

    private static boolean isClaimedFoodSlotStillValid(Container container, ListTag reserve, CompoundTag entry, int slot) {
        if (!isContainerFoodSlotValid(container, slot)) {
            return false;
        }
        return countClaimants(reserve, slot, entry) < container.getItem(slot).getCount();
    }

    private static int countClaimants(ListTag reserve, int slot, CompoundTag excluded) {
        int count = 0;
        for (int i = 0; i < reserve.size(); i++) {
            CompoundTag other = reserve.getCompound(i);
            if (other == excluded) {
                continue;
            }
            if (other.getInt(FOOD_SLOT_KEY) == slot) {
                count++;
            }
        }
        return count;
    }

    private static int containerSignature(Container container) {
        if (container == null) {
            return 0;
        }
        int hash = 1;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            ResourceLocation id = stack.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(stack.getItem());
            hash = 31 * hash + (id == null ? 0 : id.hashCode());
            hash = 31 * hash + stack.getCount();
            hash = 31 * hash + (stack.getTag() == null ? 0 : stack.getTag().hashCode());
        }
        return hash;
    }

    private static boolean consumeContainerFood(Container container, int slot) {
        if (!isContainerFoodSlotValid(container, slot)) {
            return false;
        }
        ItemStack stack = container.getItem(slot);
        stack.shrink(1);
        if (stack.isEmpty()) {
            container.setItem(slot, ItemStack.EMPTY);
        }
        container.setChanged();
        return true;
    }

    private static void playContainerEffects(ServerLevel level, BlockPos pos) {
        long gameTime = level.getGameTime();
        String key = level.dimension().location() + ":" + pos.asLong();
        Long lastEffect = CONTAINER_EFFECT_TIMES.get(key);
        if (lastEffect != null && lastEffect + CONTAINER_EFFECT_INTERVAL > gameTime) {
            return;
        }
        CONTAINER_EFFECT_TIMES.put(key, gameTime);
        if (CONTAINER_EFFECT_TIMES.size() > 512) {
            CONTAINER_EFFECT_TIMES.entrySet().removeIf(entry -> entry.getValue() + 200L < gameTime);
        }
        level.levelEvent(2001, pos, net.minecraft.world.level.block.Block.getId(level.getBlockState(pos).isAir()
                ? Blocks.CHEST.defaultBlockState()
                : level.getBlockState(pos)));
    }

    private static void markChanged(ServerLevel level, BlockPos pos, BlockEntity blockEntity) {
        markChanged(level, pos, blockEntity, true);
    }

    private static void markChanged(ServerLevel level, BlockPos pos, BlockEntity blockEntity, boolean updateClients) {
        blockEntity.setChanged();
        if (updateClients) {
            level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
        }
    }
}
