package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.layer.ShibaArmorLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.violetmoon.quark.content.mobs.client.model.ShibaModel;
import org.violetmoon.quark.content.mobs.client.render.entity.ShibaRenderer;
import org.violetmoon.quark.content.mobs.entity.Shiba;

/**
 * Adds a {@link ShibaArmorLayer} to the Quark Shiba renderer so that wolf armor
 * equipped on a Shiba is drawn as a texture overlay.
 *
 * <p>Casts {@code this} to {@link LivingEntityRenderer} (the declaring class of
 * {@code layers}) rather than using {@code @Shadow}, since without a generated refMap
 * Mixin cannot resolve inherited fields. The AT already makes {@code layers} public
 * ({@code f_115291_}), so direct field access compiles cleanly in dev and is remapped
 * to the SRG name by ForgeGradle for production.
 *
 * <p>Only applied when both Quark and VanillaBackport are present (guarded by
 * {@link com.temog.notminelegacy.buildingbridges.mixin.BuildingBridgesMixinPlugin}).
 */
@Mixin(value = ShibaRenderer.class, remap = false)
public abstract class ShibaRendererMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void temog$addArmorLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<Shiba, ShibaModel> self =
                (LivingEntityRenderer<Shiba, ShibaModel>) (Object) this;
        self.layers.add(new ShibaArmorLayer(self));
    }
}
