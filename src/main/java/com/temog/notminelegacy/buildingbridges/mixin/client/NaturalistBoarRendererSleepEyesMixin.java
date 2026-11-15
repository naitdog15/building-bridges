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
 * Adds the closed-eyes overlay layer ({@link CacSleepEyesLayer#attachNat}) to Naturalist's BoarRenderer (wave 2).
 *
 * <p>Target: {@code BoarRenderer}, a plain {@code GeoEntityRenderer<Boar>} whose only constructor is
 * {@code (EntityRendererProvider.Context)} (javap naturalist-5.0pre4). Appended at the constructor TAIL, once.
 * Overlay: {@code naturalist:textures/entity/boar.png} -&gt; {@code buildingbridges:textures/entity/nat/sleep/boar_eyes_closed.png}
 * (BoarModel has that one texture for adults and piglets; piglets do not BB-sleep).
 *
 * <p>{@code require = 0}; client only; gated by the {@code Naturalist*} name rule.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.renderer.BoarRenderer", remap = false)
public abstract class NaturalistBoarRendererSleepEyesMixin {

    @Unique
    private boolean bb$sleepEyesAdded;

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$addSleepEyesLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        if (this.bb$sleepEyesAdded) return;
        this.bb$sleepEyesAdded = true;
        try {
            CacSleepEyesLayer.attachNat((GeoEntityRenderer<?>) (Object) this);
        } catch (Throwable t) {
            // cosmetic
        }
    }
}
