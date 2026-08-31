package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * When a Naturalist firefly successfully hides in foliage during its
 * FireflyHideInGrassGoal (short grass, tall grass, or dead bush — Naturalist
 * already filters to these three; NOT grass_block), convert the foliage
 * block in-place into Vanilla Backport's firefly_bush.
 *
 * <p>Tall grass is a DoublePlantBlock so we clear the upper half and put
 * the firefly_bush at the lower position.
 *
 * <p>Requires naturalist (target class). If vanillabackport is absent the
 * firefly_bush lookup returns null and the injection silently no-ops.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Firefly$FireflyHideInGrassGoal")
public abstract class NaturalistFireflyHideMixin extends MoveToBlockGoal {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation FIREFLY_BUSH_ID =
            new ResourceLocation("minecraft", "firefly_bush");

    private static Block buildingbridges$fireflyBush;
    private static boolean buildingbridges$resolved;

    public NaturalistFireflyHideMixin(PathfinderMob mob, double speed, int range, int verticalRange) {
        super(mob, speed, range, verticalRange);
    }

    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void buildingbridges$convertHideTargetToFireflyBush(CallbackInfo ci) {
        if (!this.isReachedTarget()) {
            return;
        }
        Level level = this.mob.level();
        if (level.isClientSide) {
            return;
        }

        BlockPos targetPos = this.blockPos;
        BlockState state = level.getBlockState(targetPos);
        Block block = state.getBlock();

        if (block == Blocks.GRASS) {
            Block vbFireflyBush = buildingbridges$resolveFireflyBush();
            if (vbFireflyBush == null) return;
            level.setBlock(targetPos, vbFireflyBush.defaultBlockState(), 3);
            LOGGER.info("[BuildingBridges] Firefly hid in grass at {} -> minecraft:firefly_bush", targetPos);
        } else if (block == Blocks.DEAD_BUSH) {
            Block target = BuildingBridgesBlocks.FIREFLY_DEAD_BUSH.get();
            level.setBlock(targetPos, target.defaultBlockState(), 3);
            LOGGER.info("[BuildingBridges] Firefly hid in dead_bush at {} -> buildingbridges:firefly_dead_bush", targetPos);
        } else if (block == Blocks.TALL_GRASS) {
            Block target = BuildingBridgesBlocks.FIREFLY_TALL_GRASS.get();
            DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
            BlockPos lowerPos = (half == DoubleBlockHalf.LOWER) ? targetPos : targetPos.below();
            BlockPos upperPos = lowerPos.above();
            // Clear upper half first (flag 2 = client-only to avoid neighbor cascade breaking the other half)
            level.setBlock(upperPos, Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(lowerPos, target.defaultBlockState(), 3);
            LOGGER.info("[BuildingBridges] Firefly hid in tall_grass at {} -> buildingbridges:firefly_tall_grass", lowerPos);
        }
    }

    private static Block buildingbridges$resolveFireflyBush() {
        if (buildingbridges$resolved) {
            return buildingbridges$fireflyBush;
        }
        buildingbridges$resolved = true;
        Block block = ForgeRegistries.BLOCKS.getValue(FIREFLY_BUSH_ID);
        if (block != null && block != Blocks.AIR) {
            buildingbridges$fireflyBush = block;
            LOGGER.info("[BuildingBridges] Resolved minecraft:firefly_bush for firefly hide conversion");
        } else {
            LOGGER.info("[BuildingBridges] minecraft:firefly_bush not present (Vanilla Backport not loaded?) - hide conversion disabled");
        }
        return buildingbridges$fireflyBush;
    }
}
