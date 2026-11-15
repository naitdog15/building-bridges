package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Impact;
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
 * The impact hook of the AE2 x Oh My Meteors bridge. Oh My Meteors funnels every block or entity impact of a
 * falling meteor through {@code MeteorProjectileEntity#explodeMeteor()}, which first discards the entity and
 * then explodes it and places its meteoric rock structure. This mixin looks at the very start of that method.
 * If the meteor carries BB's AE2 claim ({@code omm_variant = buildingbridges:ae2} in its persistent data) and
 * {@link MeteorsAe2Impact#tryHandle(Entity)} lands it as an AE2 site, the original method is cancelled so OMM
 * does not blast and build a second time. Anything else passes through untouched.
 *
 * <p>Why this method: it is an Oh My Meteors name (so it is not remapped in production), it is reached after
 * OMM's own collision, bypass-block and sinking logic, and the lasers never call it. {@code detonateSimple},
 * {@code tick} and {@code onHitBlock} are deliberately NOT hooked.
 *
 * <p>No Oh My Meteors types appear here: the target is a string, the handler takes only {@link CallbackInfo},
 * and there is no {@code @Shadow} (a missing shadow would stop the mixin from applying at all). Everything
 * optional is reached by cached reflection inside MeteorsAe2Impact. {@code remap = false} because OMM is not
 * Minecraft code, so there is nothing for the refmap to look up. {@code require = 0}: if OMM renames the
 * method, the injector quietly does nothing and every meteor lands as plain Oh My Meteors.
 *
 * <p>explodeMeteor also runs on the client (it only discards and sets a flag there), so the handler returns at
 * once on the client and never cancels there. A throwing handler never cancels. Applied only when both ae2 and
 * ohmymeteors are installed (see BuildingBridgesMixinPlugin). Written against Oh My Meteors 1.5.0 source and
 * not yet run in game.
 */
@Pseudo
@Mixin(targets = "me.emafire003.dev.ohmymeteors.entities.MeteorProjectileEntity", remap = false)
public abstract class MeteorProjectileAe2VariantMixin {

    @Unique private static final Logger BB_LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorAe2Variant");
    @Unique private static volatile boolean bb$warnedFailure;

    @Inject(method = "explodeMeteor", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$replaceImpact(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            if (self.level().isClientSide()) {
                return;
            }
            if (MeteorsAe2Impact.tryHandle(self)) {
                ci.cancel();
            }
        } catch (Throwable t) {
            // Never cancel on an error: Oh My Meteors then runs its normal impact.
            if (!bb$warnedFailure) {
                bb$warnedFailure = true;
                BB_LOGGER.warn("[BuildingBridges] The AE2 meteor impact hook failed; Oh My Meteors keeps its normal impact.", t);
            }
        }
    }
}
