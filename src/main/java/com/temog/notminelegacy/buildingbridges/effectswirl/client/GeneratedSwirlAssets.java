package com.temog.notminelegacy.buildingbridges.effectswirl.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

/**
 * Reload-safe atlas lookup helpers for generated swirl frames.
 *
 * <p>Texture sprites are resolved afresh for every particle spawn. The particle provider is
 * registered only once, while resource reloads replace atlas contents in place; retaining a
 * sprite here would therefore become stale after F3+T. Unknown atlas ids resolve to Minecraft's
 * missing-texture sprite, which is detected by the sprite content name before the whole
 * complete frame set falls back to the bundled tintable artwork.
 */
public final class GeneratedSwirlAssets {
    private GeneratedSwirlAssets() {}

    /**
     * Resolves one complete generated set, or one complete fallback set when any generated frame
     * is absent. The atlas is the only runtime authority; no manifest data is read or cached.
     */
    public static ResolvedFrames resolveFrames(ResourceLocation effectId) {
        TextureAtlas atlas = Minecraft.getInstance().particleEngine.textureAtlas;
        String safeKey = CoveredEffects.safeKey(effectId);
        TextureAtlasSprite[] generated =
                new TextureAtlasSprite[GeneratedSwirlArtSpec.FRAME_COUNT];
        for (int frame = 0; frame < GeneratedSwirlArtSpec.FRAME_COUNT; frame++) {
            generated[frame] = atlas.getSprite(new ResourceLocation(
                    BuildingBridges.MODID, "generated/" + safeKey + "/" + frame));
            if (isMissing(generated[frame])) {
                return new ResolvedFrames(resolveFallback(atlas), true);
            }
        }
        return new ResolvedFrames(generated, false);
    }

    private static TextureAtlasSprite[] resolveFallback(TextureAtlas atlas) {
        TextureAtlasSprite[] fallback =
                new TextureAtlasSprite[GeneratedSwirlArtSpec.FRAME_COUNT];
        for (int frame = 0; frame < GeneratedSwirlArtSpec.FRAME_COUNT; frame++) {
            fallback[frame] = atlas.getSprite(new ResourceLocation(
                    BuildingBridges.MODID, "generated_fallback/" + frame));
        }
        return fallback;
    }

    private static boolean isMissing(TextureAtlasSprite sprite) {
        return sprite == null
                || MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name());
    }

    /** A per-spawn frame set plus the signal that runtime tinting is required. */
    public record ResolvedFrames(TextureAtlasSprite[] frames, boolean fallback) {}
}
