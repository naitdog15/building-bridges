package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsSkyStoneTrickle;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The post-impact hook of the Sky Stone trickle in PLAIN Oh My Meteors craters. It looks at every normal return
 * of {@code MeteorProjectileEntity#explodeMeteor()}, after the blast and the meteoric rock structure are done,
 * and hands the meteor to {@link MeteorsSkyStoneTrickle#onPlainImpact(Entity)}, which only queues a short
 * delayed pass (so a structure that finishes placing a moment later is covered too) and only for meteors that are
 * unclaimed or claimed as {@code ohnomoremeteors:plain}.
 *
 * <p>This is a separate mixin from MeteorProjectileAe2VariantMixin on purpose: that one takes over the impact of
 * Sky Stone meteors at HEAD and cancels the method (so nothing here runs for them); this one never cancels and
 * never changes the method. No Oh My Meteors types appear here; the target is a string, {@code remap = false},
 * {@code require = 0}. A throwing handler is swallowed. Applied under the same gate as the variant mixin
 * (AE2 and Oh My Meteors installed, see BuildingBridgesMixinPlugin).
 */
@Pseudo
@Mixin(targets = "me.emafire003.dev.ohmymeteors.entities.MeteorProjectileEntity", remap = false)
public abstract class MeteorProjectileSkyStoneTrickleMixin {

    @Unique private static final Logger BB_TRICKLE_LOGGER = LoggerFactory.getLogger("BuildingBridges/SkyStoneTrickle");
    @Unique private static volatile boolean bb$warnedTrickleFailure;

    @Inject(method = "explodeMeteor", at = @At("RETURN"), remap = false, require = 0)
    private void bb$skyStoneTrickle(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            if (self.level().isClientSide()) {
                return;
            }
            MeteorsSkyStoneTrickle.onPlainImpact(self);
        } catch (Throwable t) {
            if (!bb$warnedTrickleFailure) {
                bb$warnedTrickleFailure = true;
                BB_TRICKLE_LOGGER.warn("[BuildingBridges] The Sky Stone trickle hook failed; plain craters stay as they are.", t);
            }
        }
    }
}
