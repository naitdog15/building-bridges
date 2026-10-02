package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.model.CritterDragonflyModel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import software.bernie.geckolib.model.GeoModel;

/**
 * Gives CAC's dragonfly its blue/green/red texture variants.
 *
 * <p>Verified with {@code javap -p -c} on CAC 2.7.1 and GeckoLib 4.8.2: {@code DragonflyRenderer}
 * declares only its constructor, which does {@code super(ctx, new DefaultedEntityGeoModel(createId("dragonfly")))}
 * and then adds {@code DragonflyArmorLayer}; GeckoLib's texture chain is
 * {@code getTextureLocation -> GeoModel.getTextureResource(a, renderer) -> getTextureResource(a)}.
 * There is no CAC texture method to inject into, so the model argument of the {@code GeoEntityRenderer}
 * super call is swapped for {@link CritterDragonflyModel} (same resource id, texture override only).
 * The constructor's armour-layer registration is untouched and the armour render colour is not changed.
 *
 * <p>Handler is static (it runs before {@code this} exists). Gated on crittersandcompanions AND
 * naturalist in BuildingBridgesMixinPlugin.
 *
 * <p>SAFETY: {@code require = 0} (overrides mixins.json {@code defaultRequire: 1}). This targets CAC
 * internals that cannot be tested without running the game; a mismatch must silently disable the
 * cosmetic feature, never crash the game on load.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.renderer.geo.entity.DragonflyRenderer", remap = false)
public abstract class CritterDragonflyRendererMixin {

    @ModifyArg(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At(value = "INVOKE",
                    target = "Lsoftware/bernie/geckolib/renderer/GeoEntityRenderer;<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Lsoftware/bernie/geckolib/model/GeoModel;)V"),
            index = 1, remap = false, require = 0)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static GeoModel bb$dragonflyModel(GeoModel original) {
        try {
            return new CritterDragonflyModel();
        } catch (Throwable t) {
            return original;
        }
    }
}
