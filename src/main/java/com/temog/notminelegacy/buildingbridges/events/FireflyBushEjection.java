package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * Handles firefly bush behavior: night-time random ejection, break-time
 * ejection (player breaks a bush, the hiding firefly bursts back out),
 * and resolves the Naturalist firefly entity for spawning.
 *
 * <p>The three "firefly bush" block types are:
 * <ul>
 *   <li>{@code minecraft:firefly_bush} (Vanilla Backport) — converted from grass</li>
 *   <li>{@code buildingbridges:firefly_tall_grass} — converted from tall_grass</li>
 *   <li>{@code buildingbridges:firefly_dead_bush} — converted from dead_bush</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FireflyBushEjection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation NATURALIST_FIREFLY_ID =
            new ResourceLocation("naturalist", "firefly");
    private static final ResourceLocation VB_FIREFLY_BUSH_ID =
            new ResourceLocation("minecraft", "firefly_bush");

    private static EntityType<?> fireflyType;
    private static boolean typeResolved;
    private static Block vbFireflyBush;
    private static boolean vbBushResolved;

    private FireflyBushEjection() {}

    public static EntityType<?> resolveFireflyEntityType() {
        if (typeResolved) {
            return fireflyType;
        }
        typeResolved = true;
        if (!FireflyBridgeCompat.canUseNaturalistFireflies()) {
            return null;
        }
        // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
        // not null, so a null check alone is dead; containsKey gates ids from absent mods.
        EntityType<?> t = ForgeRegistries.ENTITY_TYPES.containsKey(NATURALIST_FIREFLY_ID)
                ? ForgeRegistries.ENTITY_TYPES.getValue(NATURALIST_FIREFLY_ID) : null;
        if (t != null) {
            fireflyType = t;
            LOGGER.info("[BuildingBridges] Resolved naturalist:firefly EntityType for firefly bush ejection");
        }
        return fireflyType;
    }

    public static Block resolveVanillaBackportFireflyBush() {
        if (vbBushResolved) {
            return vbFireflyBush;
        }
        vbBushResolved = true;
        if (!FireflyBridgeCompat.isVanillaBackportLoaded()) {
            return null;
        }
        Block b = ForgeRegistries.BLOCKS.getValue(VB_FIREFLY_BUSH_ID);
        if (b != null) {
            vbFireflyBush = b;
        }
        return vbFireflyBush;
    }

    public static boolean isFireflyBush(BlockState state) {
        Block block = state.getBlock();
        return block == BuildingBridgesBlocks.FIREFLY_TALL_GRASS.get()
                || block == BuildingBridgesBlocks.FIREFLY_DEAD_BUSH.get()
                || block == resolveVanillaBackportFireflyBush();
    }

    /**
     * Random-tick handler for firefly bushes. During night, roll the
     * configured ejection chance and spawn a firefly if it passes.
     * On success, the bush reverts to its source plant type (grass,
     * tall_grass, or dead_bush) — bee-hive style: the bush was a container.
     */
    public static void tryNightEjectFromBlock(ServerLevel level, BlockPos pos, RandomSource random) {
        if (!FireflyBridgeCompat.canUseNaturalistFireflies() || !FireflyConfig.bridgeEnabled() || !FireflyConfig.NIGHT_EJECTION_ENABLED.get()) {
            return;
        }
        if (level.isDay()) {
            return;
        }
        // "Stay" roll: sometimes fireflies just decide to remain in the bush this tick.
        if (random.nextDouble() < FireflyConfig.NIGHT_STAY_CHANCE.get()) {
            return;
        }
        if (random.nextDouble() >= FireflyConfig.NIGHT_EJECTION_CHANCE.get()) {
            return;
        }
        BlockState bushState = level.getBlockState(pos);
        if (!revertToSourcePlant(level, pos, bushState)) {
            return; // couldn't revert (e.g. tall_grass upper half blocked); skip ejection
        }
        spawnFirefly(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, false);
    }

    /**
     * Replace a firefly bush with its source plant type. Returns true if the
     * block was successfully reverted, false if the revert couldn't fit
     * (e.g. tall_grass needs an air block above).
     */
    private static boolean revertToSourcePlant(ServerLevel level, BlockPos pos, BlockState bushState) {
        Block block = bushState.getBlock();
        if (block == BuildingBridgesBlocks.FIREFLY_TALL_GRASS.get()) {
            BlockPos upperPos = pos.above();
            BlockState upperExisting = level.getBlockState(upperPos);
            if (!upperExisting.isAir() && !upperExisting.canBeReplaced()) {
                // Fall back to short grass if the upper half can't be placed
                level.setBlock(pos, Blocks.GRASS.defaultBlockState(), 3);
                return true;
            }
            BlockState lower = Blocks.TALL_GRASS.defaultBlockState()
                    .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
            BlockState upper = Blocks.TALL_GRASS.defaultBlockState()
                    .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
            level.setBlock(pos, lower, 2);
            level.setBlock(upperPos, upper, 3);
            return true;
        }
        if (block == BuildingBridgesBlocks.FIREFLY_DEAD_BUSH.get()) {
            level.setBlock(pos, Blocks.DEAD_BUSH.defaultBlockState(), 3);
            return true;
        }
        Block vbBush = resolveVanillaBackportFireflyBush();
        if (vbBush != null && block == vbBush) {
            level.setBlock(pos, Blocks.GRASS.defaultBlockState(), 3);
            return true;
        }
        return false;
    }

    /**
     * Player digs a firefly bush — bee-hive behavior: the firefly bursts out
     * and the bush reverts to its source plant. Player gets nothing (the bush
     * itself is not obtainable in survival). Natural destruction (fluid flow,
     * a block placed on top, support broken, etc.) doesn't fire this event
     * and simply destroys the bush as usual.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!FireflyBridgeCompat.canUseNaturalistFireflies()) {
            return;
        }
        BlockState state = event.getState();
        if (!isFireflyBush(state)) {
            return;
        }
        BlockPos pos = event.getPos();

        // Cancel first so vanilla drop / particle / sound logic doesn't fire
        event.setCanceled(true);

        // Eject firefly (frantic burst — during day will naturally try to re-hide
        // via Naturalist's existing FireflyHideInGrassGoal sun-burn check).
        spawnFirefly(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, true);

        // Revert to the source plant. If the revert can't fit (e.g. tall_grass
        // upper-half blocked), fall back to clearing the position so we don't
        // leave the firefly bush sitting there.
        if (!revertToSourcePlant(level, pos, state)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static void spawnFirefly(ServerLevel level, double x, double y, double z, boolean frantic) {
        EntityType<?> type = resolveFireflyEntityType();
        if (type == null) {
            return;
        }
        Entity entity = type.create(level);
        if (entity == null) {
            return;
        }
        entity.moveTo(x, y, z, level.random.nextFloat() * 360F, 0F);
        if (frantic) {
            // Add a small upward burst so it looks like it pops out of the bush
            entity.setDeltaMovement(
                    (level.random.nextDouble() - 0.5D) * 0.15D,
                    0.25D,
                    (level.random.nextDouble() - 0.5D) * 0.15D
            );
        }
        level.addFreshEntity(entity);

        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 6, 0.2D, 0.2D, 0.2D, 0.02D);
        level.playSound(null, BlockPos.containing(x, y, z), SoundEvents.GRASS_BREAK,
                SoundSource.BLOCKS, 0.6F, 1.2F);

        LOGGER.info("[BuildingBridges] Firefly ejected at {} {} {} (frantic={})", x, y, z, frantic);
    }
}
