package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRiteQueue;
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
 * The impact hook of the Remnant Stars meteor rites for the plain and Oh No, More Meteors! variant rite meteors (the
 * sky stone rite has its own hook, MeteorProjectileAe2VariantMixin). A paid rite meteor must never land as a plain
 * fallback (ruling 6):
 * <ul>
 *   <li>HEAD of {@code explodeMeteor()}: Oh No, More Meteors! cancels the method in its own HEAD callback when it takes
 *       a variant meteor over, so a paid variant meteor that reaches this callback was declined by it (water at the
 *       point, the variant switched off, ONMM missing). MeteorRiteQueue then sends the meteor again, diverted, and
 *       this callback cancels the plain impact. A paid plain meteor goes on to OMM's own impact (its result) and is
 *       marked as landing.</li>
 *   <li>RETURN of {@code explodeMeteor()}: OMM's impact finished normally; the plain delivery counts as delivered.</li>
 * </ul>
 * Meteors without rite provenance and sky stone meteors return at once and are never touched.
 *
 * <p>Priority 1100 (default 1000): like the AE2 hook, this must run AFTER Oh No, More Meteors!' HEAD callback on the
 * same method, so that ONMM's takeover (which cancels) comes first. No Oh My Meteors types appear here; the target is
 * a string, {@code remap = false}, {@code require = 0}. A throwing handler never cancels. Applied only when Remnant
 * Stars and Oh My Meteors are installed (see BuildingBridgesMixinPlugin), with or without AE2.
 */
@Pseudo
@Mixin(targets = "me.emafire003.dev.ohmymeteors.entities.MeteorProjectileEntity", remap = false, priority = 1100)
public abstract class MeteorProjectileRiteImpactMixin {

    @Unique private static final Logger BB_RITE_LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorRiteImpact");
    @Unique private static volatile boolean bb$warnedRiteFailure;

    @Inject(method = "explodeMeteor", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$riteImpactHead(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            if (self.level().isClientSide() || !bb$isPaidNonSkyStone(self)) {
                return;
            }
            if (MeteorRiteQueue.paidImpactHead(self)) {
                ci.cancel();
            }
        } catch (Throwable t) {
            bb$warn(t);
        }
    }

    @Inject(method = "explodeMeteor", at = @At("RETURN"), remap = false, require = 0)
    private void bb$riteImpactReturn(CallbackInfo ci) {
        try {
            Entity self = (Entity) (Object) this;
            if (self.level().isClientSide() || !bb$isPaidNonSkyStone(self)) {
                return;
            }
            MeteorRiteQueue.paidImpactReturned(self);
        } catch (Throwable t) {
            bb$warn(t);
        }
    }

    /** A rite delivery id and no sky stone claim, read with vanilla calls only. Never throws. */
    @Unique
    private static boolean bb$isPaidNonSkyStone(Entity e) {
        try {
            net.minecraft.nbt.CompoundTag root = e.getPersistentData();
            return root.contains("buildingbridges", 10) && root.getCompound("buildingbridges").hasUUID("riteDelivery")
                    && !"buildingbridges:ae2".equals(root.getString("omm_variant"));
        } catch (Throwable t) {
            return false;
        }
    }

    @Unique
    private static void bb$warn(Throwable t) {
        if (!bb$warnedRiteFailure) {
            bb$warnedRiteFailure = true;
            BB_RITE_LOGGER.warn("[BuildingBridges] The meteor rite impact hook failed; Oh My Meteors keeps its normal impact.", t);
        }
    }
}
