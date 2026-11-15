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
 * Adds the closed-eyes overlay layer ({@link CacSleepEyesLayer#attachNat}) to Naturalist's DuckRenderer (wave 2).
 *
 * <p>Target: {@code DuckRenderer}, a plain {@code GeoEntityRenderer<Duck>} whose only constructor is
 * {@code (EntityRendererProvider.Context)} (javap naturalist-5.0pre4). Appended at the constructor TAIL, once.
 * Overlays (DuckModel picks by custom name, javap: 3 texture strings): {@code duck/duck.png} -&gt;
 * {@code buildingbridges:textures/entity/nat/sleep/duck_duck_eyes_closed.png}, {@code duck/donald.png} (named
 * "Donald") -&gt; {@code duck_donald_eyes_closed.png}, {@code duck/queso.png} (named "Queso") -&gt;
 * {@code duck_queso_eyes_closed.png}. The jar's {@code duck/baby.png}, {@code duck/rubber_ducky.png} and top-level
 * {@code duck.png} are never returned by DuckModel in 5.0pre4 (unreachable).
 *
 * <p>{@code require = 0}; client only; gated by the {@code Naturalist*} name rule.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.renderer.DuckRenderer", remap = false)
public abstract class NaturalistDuckRendererSleepEyesMixin {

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
