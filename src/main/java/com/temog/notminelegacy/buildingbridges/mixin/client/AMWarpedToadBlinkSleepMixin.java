package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepEyesLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave 2 closed eyes of the AM warped toad: no overlay file. AM already ships the closed state as its blink textures
 * ({@code warped_toad_blink}, {@code warped_toad_pepe_blink}, and {@code warped_toad_glow_blink} for the glow layer),
 * and both {@code RenderWarpedToad.getTextureLocation} and {@code LayerWarpedToadGlow} pick them by
 * {@code EntityWarpedToad.isBlinking()}. RETURN of {@code isBlinking} ORs in the BB-asleep state
 * ({@link AmSleepEyesLayer#eyesClosed}: animEnabled + closedEyes + synced asleep), so base, pepe and glow switch
 * together (texture agent finding, toad_blink_diff.json). The eye bumps sink 1.5 px through the pose table
 * ({@code AmSleepPoses.WARPED_TOAD}, AM's own blink offset).
 *
 * <p>Client list only: {@code isBlinking} has no server-side caller, and the client-level guard keeps the integrated
 * server's copy of the entity untouched. AM-own method, readable in the shipped jar (javap alexsmobs-1.22.9).
 * {@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}; gated on alexsmobs in
 * {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityWarpedToad", remap = false)
public abstract class AMWarpedToadBlinkSleepMixin {

    @Inject(method = "isBlinking()Z", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void bb$blinkWhileAsleep(CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) return;
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide && AmSleepEyesLayer.eyesClosed(self)) {
            cir.setReturnValue(true);
        }
    }
}
