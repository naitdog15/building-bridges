package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;

import net.minecraftforge.registries.ForgeRegistries;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.violetmoon.quark.content.world.gen.FallenLogGenerator;

import java.util.Set;

/**
 * Makes a naturally generated fallen log that rolled hollow come out as Nekoma's Fixed's block
 * instead of Quark's, for the ten woods the two mods share. Quark keeps deciding whether a fallen
 * log is hollow at all -- {@code FallenLogsModule.hollowChance} and {@code
 * HollowLogsModule.staticEnabled} are never touched here -- this only decides whose block a hollow
 * result becomes.
 *
 * <p>Injected at the RETURN of {@code getLogBlockForPos}, {@code private static} on {@link
 * FallenLogGenerator} and therefore injected as {@code private static} here too. The ten shared
 * paths are byte-identical between the {@code quark:} and {@code nekomasfixed:} namespaces (verified
 * against both mods' shipped ids), so the swap is one namespace-and-path-set test plus one fresh
 * registry lookup -- never a hand-maintained pair table, and never anything cached, since the config
 * toggle has to be able to change what the very next fallen log becomes.
 */
@Mixin(FallenLogGenerator.class)
public abstract class QuarkFallenHollowLogSwapMixin {

    private static final String QUARK_NAMESPACE = "quark";
    private static final String NEKOMASFIXED_NAMESPACE = "nekomasfixed";

    private static final Set<String> SHARED_HOLLOW_LOG_PATHS = Set.of(
            "hollow_oak_log", "hollow_spruce_log", "hollow_birch_log", "hollow_jungle_log",
            "hollow_acacia_log", "hollow_dark_oak_log", "hollow_mangrove_log", "hollow_cherry_log",
            "hollow_crimson_stem", "hollow_warped_stem");

    @Inject(method = "getLogBlockForPos", at = @At("RETURN"), cancellable = true, remap = false)
    private static void buildingbridges$swapToNekomasHollowLog(LevelAccessor level, BlockPos pos,
                                                                 CallbackInfoReturnable<Block> cir) {
        if (!NekomasQuarkConfig.swapQuarkHollowWorldgen()) {
            return;
        }

        Block quarkBlock = cir.getReturnValue();
        ResourceLocation quarkId = ForgeRegistries.BLOCKS.getKey(quarkBlock);
        if (quarkId == null || !QUARK_NAMESPACE.equals(quarkId.getNamespace())
                || !SHARED_HOLLOW_LOG_PATHS.contains(quarkId.getPath())) {
            return;
        }

        Block nekomasBlock = ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation(NEKOMASFIXED_NAMESPACE, quarkId.getPath()));
        if (nekomasBlock == null) {
            return;
        }

        cir.setReturnValue(nekomasBlock);
    }
}
