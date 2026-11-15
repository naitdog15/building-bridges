package com.temog.notminelegacy.buildingbridges.mixin.client;

import java.util.List;

import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read access to an atlas loader's sprite source list, for the cross-mod armor-trim palette merge
 * ({@link TrimPaletteMergeMixin}). Method names are prefixed because Vanilla Backport and Remnant
 * Stars already put unprefixed accessors on the same vanilla classes.
 */
@Mixin(SpriteResourceLoader.class)
public interface TrimSpriteResourceLoaderAccessor {

    @Accessor("sources")
    List<SpriteSource> buildingbridges$getSources();
}
