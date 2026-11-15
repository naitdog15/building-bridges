package com.temog.notminelegacy.buildingbridges.mixin.client;

import java.util.Map;

import net.minecraft.client.renderer.texture.atlas.sources.PalettedPermutations;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read/write access to a {@code paletted_permutations} atlas source, for the cross-mod armor-trim
 * palette merge ({@link TrimPaletteMergeMixin}). Method names are prefixed because Vanilla Backport
 * and Remnant Stars already put unprefixed accessors on the same class.
 */
@Mixin(PalettedPermutations.class)
public interface TrimPalettedPermutationsAccessor {

    @Accessor("permutations")
    Map<String, ResourceLocation> buildingbridges$getPermutations();

    @Accessor("permutations")
    @Mutable
    void buildingbridges$setPermutations(Map<String, ResourceLocation> permutations);

    @Accessor("paletteKey")
    ResourceLocation buildingbridges$getPaletteKey();
}
