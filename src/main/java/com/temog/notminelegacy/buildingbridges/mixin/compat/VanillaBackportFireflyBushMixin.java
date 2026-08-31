package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.events.FireflyBushEjection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Adds random-tick behavior to Vanilla Backport's firefly_bush so it can
 * roll the night-ejection chance.
 *
 * <p>{@code isRandomlyTicking} is inherited from {@code Block}, not declared
 * on {@code FireflyBushBlock}, so we add overrides via Mixin's class-merge
 * pattern (declaring the methods in the mixin class) rather than {@code @Inject}.
 */
@Mixin(targets = "com.blackgear.vanillabackport.common.level.blocks.FireflyBushBlock")
public abstract class VanillaBackportFireflyBushMixin extends BushBlock {

    protected VanillaBackportFireflyBushMixin(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        FireflyBushEjection.tryNightEjectFromBlock(level, pos, random);
    }
}
