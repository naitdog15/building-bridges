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
 * Adds the closed-eyes overlay layer ({@link CacSleepEyesLayer}) to CAC's Red Panda renderer, so a sleeping BABY
 * red panda can show {@code buildingbridges:textures/entity/cac/sleep/baby_red_panda_eyes_closed.png}.
 *
 * <p>Why the red panda needs it: CAC's {@code RedPandaModel.getTextureResource} swaps to the native
 * {@code red_panda_sleeping.png} only for ADULTS ({@code !isBaby() && isSleeping()}); a baby keeps
 * {@code baby_red_panda.png} and sleeps with open eyes. The adult is unaffected by this layer: its sleeping
 * texture name ends in {@code _sleeping}, which the layer never overlays, and its awake base texture has no
 * overlay file. With no {@code baby_red_panda_eyes_closed.png} present the layer draws nothing at all.
 *
 * <p>Target: RedPandaRenderer, a plain {@code GeoEntityRenderer} subclass whose only constructor is
 * {@code (EntityRendererProvider.Context)} (CAC dev tree, client/renderer/geo/entity/RedPandaRenderer.java).
 * The layer is appended at the TAIL of the constructor. Added once ({@code bb$sleepEyesAdded} guards a repeated
 * constructor run on the same instance). The native sleeping flag also counts as asleep (tamed owner-bed sleep).
 *
 * <p>SAFETY: {@code require = 0}; a CAC rename silently disables the cosmetic layer. Client only
 * (mixins.json "client" array), name starts with {@code Critter} for the plugin's CAC gate.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.renderer.geo.entity.RedPandaRenderer", remap = false)
public abstract class CritterRedPandaRendererSleepEyesMixin {

    @Unique
    private boolean bb$sleepEyesAdded;

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$addSleepEyesLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        if (this.bb$sleepEyesAdded) return;
        this.bb$sleepEyesAdded = true;
        try {
            CacSleepEyesLayer.attach((GeoEntityRenderer<?>) (Object) this, true);
        } catch (Throwable t) {
            // cosmetic
        }
    }
}
