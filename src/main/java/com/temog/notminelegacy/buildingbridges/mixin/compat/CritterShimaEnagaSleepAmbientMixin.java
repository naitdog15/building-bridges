package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Silences the CAC shima enaga's native ambient sound while the BB sleep goal has it asleep (it has no
 * native sleep state; its sit pose does not null the ambient sound), so the BB sleep breathing sounds are not
 * layered over {@code entity.shima_enaga.ambient}. Server side only. Controlled by the server config
 * {@code soundMuteNativeAmbient}. See {@link CritterOtterSleepAmbientMixin} for the method-name notes.
 *
 * <p>{@code ShimaEnagaEntity.getAmbientSound()} dev tree: {@code ShimaEnagaEntity.java:153}.
 * {@code require = 0}: a miss skips the mute.
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.ShimaEnagaEntity", remap = false)
public abstract class CritterShimaEnagaSleepAmbientMixin {

    @Inject(method = {"getAmbientSound", "m_7515_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$muteAmbientWhileAsleep(CallbackInfoReturnable<SoundEvent> cir) {
        Entity self = (Entity) (Object) this;
        if (CacSleepSync.isAsleep(self) && CrittersBridgeConfig.soundMuteNativeAmbient()) {
            cir.setReturnValue(null);
        }
    }
}
