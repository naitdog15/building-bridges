package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.Container;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CockroachGapNavigation extends GroundPathNavigation {
    private static final double WIDTH = 0.4D;
    private static final double HEIGHT = 0.3D;
    private static final double HALF_WIDTH = WIDTH * 0.5D;
    private static final double EPSILON = 1.0E-4D;
    private static final double PASSAGE_SPEED_SCALE = 0.25D;
    private static final double BURROW_SPEED_SCALE = 0.01D;
    private static final double[] GAP_SAMPLE_POINTS = {0.2D, 0.35D, 0.5D, 0.65D, 0.8D};
    private static final TagKey<Block> QUARK_CORUNDUM = blockTag("quark", "corundum");
    private static final TagKey<Block> QUARK_HEDGES = blockTag("quark", "hedges");
    private static final TagKey<Block> QUARK_HOLLOW_LOGS = blockTag("quark", "hollow_logs");
    private static final int BLOCK_TRAIT_CACHE_LIMIT = 4096;
    private static final Map<BlockState, BlockTraits> BLOCK_TRAITS = new HashMap<>();
    private BlockPos lastRedirectNode;
    private Vec3 lastRedirectTarget;
    private boolean lastRedirectBurrowing;

    public CockroachGapNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new CockroachGapNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    @Override
    public void tick() {
        super.tick();
        this.redirectMoveTargetToPassageGap();
    }

    public static boolean isCockroachPassageBlock(BlockGetter level, BlockPos pos) {
        BlockTraits traits = getBlockTraits(level, pos);
        return !traits.openPath() && (traits.hasGap() || traits.isStep() || traits.isHollowLog());
    }

    public static BlockPos findPassageBlock(Mob mob) {
        BlockPos current = findPassageBlock(mob.level(), mob.getBoundingBox().inflate(0.02D, 0.02D, 0.02D));
        if (current != null) {
            return current;
        }

        Vec3 horizontal = mob.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D);
        if (horizontal.lengthSqr() < 1.0E-4D) {
            horizontal = Vec3.directionFromRotation(0.0F, mob.getYRot()).multiply(1.0D, 0.0D, 1.0D);
        }
        if (horizontal.lengthSqr() < 1.0E-4D) {
            return null;
        }

        Vec3 ahead = horizontal.normalize().scale(0.35D);
        return findPassageBlock(mob.level(), mob.getBoundingBox().move(ahead).inflate(0.02D, 0.02D, 0.02D));
    }

    public static Vec3 findPassageTarget(Mob mob) {
        BlockPos passageBlock = findPassageBlock(mob);
        if (passageBlock == null) {
            return null;
        }

        Vec3 gap = findGapTarget(mob.level(), passageBlock, mob.position());
        if (gap == null) {
            return Vec3.atBottomCenterOf(passageBlock);
        }
        return gap;
    }

    public static BlockPos findBurrowBlock(Mob mob) {
        BlockPos current = findBurrowBlock(mob, mob.level(), mob.getBoundingBox().inflate(0.02D, 0.02D, 0.02D), mob.position());
        if (current != null) {
            return current;
        }

        Vec3 horizontal = mob.getDeltaMovement().multiply(1.0D, 0.0D, 1.0D);
        if (horizontal.lengthSqr() < 1.0E-4D) {
            horizontal = Vec3.directionFromRotation(0.0F, mob.getYRot()).multiply(1.0D, 0.0D, 1.0D);
        }
        if (horizontal.lengthSqr() < 1.0E-4D) {
            return null;
        }

        Vec3 ahead = horizontal.normalize().scale(0.35D);
        return findBurrowBlock(mob, mob.level(), mob.getBoundingBox().move(ahead).inflate(0.02D, 0.02D, 0.02D), mob.position());
    }

    public static Vec3 findBurrowTarget(Mob mob) {
        BlockPos burrowBlock = findBurrowBlock(mob);
        if (burrowBlock == null) {
            return null;
        }

        Direction entryFace = getEntryFace(burrowBlock, mob.position());
        Direction exitFace = getExitFace(mob.level(), burrowBlock, entryFace);
        return exitFace == null ? Vec3.atBottomCenterOf(burrowBlock) : getExitTarget(burrowBlock, exitFace);
    }

    public static boolean canBurrowThroughSolidBlock(Mob mob) {
        if (mob.getTarget() != null || mob.isAggressive() || mob.isOnFire()) {
            return false;
        }
        return mob.getLastHurtByMob() == null || !mob.getLastHurtByMob().isAlive()
                || mob.distanceToSqr(mob.getLastHurtByMob()) > 256.0D;
    }

    public static Vec3 findGapTarget(BlockGetter level, BlockPos pos, Vec3 from) {
        if (isCockroachHollowLog(level, pos)) {
            return Vec3.atBottomCenterOf(pos);
        }
        return findGapCenter(level, pos, from);
    }

    private static BlockPos findPassageBlock(BlockGetter level, AABB bounds) {
        int minX = Mth.floor(bounds.minX);
        int minY = Mth.floor(bounds.minY);
        int minZ = Mth.floor(bounds.minZ);
        int maxX = Mth.floor(bounds.maxX);
        int maxY = Mth.floor(bounds.maxY);
        int maxZ = Mth.floor(bounds.maxZ);

        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (isCockroachPassageBlock(level, pos)) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static BlockPos findBurrowBlock(Mob mob, BlockGetter level, AABB bounds, Vec3 from) {
        int minX = Mth.floor(bounds.minX);
        int minY = Mth.floor(bounds.minY);
        int minZ = Mth.floor(bounds.minZ);
        int maxX = Mth.floor(bounds.maxX);
        int maxY = Mth.floor(bounds.maxY);
        int maxZ = Mth.floor(bounds.maxZ);

        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (isCockroachBurrowBlock(level, pos)
                    && ((canBurrowThroughSolidBlock(mob) && hasBurrowEntryAndExit(level, pos, from))
                    || hasStorageCampEntry(mob, level, pos, from))) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean hasCockroachGap(BlockGetter level, BlockPos pos) {
        return getBlockTraits(level, pos).hasGap();
    }

    private static Vec3 findGapCenter(BlockGetter level, BlockPos pos, Vec3 from) {
        VoxelShape blockShape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (blockShape.isEmpty()) {
            return Vec3.atBottomCenterOf(pos);
        }

        double sumX = 0.0D;
        double sumZ = 0.0D;
        int samples = 0;
        double bestX = 0.5D;
        double bestZ = 0.5D;
        double bestDistance = Double.MAX_VALUE;

        for (double x : GAP_SAMPLE_POINTS) {
            for (double z : GAP_SAMPLE_POINTS) {
                AABB cockroachSpace = new AABB(
                        x - HALF_WIDTH,
                        EPSILON,
                        z - HALF_WIDTH,
                        x + HALF_WIDTH,
                        HEIGHT,
                        z + HALF_WIDTH
                );
                if (Shapes.joinIsNotEmpty(blockShape, Shapes.create(cockroachSpace), BooleanOp.AND)) {
                    continue;
                }

                double worldX = pos.getX() + x;
                double worldZ = pos.getZ() + z;
                double distance = from.distanceToSqr(worldX, from.y, worldZ);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestX = x;
                    bestZ = z;
                }
                sumX += x;
                sumZ += z;
                samples++;
            }
        }

        if (samples <= 0) {
            return null;
        }

        double localX = samples >= 3 ? sumX / samples : bestX;
        double localZ = samples >= 3 ? sumZ / samples : bestZ;
        return new Vec3(pos.getX() + localX, pos.getY(), pos.getZ() + localZ);
    }

    private static boolean isCockroachStepBlock(BlockGetter level, BlockPos pos) {
        return getBlockTraits(level, pos).isStep();
    }

    public static boolean isCockroachBurrowBlock(BlockGetter level, BlockPos pos) {
        return getBlockTraits(level, pos).isBurrow();
    }

    public static boolean isCockroachStorageCampBlock(BlockGetter level, BlockPos pos) {
        if (!isCockroachStorageContainerBlock(level, pos)) {
            return false;
        }

        Container container = getCockroachStorageContainer(level, pos);
        if (container == null) {
            return false;
        }

        return CockroachContainerFoodHelper.hasContainerFood(container);
    }

    public static boolean isCockroachStorageContainerBlock(BlockGetter level, BlockPos pos) {
        return getBlockTraits(level, pos).isStorageContainer();
    }

    public static Container getCockroachStorageContainer(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof ChestBlock chestBlock && level instanceof Level world) {
            Container container = ChestBlock.getContainer(chestBlock, state, world, pos, false);
            if (container != null) {
                return container;
            }
        }

        BlockEntity blockEntity = level.getBlockEntity(pos);
        return blockEntity instanceof Container container ? container : null;
    }

    public static List<BlockPos> getCockroachStorageContainerPositions(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos connected = pos.relative(ChestBlock.getConnectedDirection(state));
            if (isCockroachStorageContainerBlock(level, connected)) {
                return List.of(pos.immutable(), connected.immutable());
            }
        }
        return List.of(pos.immutable());
    }

    /** How long a container stays "just vacated" after a cockroach exits/is released from it — see
     *  {@link #markContainerExited} / {@link #isContainerReentryOnCooldown}. Without this, a
     *  released cockroach is placed touching-adjacent to the container it just left and passes the
     *  entry check on its very next tick, producing an instant re-enter/eject loop (and, since the
     *  entry/exit sound+particles are unthrottled, a burst of block-break effects with it). */
    public static final int CONTAINER_REENTRY_COOLDOWN_TICKS = 60;
    private static final int CONTAINER_EXIT_TIME_CACHE_LIMIT = 512;
    private static final Map<String, Long> CONTAINER_EXIT_TIMES = new HashMap<>();

    /** Stamps {@code pos} and, for a double chest, its linked half as just-vacated at the current
     *  game time. Called from every place a cockroach leaves a container camp: the live mixin exit,
     *  the NBT reserve release, and the container-break respawn — the latter two discard/recreate
     *  the entity, so this cooldown has to live outside it to survive them. */
    public static void markContainerExited(Level level, BlockPos pos) {
        if (level.isClientSide || pos == null) {
            return;
        }
        long gameTime = level.getGameTime();
        for (BlockPos containerPos : getCockroachStorageContainerPositions(level, pos)) {
            CONTAINER_EXIT_TIMES.put(containerExitKey(level, containerPos), gameTime);
        }
        if (CONTAINER_EXIT_TIMES.size() > CONTAINER_EXIT_TIME_CACHE_LIMIT) {
            CONTAINER_EXIT_TIMES.entrySet().removeIf(entry -> entry.getValue() + 200L < gameTime);
        }
    }

    /** True while {@code pos} is still within {@link #CONTAINER_REENTRY_COOLDOWN_TICKS} of its last
     *  {@link #markContainerExited} call. */
    public static boolean isContainerReentryOnCooldown(Level level, BlockPos pos) {
        Long lastExit = CONTAINER_EXIT_TIMES.get(containerExitKey(level, pos));
        return lastExit != null && level.getGameTime() - lastExit < CONTAINER_REENTRY_COOLDOWN_TICKS;
    }

    private static String containerExitKey(Level level, BlockPos pos) {
        return level.dimension().location() + ":" + pos.asLong();
    }

    private static boolean isCoralBlock(BlockState state, String path) {
        return state.is(BlockTags.CORAL_BLOCKS)
                || path.endsWith("_coral_block")
                || path.endsWith("_coral")
                || path.endsWith("_coral_fan")
                || path.endsWith("_coral_wall_fan");
    }

    private static boolean isTrialSpawner(String namespace, String path) {
        return namespace.equals("ntrials") && (path.equals("trial_spawner") || path.equals("trial_spawner_boss"));
    }

    private static boolean isBlockId(ResourceLocation blockId, String namespace, String path) {
        return blockId != null && blockId.getNamespace().equals(namespace) && blockId.getPath().equals(path);
    }

    private static boolean isCockroachHollowLog(BlockGetter level, BlockPos pos) {
        return getBlockTraits(level, pos).isHollowLog();
    }

    private static TagKey<Block> blockTag(String namespace, String path) {
        return TagKey.create(Registries.BLOCK, new ResourceLocation(namespace, path));
    }

    public static boolean hasBurrowEntryAndExit(BlockGetter level, BlockPos pos, Vec3 from) {
        Direction entryFace = getEntryFace(pos, from);
        return level.getBlockState(pos.relative(entryFace)).isAir()
                && getExitFace(level, pos, entryFace) != null;
    }

    public static boolean hasStorageCampEntry(BlockGetter level, BlockPos pos, Vec3 from) {
        return isCockroachStorageContainerBlock(level, pos)
                && level.getBlockState(pos.relative(getEntryFace(pos, from))).isAir();
    }

    public static boolean hasStorageCampEntry(Mob mob, BlockGetter level, BlockPos pos, Vec3 from) {
        return isCockroachStorageContainerBlock(level, pos)
                && level.getBlockState(pos.relative(getEntryFace(pos, from))).isAir();
    }

    /** A9/A2 amendment: threats only. This used to also fire on raw block/sky light > 7, but once
     *  {@code Integer.MIN_VALUE} memo-stamp overflow is fixed elsewhere (A2) every roach standing
     *  under open sky would satisfy that raw-light clause and this method would veto
     *  {@code CockroachDarknessGuiderGoal} in favour of sprinting to a container on every single
     *  roll. Light-driven shelter-seeking is owned by {@code seekShelterFromLight} and the guider;
     *  this predicate is reserved for genuine emergencies — a target, aggression, fire, a live
     *  recent attacker within 16 blocks, or a bug pheromone threat. */
    public static boolean isEmergencyContainerShelter(Mob mob) {
        return mob.getTarget() != null
                || mob.isAggressive()
                || mob.isOnFire()
                || (mob.getLastHurtByMob() != null && mob.getLastHurtByMob().isAlive()
                        && mob.distanceToSqr(mob.getLastHurtByMob()) <= 256.0D)
                || CockroachPheromoneHelper.hasBugPheromoneSourceNearby(mob, 8.0D);
    }

    public static Direction getEntryFace(BlockPos pos, Vec3 from) {
        double dx = from.x - (pos.getX() + 0.5D);
        double dz = from.z - (pos.getZ() + 0.5D);
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx >= 0.0D ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0.0D ? Direction.SOUTH : Direction.NORTH;
    }

    public static Direction getExitFace(BlockGetter level, BlockPos pos, Direction entryFace) {
        Direction fallback = null;
        int airFaces = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!level.getBlockState(pos.relative(direction)).isAir()) {
                continue;
            }
            airFaces++;
            if (direction != entryFace && fallback == null) {
                fallback = direction;
            }
        }
        return airFaces >= 2 ? fallback : null;
    }

    public static Vec3 getExitTarget(BlockPos pos, Direction exitFace) {
        return new Vec3(
                pos.getX() + 0.5D + exitFace.getStepX() * 0.7D,
                pos.getY(),
                pos.getZ() + 0.5D + exitFace.getStepZ() * 0.7D
        );
    }

    private void redirectMoveTargetToPassageGap() {
        if (this.path == null || this.path.isDone()) {
            this.lastRedirectNode = null;
            this.lastRedirectTarget = null;
            return;
        }

        BlockPos nextNode = this.path.getNextNodePos();
        Vec3 target = this.lastRedirectTarget;
        boolean burrowing = this.lastRedirectBurrowing;
        if (!nextNode.equals(this.lastRedirectNode)) {
            this.lastRedirectNode = nextNode.immutable();
            this.lastRedirectTarget = null;
            this.lastRedirectBurrowing = false;

            boolean gapPassage = isCockroachPassageBlock(this.level, nextNode);
        boolean burrowPassage = isCockroachBurrowBlock(this.level, nextNode)
                && ((canBurrowThroughSolidBlock(this.mob)
                && hasBurrowEntryAndExit(this.level, nextNode, this.mob.position()))
                || hasStorageCampEntry(this.mob, this.level, nextNode, this.mob.position()));
            if (!gapPassage && !burrowPassage) {
                return;
            }

            target = gapPassage ? findGapTarget(this.level, nextNode, this.mob.position()) : null;
            burrowing = false;
            if (burrowPassage) {
                target = findBurrowTarget(this.mob);
                burrowing = true;
            }
            this.lastRedirectTarget = target;
            this.lastRedirectBurrowing = burrowing;
        }
        if (target == null) {
            return;
        }

        this.mob.getMoveControl().setWantedPosition(
                target.x,
                this.mob.getY(),
                target.z,
                this.speedModifier * (burrowing ? BURROW_SPEED_SCALE : PASSAGE_SPEED_SCALE)
        );
    }

    private static final class CockroachGapNodeEvaluator extends WalkNodeEvaluator {
        @Override
        public BlockPathTypes getBlockPathType(BlockGetter level, int x, int y, int z, Mob mob) {
            BlockPathTypes vanillaType = super.getBlockPathType(level, x, y, z, mob);
            BlockPos pos = new BlockPos(x, y, z);

            if (vanillaType != BlockPathTypes.BLOCKED && vanillaType != BlockPathTypes.TRAPDOOR) {
                return vanillaType;
            }

            if (level.getBlockState(pos).isPathfindable(level, pos, PathComputationType.LAND)) {
                return vanillaType;
            }

            return hasCockroachGap(level, pos) || isCockroachStepBlock(level, pos) || isCockroachHollowLog(level, pos)
                    || (isCockroachBurrowBlock(level, pos)
                    && ((canBurrowThroughSolidBlock(mob) && hasBurrowEntryAndExit(level, pos, mob.position()))
                    || hasStorageCampEntry(mob, level, pos, mob.position())))
                    ? getGapPathType(level, pos)
                    : vanillaType;
        }

        private static BlockPathTypes getGapPathType(BlockGetter level, BlockPos pos) {
            if (pos.getY() < level.getMinBuildHeight() + 1) {
                return BlockPathTypes.OPEN;
            }

            BlockPathTypes belowType = WalkNodeEvaluator.getBlockPathTypeStatic(level, pos.below().mutable());
            return belowType != BlockPathTypes.WALKABLE
                    && belowType != BlockPathTypes.OPEN
                    && belowType != BlockPathTypes.WATER
                    && belowType != BlockPathTypes.LAVA
                    ? BlockPathTypes.WALKABLE
                    : BlockPathTypes.OPEN;
        }
    }

    private static BlockTraits getBlockTraits(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockTraits traits = BLOCK_TRAITS.get(state);
        if (traits != null) {
            return traits;
        }
        traits = createBlockTraits(level, pos, state);
        if (BLOCK_TRAITS.size() > BLOCK_TRAIT_CACHE_LIMIT) {
            BLOCK_TRAITS.clear();
        }
        BLOCK_TRAITS.put(state, traits);
        return traits;
    }

    private static BlockTraits createBlockTraits(BlockGetter level, BlockPos pos, BlockState state) {
        boolean openPath = state.isAir() || state.isPathfindable(level, pos, PathComputationType.LAND);
        Block block = state.getBlock();
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(block);
        String namespace = blockId == null ? "" : blockId.getNamespace();
        String path = blockId == null ? "" : blockId.getPath();
        // Fix 2a: a door's collision shape is a thin panel at one edge of the block, not a real
        // gap — the 0.3-0.7 centre-column test below reads that as "room to squeeze through" even
        // though a closed door has no through-passage at all, and an open door is already normal
        // walkable terrain (openPath, above) with no need for the 0.25x gap-steering slowdown
        // either. Every door state — any half, any facing, open or closed — is excluded from both
        // squeeze mechanics; door crossing is CockroachDarknessGuiderGoal's job, not this class's.
        boolean isDoor = block instanceof DoorBlock || state.is(BlockTags.DOORS);
        boolean storageContainer = block instanceof ChestBlock
                || block instanceof BarrelBlock
                || path.endsWith("_chest")
                || path.endsWith("_trapped_chest")
                || path.endsWith("_barrel");
        boolean hollowLog = isHollowLogState(state, path);
        VoxelShape blockShape = state.getCollisionShape(level, pos);
        boolean shapeEmpty = blockShape.isEmpty();
        boolean hasGap = !isDoor && (shapeEmpty || hasCockroachGap(blockShape));
        boolean step = !isDoor && !shapeEmpty && ((blockShape.max(Direction.Axis.Y) > 0.0D && blockShape.max(Direction.Axis.Y) <= 0.6D)
                || block instanceof StairBlock);
        boolean burrow = !openPath && (state.is(BlockTags.LEAVES)
                || block instanceof LeavesBlock
                || state.is(QUARK_HEDGES)
                || path.endsWith("_hedge")
                || state.is(Blocks.HAY_BLOCK)
                || state.is(Blocks.CARVED_PUMPKIN)
                || state.is(Blocks.JACK_O_LANTERN)
                || isBlockId(blockId, "supplementaries", "flax_block")
                || state.is(Blocks.CHORUS_PLANT)
                || state.is(Blocks.CHORUS_FLOWER)
                || isCoralBlock(state, path)
                || state.is(Blocks.DRIED_KELP_BLOCK)
                || path.endsWith("_crate")
                || isBlockId(blockId, "quark", "crate")
                || state.is(Blocks.SPAWNER)
                || isTrialSpawner(namespace, path)
                || storageContainer
                || state.is(QUARK_CORUNDUM)
                || path.contains("corundum")
                || block instanceof AmethystClusterBlock
                || state.is(Blocks.MOSS_BLOCK));
        return new BlockTraits(openPath, hasGap, step, hollowLog, burrow, storageContainer);
    }

    private static boolean hasCockroachGap(VoxelShape blockShape) {
        AABB cockroachSpace = new AABB(
                0.5D - HALF_WIDTH,
                EPSILON,
                0.5D - HALF_WIDTH,
                0.5D + HALF_WIDTH,
                HEIGHT,
                0.5D + HALF_WIDTH
        );
        VoxelShape neededSpace = Shapes.create(cockroachSpace);
        return !Shapes.joinIsNotEmpty(blockShape, neededSpace, BooleanOp.AND);
    }

    private static boolean isHollowLogState(BlockState state, String path) {
        if (!state.is(QUARK_HOLLOW_LOGS) && !(path.startsWith("hollow_") && (path.endsWith("_log") || path.endsWith("_stem")))) {
            return false;
        }
        if (!state.hasProperty(RotatedPillarBlock.AXIS)) {
            return true;
        }
        return state.getValue(RotatedPillarBlock.AXIS).isHorizontal();
    }

    private record BlockTraits(boolean openPath, boolean hasGap, boolean isStep, boolean isHollowLog,
            boolean isBurrow, boolean isStorageContainer) {}
}
