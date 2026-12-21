package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Forces TF firefly blocks to render via the static block model (our goo
 * cube override) instead of relying on TF's animated BlockEntityRenderer.
 *
 * <p>BaseEntityBlock defaults getRenderShape to INVISIBLE — telling
 * Minecraft "render me via my BER". Combined with our BER-cancel mixin
 * ({@code TwilightForestFireflyRendererMixin}), that produced an invisible
 * block. Returning MODEL makes Minecraft use the JSON block model instead.
 *
 * <p>getLightEmission is suppressed to 0 when sky light at the block's
 * position exceeds the configured threshold. Sky light is 0 underground/
 * enclosed and 8-15 near open sky, making it a clean proxy for "dark space"
 * with no self-reference feedback loop.
 */
@Mixin(targets = "twilightforest.block.FireflyBlock")
public abstract class TwilightForestFireflyRenderShapeMixin extends BaseEntityBlock {

    protected TwilightForestFireflyRenderShapeMixin(Properties properties) {
        super(properties);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        int base = super.getLightEmission(state, level, pos);
        if (base == 0) return 0;
        if (!FireflyConfig.bridgeEnabled()) return base;
        if (level instanceof LevelReader lr) {
            int skyLight = lr.getBrightness(LightLayer.SKY, pos);
            if (skyLight > FireflyConfig.GOO_GLOW_SKY_LIGHT_MAX.get()) return 0;
        }
        return base;
    }
}
