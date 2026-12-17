package com.temog.notminelegacy.buildingbridges.mixin.endbridge.blueprint;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Blueprint builds each level's slice list by iterating a registry backed by a HashMap whose
 * ResourceKey keys use identity hash codes, so slice order (and therefore which slice wins at a
 * position) can change between JVM launches. Sort the End's slices by slice id so the End layout is
 * a pure function of seed + slice set. Scoped to minecraft:the_end only; other levels are untouched.
 *
 * Targeted by name (no compile dependency on Blueprint); the slice element type is a wildcard
 * because only the ResourceLocation half of each pair is read. Verified against Blueprint 7.1.3.
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSlicesManager", remap = false)
public abstract class ModdedBiomeSlicesManagerMixin {
    private static final Logger buildingbridges$LOGGER = LogManager.getLogger("BuildingBridges/End");
    private static final long buildingbridges$END_SEED_MODIFIER = new ResourceLocation("minecraft", "the_end").hashCode();

    @ModifyArg(
        method = "onServerAboutToStart",
        at = @At(value = "INVOKE",
                 target = "Lcom/teamabnormals/blueprint/common/world/modification/ModdedBiomeSource;<init>(Lnet/minecraft/core/Registry;Lnet/minecraft/world/level/biome/BiomeSource;Ljava/util/ArrayList;IJJ)V"),
        index = 2,
        remap = false)
    private static ArrayList<Pair<ResourceLocation, ?>> buildingbridges$sortEndSlices(
            Registry<Biome> biomes, BiomeSource original, ArrayList<Pair<ResourceLocation, ?>> slices,
            int size, long seed, long dimensionSeedModifier) {
        if (dimensionSeedModifier == buildingbridges$END_SEED_MODIFIER) {
            slices.sort(Comparator.comparing(pair -> pair.getFirst().toString()));
            StringBuilder order = new StringBuilder();
            for (Pair<ResourceLocation, ?> p : slices) {
                order.append(p.getFirst()).append(' ');
            }
            buildingbridges$LOGGER.info("Blueprint End slice order fixed: {}", order.toString().trim());
        }
        return slices;
    }
}
