package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesMonsoonReserveGuard;
import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesTempleSlopeGuard;
import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesTempleSpaceGuard;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks structure-start creation for {@link DunesTempleSpaceGuard} and {@link DunesMonsoonReserveGuard}. Targets a vanilla class with no
 * mod-presence guard: a no-op unless the DNL Dunes pack armed the guard and the temple set is present.
 */
@Mixin(ChunkGenerator.class)
public class DunesTempleSpaceGuardMixin {

    @Inject(method = "createStructures", at = @At("HEAD"))
    private void bb$beginTempleGuard(RegistryAccess registryAccess, ChunkGeneratorStructureState state,
                                     StructureManager structureManager, ChunkAccess chunk,
                                     StructureTemplateManager templateManager, CallbackInfo ci) {
        DunesTempleSpaceGuard.begin(state);
    }

    @Inject(method = "createStructures", at = @At("RETURN"))
    private void bb$endTempleGuard(RegistryAccess registryAccess, ChunkGeneratorStructureState state,
                                   StructureManager structureManager, ChunkAccess chunk,
                                   StructureTemplateManager templateManager, CallbackInfo ci) {
        DunesTempleSpaceGuard.end();
    }

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void bb$keepTempleSpace(StructureSet.StructureSelectionEntry entry, StructureManager structureManager,
                                    RegistryAccess registryAccess, RandomState randomState,
                                    StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                    ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        if (DunesTempleSpaceGuard.shouldBlock(entry, chunkPos)
                || DunesMonsoonReserveGuard.shouldBlock((ChunkGenerator) (Object) this, seed, entry, chunkPos)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"))
    private void bb$noteSeed(StructureSet.StructureSelectionEntry entry, StructureManager structureManager,
                             RegistryAccess registryAccess, RandomState randomState,
                             StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                             ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        DunesTempleSlopeGuard.setSeed(seed);
    }

    /** Temple entrance slope filter: an over-steep start counts as invalid, so it is never stored. */
    @Redirect(method = "tryGenerateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/StructureStart;isValid()Z"))
    private boolean bb$templeSlope(StructureStart start) {
        return start.isValid() && !DunesTempleSlopeGuard.rejects((ChunkGenerator) (Object) this, start);
    }
}
