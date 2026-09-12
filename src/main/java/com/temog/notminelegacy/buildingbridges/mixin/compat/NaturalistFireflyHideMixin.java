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
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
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
 *
 * <p>Dispatch mixin onto vanilla {@code MoveToBlockGoal} rather than the string-targeted
 * {@code Firefly$FireflyHideInGrassGoal} — {@code tick} is declared directly there (overriding
 * {@code Goal}), and Mixin's refmap AP does not cover a vanilla-inherited method reached through
 * a third-party class reference (see {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc).
 * Confirmed via bytecode that {@code FireflyHideInGrassGoal.tick()} unconditionally calls
 * {@code super.tick()} as its very first instruction, so a TAIL inject here still runs after the
 * native tick logic.
 *
 * <p>The target inner class is package-private (no {@code public}/{@code protected} modifier),
 * so it cannot be named directly in an {@code instanceof} check from this package — resolved via
 * {@link Class#forName} + {@link Class#isInstance}, cached once. This mixin's own body never
 * needs to read any of that class's private fields (only the inherited, protected
 * {@code mob}/{@code blockPos} from {@code MoveToBlockGoal} itself, reached via {@code @Shadow}
 * below — NOT via {@code extends MoveToBlockGoal}, which Mixin rejects when the mixin's own
 * target class IS {@code MoveToBlockGoal} itself: "Super class of mixin was not found in the
 * hierarchy of target class", confirmed empirically — the mixin's declared Java supertype must be
 * a PROPER ancestor of the target, never the exact same class), so no further reflection is
 * needed beyond the identity check.
 */
@Mixin(MoveToBlockGoal.class)
public abstract class NaturalistFireflyHideMixin {
    @Unique
    private static final Logger LOGGER = LogUtils.getLogger();
    @Unique
    private static final ResourceLocation FIREFLY_BUSH_ID =
            new ResourceLocation("minecraft", "firefly_bush");

    @Unique
    private static Block buildingbridges$fireflyBush;
    @Unique
    private static boolean buildingbridges$resolved;

    @Shadow protected PathfinderMob mob;
    @Shadow protected BlockPos blockPos;
    @Shadow protected abstract boolean isReachedTarget();

    @Unique
    private static Class<?> buildingbridges$hideGoalClass;
    @Unique
    private static boolean buildingbridges$hideGoalClassResolved;

    private static boolean buildingbridges$isFireflyHideGoal(Object o) {
        if (!buildingbridges$hideGoalClassResolved) {
            buildingbridges$hideGoalClassResolved = true;
            try {
                buildingbridges$hideGoalClass = Class.forName(
                        "com.starfish_studios.naturalist.common.entity.Firefly$FireflyHideInGrassGoal");
            } catch (ClassNotFoundException e) {
                buildingbridges$hideGoalClass = null;
            }
        }
        return buildingbridges$hideGoalClass != null && buildingbridges$hideGoalClass.isInstance(o);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void buildingbridges$convertHideTargetToFireflyBush(CallbackInfo ci) {
        if (!buildingbridges$isFireflyHideGoal(this)) return;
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
