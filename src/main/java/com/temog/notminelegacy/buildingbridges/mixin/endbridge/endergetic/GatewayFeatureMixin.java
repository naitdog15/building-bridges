package com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.EndGatewayConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Endergetic builds its own gateway through two overridden configured features and an overwrite of
 * the gateway block entity. All three end in Feature#place on its gateway feature, so redirecting
 * that one call to the vanilla gateway feature covers every path.
 */
@Mixin(Feature.class)
public abstract class GatewayFeatureMixin {
    private static final String BUILDINGBRIDGES$ENDERGETIC_GATEWAY =
            "com.teamabnormals.endergetic.common.levelgen.feature.EndergeticEndGatewayFeature";

    @Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/configurations/FeatureConfiguration;Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void buildingbridges$useVanillaGateway(FeatureConfiguration config, WorldGenLevel level,
            ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (BUILDINGBRIDGES$ENDERGETIC_GATEWAY.equals(getClass().getName())
                && config instanceof EndGatewayConfiguration gateway
                && EndDragonFightConfig.vanillaArena()) {
            cir.setReturnValue(Feature.END_GATEWAY.place(gateway, level, generator, random, pos));
        }
    }
}
