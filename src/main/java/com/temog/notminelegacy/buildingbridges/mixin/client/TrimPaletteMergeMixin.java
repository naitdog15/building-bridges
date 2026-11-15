package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.compat.trims.TrimPaletteMerger;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cross-mod armor-trim palette merge, moved here from Remnant Stars' {@code TrimPaletteMixin}
 * (same merge semantics; see {@link TrimPaletteMerger}). After an atlas loader is built, every
 * {@code paletted_permutations} source keyed {@code trims/color_palettes/trim_palette} gets the union
 * of all trim materials (declared anywhere, or found as {@code textures/trims/color_palettes/*.png}
 * in any namespace), so every trim pattern exists in every trim material in both the
 * {@code armor_trims} (worn) and {@code blocks} (item icon) atlases.
 *
 * <p>Deliberately not mod-gated in {@code BuildingBridgesMixinPlugin}: it names only vanilla
 * classes, does nothing on atlases without trim sources, and is the single generic hook every trim
 * mod relies on (gating it on one mod would recreate the single point of failure it replaces). The
 * run-time kill switch is {@code palette_merge.enabled} in
 * {@code config/buildingbridges-armor-trims.properties}.
 *
 * <p>Idempotent, so it coexists with Remnant Stars' copy until that one is deleted: whichever runs
 * second finds every material already present and changes nothing. Priority 9999 matches Remnant
 * Stars' config. The merged output does not depend on callback order: Vanilla Backport edits the
 * existing sources in place, and the palette scan picks up {@code resin.png} either way.
 */
@Mixin(value = SpriteResourceLoader.class, priority = 9999)
public abstract class TrimPaletteMergeMixin {

    @Inject(method = "load", at = @At("RETURN"))
    private static void buildingbridges$mergeTrimPalettes(ResourceManager manager,
                                                          ResourceLocation location,
                                                          CallbackInfoReturnable<SpriteResourceLoader> cir) {
        SpriteResourceLoader loader = cir.getReturnValue();
        if (loader == null) {
            return;
        }
        TrimPaletteMerger.merge(manager, location,
                ((TrimSpriteResourceLoaderAccessor) (Object) loader).buildingbridges$getSources());
    }
}
