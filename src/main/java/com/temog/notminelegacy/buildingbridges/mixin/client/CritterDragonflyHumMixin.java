package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sound.CritterAudioBridge;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.util.UUID;

/**
 * REPLACE mode of {@code dragonflyHumMode}: silences Critters and Companions' own client
 * {@code DragonflySoundInstance} (the {@code entity.dragonfly.ambient} hum, constant volume 0.8) so Naturalist's
 * dragonfly loop (played by our DragonflyLoopManager at the same 0.8) replaces it.
 *
 * <p>Hook: {@code canPlaySound()} (SRG {@code m_7767_}, overridden by CAC's instance as {@code !dragonfly.isSilent()};
 * the readable name is listed too), HEAD, returns false for suppressed dragonflies. Verified in the 1.20.1 SoundEngine:
 * CAC queues the instance with {@code SoundManager.queueTickingSound}; {@code tickNonPaused} filters the queue by
 * {@code canPlaySound} and {@code play} checks it again, so a false at that moment means the instance is never added to
 * the ticking list or given a channel. If it is asked later, the engine merely calls {@code stop(instance)} (no channel:
 * no-op) once a tick; nothing else depends on it. Harmless.
 *
 * <p>Consistency: the decision is taken ONCE per instance (first call) through
 * {@link CritterAudioBridge#suppressCacDragonfly}, which requires {@link CritterAudioBridge#isReplacementActive()}
 * (mode REPLACE, bridge on, Naturalist event resolved, not disabled after failures, cap above 0) and room under
 * {@code dragonflyReplaceMaxInstances}; later calls just follow the manager's admitted set, which the manager clears (and
 * re-queues CAC's instances) when replacement stops. Dragonflies beyond the cap, or an unreadable config, keep CAC's hum.
 * The entity is read once by reflection from CAC's {@code dragonfly} field (no compile dependency); any failure means
 * "do not suppress". Never throws. {@code require = 0}: a mismatch just leaves CAC's hum alone. Gated on
 * crittersandcompanions AND naturalist in BuildingBridgesMixinPlugin; client only.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.sound.DragonflySoundInstance", remap = false)
public abstract class CritterDragonflyHumMixin {

    @Unique private static Field bb$entityField;
    @Unique private static boolean bb$fieldTried;

    @Unique private UUID bb$id;
    @Unique private boolean bb$idTried;
    @Unique private boolean bb$decided;

    @Inject(method = {"m_7767_", "canPlaySound"}, at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bb$suppressCacHum(CallbackInfoReturnable<Boolean> cir) {
        try {
            if (!bb$idTried) {
                bb$idTried = true;
                bb$id = bb$readId();
            }
            if (bb$id == null) return;
            boolean suppressed;
            if (bb$decided) {
                suppressed = CritterAudioBridge.isCacDragonflySuppressed(bb$id);
            } else {
                bb$decided = true;
                suppressed = CritterAudioBridge.suppressCacDragonfly(bb$id, this);
            }
            if (suppressed) cir.setReturnValue(false);
        } catch (Throwable ignored) {
            // never break CAC's sound path: fall through to its own canPlaySound
        }
    }

    @Unique
    private UUID bb$readId() {
        try {
            if (!bb$fieldTried) {
                bb$fieldTried = true;
                Field f = ((Object) this).getClass().getDeclaredField("dragonfly");
                f.setAccessible(true);
                bb$entityField = f;
            }
            if (bb$entityField == null) return null;
            Object o = bb$entityField.get(this);
            return o instanceof Entity e ? e.getUUID() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
