package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.taxtg.TaxTreeNaturalizer;
import com.temog.notminelegacy.buildingbridges.compat.taxtg.TaxTreeNaturalizerProcessor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Injects the {@link TaxTreeNaturalizerProcessor} into the {@link StructurePlaceSettings}
 * just before a TaxTreeGiant structure template places its blocks.
 *
 * <p>The template's resource location is read from the {@link ThreadLocal} set by
 * {@link SinglePoolElementMixin}. If the RL is from the {@code taxtg} namespace and
 * config-driven replacements exist for that tree, a one-shot processor is added to
 * {@code pSettings}. {@code StructurePlaceSettings} is created fresh per placement,
 * so the added processor does not leak to other structure placements.
 *
 * <p>This mixin targets a vanilla class and carries no mod-presence guard — it is a
 * zero-cost no-op when no taxtg template is being placed (ThreadLocal is null).
 */
@Mixin(StructureTemplate.class)
public class StructureTemplatePlaceMixin {

    @Inject(method = "placeInWorld", at = @At("HEAD"))
    private void bb$addNaturalizerProcessor(
            ServerLevelAccessor level,
            BlockPos offset,
            BlockPos pos,
            StructurePlaceSettings settings,
            RandomSource random,
            int flags,
            CallbackInfoReturnable<Boolean> cir) {

        ResourceLocation rl = TaxTreeNaturalizer.getCurrentRL();
        if (rl == null) return;

        // Avoid adding duplicate processors if placeInWorld is somehow called more than once
        // with the same settings (defensive; should not happen with ephemeral settings objects).
        for (var p : settings.getProcessors()) {
            if (p instanceof TaxTreeNaturalizerProcessor) return;
        }

        TaxTreeNaturalizerProcessor processor = TaxTreeNaturalizer.buildProcessor(rl);
        if (processor != null) {
            settings.addProcessor(processor);
        }
    }
}
