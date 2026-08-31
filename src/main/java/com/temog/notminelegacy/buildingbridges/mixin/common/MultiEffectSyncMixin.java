package com.temog.notminelegacy.buildingbridges.mixin.common;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.events.EntityEffectVisualSyncTracker;

/**
 * Hooks {@code LivingEntity#updateInvisibilityStatus()}, which is declared directly on
 * {@code LivingEntity}, to drive {@link EntityEffectVisualSyncTracker}'s change-only identity
 * and ambience sync for ordinary mobs. A plain TAIL inject is safe under this repository's
 * Mixin 0.8.5 no-refmap setup, and observes the final post-mutation state.
 *
 * <p>This single dirty-effects hook also covers {@code removeAllEffects()} and NBT-loaded effects,
 * both of which bypass the old onEffectAdded/onEffectRemoved mutation-point hooks. It still avoids
 * polling from {@code tickEffects}; vanilla calls this method only while processing
 * {@code effectsDirty}.
 *
 * <p>Unconditional (not gated by {@code BuildingBridgesMixinPlugin} on {@code particle_effects}
 * presence) — see {@code EntityEffectVisualSyncTracker}'s class javadoc for why gating the server
 * side on that client-only mod would be wrong.
 */
@Mixin(LivingEntity.class)
public abstract class MultiEffectSyncMixin {

    @Inject(method = "updateInvisibilityStatus", at = @At("TAIL"))
    private void buildingbridges$syncEffectVisuals(CallbackInfo ci) {
        EntityEffectVisualSyncTracker.onEffectsChanged((LivingEntity) (Object) this);
    }
}
