package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepObserver;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silences the own ambient sound of an Alex's Mobs / Naturalist native sleeper (lion roar, tiger growl,
 * snow leopard / jerboa / cachalot idle) while it is natively asleep, so it does not call in its sleep and
 * the BB sleep sounds are not layered under it. Config: {@code muteNativeAmbientWhileAsleep} in
 * {@code alex-mobs-&-naturalist-sleep.toml}.
 *
 * <p>One HEAD cancel on vanilla {@code Mob.playAmbientSound} (SRG {@code m_8032_}, called from
 * {@code Mob.baseTick}) covers all eight listed classes: javap of alexsmobs-1.22.9 / naturalist-5.0pre4
 * shows none of them overrides {@code m_8032_} except {@code EntityBunfungus}, whose override already skips
 * the super call while {@code m_5803_} (isSleeping) is true; {@code EntityCachalotWhale.m_6075_} (baseTick)
 * calls {@code super.m_6075_()}. The rest only override {@code m_7515_} (getAmbientSound) with no sleep check,
 * which this cancel short-circuits. Vanilla target, readable name + refmap (precedent
 * {@code CollisionAmbientSoundMixin}).
 *
 * <p>No entity data is defined here (a Mob-targeting mixin must never allocate {@code SynchedEntityData}
 * ids in static init). Cost for every other mob: one {@code getType()} and one identity-set lookup per
 * ambient roll. Gated in {@code BuildingBridgesMixinPlugin} on Alex's Mobs OR Naturalist.
 */
@Mixin(Mob.class)
public abstract class NativeSleepAmbientMuteMixin {

    @Inject(method = "playAmbientSound", at = @At("HEAD"), cancellable = true)
    private void bb$muteWhileNativelyAsleep(CallbackInfo ci) {
        if (NativeSleepObserver.shouldMuteAmbient((Mob) (Object) this)) {
            ci.cancel();
        }
    }
}
