package com.temog.notminelegacy.buildingbridges.block;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSwarmPressure;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class CockroachOothecaBlock extends Block {
    public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
    public static final IntegerProperty EGGS = BlockStateProperties.EGGS;
    public static final int BUILDINGBRIDGES_HATCH_TICKS = 24000;
    private static final int BUILDINGBRIDGES_HATCH_STAGE_TICKS = BUILDINGBRIDGES_HATCH_TICKS / 3;
    private static final VoxelShape ONE_SHAPE = Shapes.or(
            Block.box(3.0D, 0.0D, 5.0D, 13.0D, 5.0D, 11.0D),
            Block.box(4.0D, 5.0D, 6.0D, 12.0D, 6.0D, 10.0D));
    private static final VoxelShape TWO_SHAPE = Shapes.or(
            Block.box(1.0D, 0.0D, 4.0D, 11.0D, 5.0D, 10.0D),
            Block.box(6.0D, 0.0D, 7.0D, 15.0D, 5.0D, 13.0D));
    private static final VoxelShape THREE_SHAPE = Shapes.or(
            Block.box(3.0D, 0.0D, 2.0D, 13.0D, 5.0D, 8.0D),
            Block.box(0.0D, 0.0D, 8.0D, 8.0D, 4.0D, 14.0D),
            Block.box(8.0D, 0.0D, 7.0D, 16.0D, 4.0D, 13.0D));

    public CockroachOothecaBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(HATCH, 0).setValue(EGGS, 1));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int eggs = state.getValue(EGGS);
        if (eggs == 2) {
            return TWO_SHAPE;
        }
        if (eggs == 3) {
            return THREE_SHAPE;
        }
        return ONE_SHAPE;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (CockroachSwarmPressure.isSwarming(level) && random.nextInt(4) != 0) {
            return;
        }
        this.buildingbridges$advanceHatch(state, level, pos, random);
    }

    public static int getRemainingHatchTicks(BlockState state) {
        return Math.max(0, BUILDINGBRIDGES_HATCH_TICKS - state.getValue(HATCH) * BUILDINGBRIDGES_HATCH_STAGE_TICKS);
    }

    public static int getRemainingHatchTicks(Level level, BlockPos pos, BlockState state) {
        return getRemainingHatchTicks(state);
    }

    private void buildingbridges$advanceHatch(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!CockroachOothecaHelper.hasValidEnvironment(level, pos)) {
            return;
        }

        int hatch = state.getValue(HATCH);
        if (hatch < 2) {
            level.playSound(null, pos, VariantSoundRegistry.OOTHECA_CRACK.get(), SoundSource.BLOCKS,
                    0.7F, 0.9F + random.nextFloat() * 0.2F);
            level.setBlock(pos, state.setValue(HATCH, hatch + 1), Block.UPDATE_CLIENTS);
            return;
        }

        level.playSound(null, pos, VariantSoundRegistry.OOTHECA_CRACK.get(), SoundSource.BLOCKS,
                0.9F, 0.9F + random.nextFloat() * 0.2F);
        int eggs = state.getValue(EGGS);
        level.removeBlock(pos, false);
        CockroachOothecaHelper.spawnBabyCockroaches(level, pos, buildingbridges$hatchCount(random, eggs), null);
    }

    private static int buildingbridges$hatchCount(RandomSource random, int eggs) {
        if (eggs <= 1) {
            return 5 + random.nextInt(6);
        }
        if (eggs == 2) {
            return 8 + random.nextInt(8);
        }
        return 12 + random.nextInt(9);
    }

    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
            BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (level.isClientSide || player.isCreative() || !tool.is(ItemTags.PICKAXES)) {
            return;
        }

        ItemStack ootheca = CockroachOothecaHelper.createAlexsMobsOothecaStack(state.getValue(EGGS));
        if (!ootheca.isEmpty()) {
            Block.popResource(level, pos, ootheca);
        }
        if (level instanceof ServerLevel serverLevel) {
            this.popExperience(serverLevel, pos, 2);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HATCH, EGGS);
    }
}
