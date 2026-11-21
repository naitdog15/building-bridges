package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.meteors.ward.MeteorWardPolicy;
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
 * Impact backstop of the Sky Ward: a meteor that slipped past the join veto and the sweep (prediction over unloaded
 * columns, a ward that started after it joined, an entity-hit explosion) and is about to explode inside a ward is
 * discarded here and turned into a tribute chest instead.
 *
 * <p>Priority 900, deliberately BELOW Oh No, More Meteors' default 1000 (BB's other meteor mixins use 1100, after
 * it): the ward must run before ONMM's takeover discards the meteor and builds its crater or Komit Kitty impact.
 * No Oh My Meteors types appear here; the target is a string, {@code remap = false}, {@code require = 0}, so no
 * refmap entry is needed (like BB's other meteor mixins). Applied only when Remnant Stars and Oh My Meteors are
 * installed (see BuildingBridgesMixinPlugin). A throwing handler never cancels.
 */
@Pseudo
@Mixin(targets = "me.emafire003.dev.ohmymeteors.entities.MeteorProjectileEntity", remap = false, priority = 900)
public abstract class MeteorProjectileWardImpactMixin {

    @Unique private static final Logger BB_WARD_LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWardImpact");
    @Unique private static volatile boolean bb$warnedWardFailure;

    @Inject(method = "explodeMeteor", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$wardImpactHead(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            if (self.level().isClientSide()) {
                return;
            }
            if (MeteorWardPolicy.backstop(self)) {
                ci.cancel();
            }
        } catch (Throwable t) {
            if (!bb$warnedWardFailure) {
                bb$warnedWardFailure = true;
                BB_WARD_LOGGER.warn("[BuildingBridges] The Sky Ward impact backstop failed; Oh My Meteors keeps its normal impact.", t);
            }
        }
    }
}
