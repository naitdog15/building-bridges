package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.mojang.datafixers.util.Either;
import com.temog.notminelegacy.buildingbridges.compat.taxtg.TaxTreeNaturalizer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.StructureManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tracks which TaxTreeGiant structure template is currently being placed by exposing
 * its resource location via a {@link ThreadLocal} in {@link TaxTreeNaturalizer}.
 *
 * <p>HEAD inject sets the RL, RETURN inject clears it, so the ThreadLocal is only
 * populated during the window where the template is actively being placed.
 */
@Mixin(SinglePoolElement.class)
public abstract class SinglePoolElementMixin {

    @Shadow @Final protected Either<ResourceLocation, StructureTemplate> template;

    @Inject(method = "place", at = @At("HEAD"))
    private void bb$trackTaxtgRL(
            StructureTemplateManager structureTemplateManager,
            WorldGenLevel level,
            StructureManager structureManager,
            ChunkGenerator generator,
            BlockPos offset,
            BlockPos pos,
            net.minecraft.world.level.block.Rotation rotation,
            BoundingBox bounds,
            RandomSource random,
            boolean keepJigsaws,
            CallbackInfoReturnable<Boolean> cir) {
        template.ifLeft(rl -> {
            if ("taxtg".equals(rl.getNamespace())) {
                TaxTreeNaturalizer.setCurrentRL(rl);
            }
        });
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void bb$clearTaxtgRL(
            StructureTemplateManager structureTemplateManager,
            WorldGenLevel level,
            StructureManager structureManager,
            ChunkGenerator generator,
            BlockPos offset,
            BlockPos pos,
            net.minecraft.world.level.block.Rotation rotation,
            BoundingBox bounds,
            RandomSource random,
            boolean keepJigsaws,
            CallbackInfoReturnable<Boolean> cir) {
        TaxTreeNaturalizer.clearCurrentRL();
    }
}
