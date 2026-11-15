package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepEyesLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Adds the closed-eyes overlay layer ({@link CacSleepEyesLayer}) to CAC's ShimaEnaga renderer.
 *
 * <p>Target: ShimaEnagaRenderer, a plain {@code GeoEntityRenderer} subclass whose only constructor is
 * {@code (EntityRendererProvider.Context)} (CAC dev tree, client/renderer/geo/entity/ShimaEnagaRenderer.java).
 * The layer is appended at the TAIL of the constructor, after any layer CAC added itself.
 * Added once ({@code bb$sleepEyesAdded} guards a repeated constructor run on the same instance).
 *
 * <p>SAFETY: {@code require = 0}; a CAC rename silently disables the cosmetic layer. Client only
 * (mixins.json "client" array), name starts with {@code Critter} for the plugin's CAC gate.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.renderer.geo.entity.ShimaEnagaRenderer", remap = false)
public abstract class CritterShimaEnagaRendererSleepEyesMixin {

    @Unique
    private boolean bb$sleepEyesAdded;

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$addSleepEyesLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        if (this.bb$sleepEyesAdded) return;
        this.bb$sleepEyesAdded = true;
        try {
            CacSleepEyesLayer.attach((GeoEntityRenderer<?>) (Object) this, false);
        } catch (Throwable t) {
            // cosmetic
        }
    }
}
