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
 * Silences the CAC otter's native ambient sound while the BB sleep goal has it asleep, so the BB sleep
 * breathing sounds are not layered over {@code entity.otter.ambient} (the otter has no native sleep state, so
 * unlike ferret / red panda / snail its ambient is not already null). {@code Mob.playAmbientSound} skips a
 * null sound. Server side only (the client entity never reports asleep). Controlled by the server config
 * {@code soundMuteNativeAmbient}.
 *
 * <p>{@code OtterEntity.getAmbientSound()} is {@code protected SoundEvent getAmbientSound()} (dev tree
 * {@code OtterEntity.java:389}); both the readable and the SRG name are listed because CAC's override of the
 * vanilla method may ship under {@code m_7515_} (same pattern as {@code AMElephantBridgeMixin}).
 * {@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}: a miss skips the mute.
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.OtterEntity", remap = false)
public abstract class CritterOtterSleepAmbientMixin {

    @Inject(method = {"getAmbientSound", "m_7515_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$muteAmbientWhileAsleep(CallbackInfoReturnable<SoundEvent> cir) {
        Entity self = (Entity) (Object) this;
        if (CacSleepSync.isAsleep(self) && CrittersBridgeConfig.soundMuteNativeAmbient()) {
            cir.setReturnValue(null);
        }
    }
}
