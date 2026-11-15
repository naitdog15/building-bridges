package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepEyesLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave B2: adds the closed-eyes layer ({@link AmSleepEyesLayer}) to AM's {@code RenderTasmanianDevil} at constructor TAIL, after
 * AM's own layers, so the lids are drawn last. Single constructor {@code (EntityRendererProvider$Context)} (javap
 * alexsmobs-1.22.9). {@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}; gated on alexsmobs in
 * {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.RenderTasmanianDevil", remap = false)
public abstract class AMTasmanianDevilRendererSleepEyesMixin {

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$addSleepEyes(EntityRendererProvider.Context context, CallbackInfo ci) {
        try {
            AmSleepEyesLayer.attach((LivingEntityRenderer<?, ?>) (Object) this);
        } catch (Throwable t) {
            // cosmetic: never break renderer construction
        }
    }
}
