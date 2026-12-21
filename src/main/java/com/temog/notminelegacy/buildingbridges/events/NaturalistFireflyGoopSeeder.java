package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Server-side: Naturalist fireflies deposit Glow Goop when they linger
 * close to a sturdy surface, and prefer to stay within a configurable
 * radius of their deposits (their "habitat").
 *
 * <p>Three responsibilities live here:
 * <ul>
 *   <li>Dwell-time tracking and placement</li>
 *   <li>A registry of known deposits per dimension + each firefly's "home"
 *       (the deposit it should roam near)</li>
 *   <li>Registering {@link RoamNearDepositsGoal} on each firefly so the
 *       habitat behavior is part of its AI</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NaturalistFireflyGoopSeeder {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String NATURALIST_MODID = "naturalist";
    private static final String TWILIGHTFOREST_MODID = "twilightforest";
    private static final ResourceLocation FIREFLY_ENTITY_ID =
            new ResourceLocation(NATURALIST_MODID, "firefly");
    private static final ResourceLocation FIREFLY_BLOCK_ID =
            new ResourceLocation(TWILIGHTFOREST_MODID, "firefly");

    private static Boolean active;
    private static EntityType<?> fireflyType;
    private static Block fireflyBlock;
    private static DirectionProperty facingProperty;
    private static BooleanProperty waterloggedProperty;

    private static final Map<Integer, LingerState> LINGERING = new HashMap<>();
    private static final Map<ResourceKey<Level>, Set<BlockPos>> KNOWN_DEPOSITS = new HashMap<>();

    private NaturalistFireflyGoopSeeder() {}

    public static boolean isActive() {
        if (active == null) {
            active = FireflyBridgeCompat.canUseGlowGoopDeposits();
            if (active) {
                LOGGER.info("[BuildingBridges] Glow Goop seeder enabled (naturalist + twilightforest)");
            }
        }
        return active;
    }

    public static void unregisterDeposit(Level level, BlockPos pos) {
        Set<BlockPos> set = KNOWN_DEPOSITS.get(level.dimension());
        if (set != null) {
            set.remove(pos);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!isActive() || !FireflyConfig.bridgeEnabled()) {
            return;
        }
        if (event.getLevel().isClientSide) {
            return;
        }
        if (!(event.getEntity() instanceof PathfinderMob mob) || !isNaturalistFirefly(mob)) {
            return;
        }
        resolveBlock();
        // Add the herd-near-any-deposit goal once per entity instance
        double radius = FireflyConfig.HABITAT_RADIUS.get();
        if (radius > 0.0D) {
            mob.goalSelector.addGoal(1, new RoamNearDepositsGoal(mob, radius, 1.0D));
        }
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!isActive() || !FireflyConfig.bridgeEnabled() || !FireflyConfig.SEEDER_ENABLED.get()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        Level level = entity.level();
        if (level.isClientSide) {
            return;
        }
        if (!isNaturalistFirefly(entity)) {
            return;
        }
        resolveBlock();
        if (fireflyBlock == null || facingProperty == null) {
            return;
        }

        ServerLevel serverLevel = (ServerLevel) level;
        BlockPos pos = entity.blockPosition();
        int entityId = entity.getId();

        Direction supportDir = findSturdyNeighbor(serverLevel, pos);
        if (supportDir == null || !isPositionAvailable(serverLevel, pos)) {
            LINGERING.remove(entityId);
            return;
        }
        Direction facing = supportDir.getOpposite();

        LingerState state = LINGERING.get(entityId);
        if (state == null || !state.pos.equals(pos)) {
            LINGERING.put(entityId, new LingerState(pos.immutable(), facing));
            return;
        }
        state.ticks++;

        int dwellTicks = Math.max(1, FireflyConfig.SEEDER_DWELL_TICKS.get());
        if (state.ticks >= dwellTicks) {
            placeDeposit(serverLevel, state.pos, state.facing, entityId);
            LINGERING.remove(entityId);
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        LINGERING.remove(event.getEntity().getId());
    }

    @SubscribeEvent
    public static void onDepositBreak(BlockEvent.BreakEvent event) {
        if (fireflyBlock == null) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!event.getState().is(fireflyBlock)) {
            return;
        }
        unregisterDeposit(level, event.getPos());
    }

    private static boolean isNaturalistFirefly(LivingEntity entity) {
        if (fireflyType == null) {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            fireflyType = ForgeRegistries.ENTITY_TYPES.containsKey(FIREFLY_ENTITY_ID)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(FIREFLY_ENTITY_ID) : null;
        }
        return fireflyType != null && entity.getType() == fireflyType;
    }

    private static void resolveBlock() {
        if (fireflyBlock != null) {
            return;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(FIREFLY_BLOCK_ID);
        if (block == null || block == Blocks.AIR) {
            return;
        }
        DirectionProperty facing = null;
        BooleanProperty waterlogged = null;
        for (Property<?> property : block.defaultBlockState().getProperties()) {
            if (property instanceof DirectionProperty dirProp && "facing".equals(dirProp.getName())) {
                facing = dirProp;
            } else if (property instanceof BooleanProperty boolProp && "waterlogged".equals(boolProp.getName())) {
                waterlogged = boolProp;
            }
        }
        if (facing == null) {
            return;
        }
        fireflyBlock = block;
        facingProperty = facing;
        waterloggedProperty = waterlogged;
    }

    private static boolean isPositionAvailable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(fireflyBlock)) {
            return false;
        }
        if (FireflyBushEjection.isFireflyBush(state)) {
            return false;
        }
        return state.canBeReplaced();
    }

    private static Direction findSturdyNeighbor(ServerLevel level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos supportPos = pos.relative(dir);
            BlockState supportState = level.getBlockState(supportPos);
            if (supportState.isFaceSturdy(level, supportPos, dir.getOpposite())) {
                return dir;
            }
        }
        return null;
    }

    private static void placeDeposit(ServerLevel level, BlockPos pos, Direction facing, int entityId) {
        BlockState newState = fireflyBlock.defaultBlockState().setValue(facingProperty, facing);
        if (waterloggedProperty != null) {
            boolean waterlogged = level.getFluidState(pos).is(FluidTags.WATER);
            newState = newState.setValue(waterloggedProperty, waterlogged);
        }
        boolean placed = level.setBlock(pos, newState, 3);
        if (!placed) {
            return;
        }

        // Track this deposit in the global per-dimension registry so all fireflies
        // can herd toward it (not just the one that placed it).
        KNOWN_DEPOSITS.computeIfAbsent(level.dimension(), k -> new HashSet<>()).add(pos.immutable());

        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                6, 0.25D, 0.25D, 0.25D, 0.02D);

        SoundEvent depositSound = VariantSoundRegistry.FIREFLY_DEPOSIT.get();
        if (depositSound != null) {
            level.playSound(null, pos, depositSound, SoundSource.NEUTRAL,
                    0.6F, 0.9F + level.random.nextFloat() * 0.2F);
        }

        LOGGER.info("[BuildingBridges] Goop deposited at {} facing {} (firefly={})",
                pos, facing, entityId);
    }

    /** Public lookup used by the herding goal. Returns null if no deposit
     *  exists in the dimension within {@code maxDist} blocks. */
    public static BlockPos findNearestDeposit(Level level, BlockPos near, double maxDist) {
        Set<BlockPos> set = KNOWN_DEPOSITS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return null;
        }
        double bestSqr = maxDist * maxDist;
        BlockPos best = null;
        for (BlockPos p : set) {
            double sqr = near.distSqr(p);
            if (sqr < bestSqr) {
                bestSqr = sqr;
                best = p;
            }
        }
        return best;
    }

    private static final class LingerState {
        final BlockPos pos;
        final Direction facing;
        int ticks;

        LingerState(BlockPos pos, Direction facing) {
            this.pos = pos;
            this.facing = facing;
            this.ticks = 1;
        }
    }
}
