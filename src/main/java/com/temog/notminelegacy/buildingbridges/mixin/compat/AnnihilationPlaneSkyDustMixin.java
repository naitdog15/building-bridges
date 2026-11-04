package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Closes the Annihilation Plane sky dust loop of the AE2 x Oh My Meteors bridge. In Applied Energistics 2
 * 15.4.11 an Annihilation Plane placed at the top of the world facing up makes sky stone dust by itself
 * (one dust every 200 ticks). With the meteors bridge, sky dust must come only from impact craters, so
 * this mixin switches that generator off.
 *
 * <p>Where it hooks: {@code AnnihilationPlanePart#addToWorld()} is the only place the private field
 * {@code continuousGeneration} is assigned (it sets it to null, then to a new {@code ContinuousGeneration}
 * only for the top-of-world, facing-up case). The tick code only inserts items while that field is
 * non-null. So setting it back to null at the TAIL of {@code addToWorld} is enough.
 *
 * <p>No AE2 types appear here. The target is a string, the field is cleared by name through a cached
 * {@link Field}, and the handler takes only {@link CallbackInfo}. {@code remap = false} everywhere because
 * AE2 is not Minecraft code, so there is nothing for the refmap to look up. {@code addToWorld} has the same
 * name in every mapping, so no second spelling is needed. {@code require = 0}: if AE2 changes and the method
 * is gone, the mixin quietly does nothing instead of stopping the game.
 *
 * <p>Fails open: any reflection problem is logged once and the plane behaves exactly as AE2 made it.
 * Applied only when both ae2 and ohmymeteors are installed (see BuildingBridgesMixinPlugin), and at run time
 * only while the meteors compat is active and the {@code blockPlaneSkyDust} config flag is true.
 * Written against AE2 15.4.11 and not yet run in game.
 */
@Pseudo
@Mixin(targets = "appeng.parts.automation.AnnihilationPlanePart", remap = false)
public abstract class AnnihilationPlaneSkyDustMixin {

    @Unique private static final Logger BB_LOGGER = LoggerFactory.getLogger("BuildingBridges/PlaneSkyDust");
    @Unique private static final String BB_FIELD_NAME = "continuousGeneration";

    @Unique private static volatile Field bb$generationField;
    @Unique private static volatile boolean bb$fieldTried;
    @Unique private static volatile boolean bb$loggedBlocked;
    @Unique private static volatile boolean bb$warnedFailure;

    @Inject(method = "addToWorld", at = @At("TAIL"), remap = false, require = 0)
    private void bb$blockSkyDustGeneration(CallbackInfo ci) {
        try {
            if (!MeteorsCompatModule.isActive() || !MeteorsCompatConfig.blockPlaneSkyDust()) {
                return;
            }
            Field field = bb$findField(this.getClass());
            if (field == null) {
                return;
            }
            if (field.get(this) == null) {
                return; // nothing was generated here (not the top of the world, or not facing up)
            }
            field.set(this, null);
            if (!bb$loggedBlocked) {
                bb$loggedBlocked = true;
                BB_LOGGER.info("[BuildingBridges] Stopped an Annihilation Plane at the top of the world from generating sky stone dust (meteors compat). Further planes are handled silently.");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            // Fail open: leave the plane exactly as AE2 made it.
            if (!bb$warnedFailure) {
                bb$warnedFailure = true;
                BB_LOGGER.warn("[BuildingBridges] Could not switch off Annihilation Plane sky dust generation; leaving AE2 behaviour unchanged.", t);
            }
        }
    }

    /** Finds the private field once (this class, then its parents). Returns null and logs once if it is missing. */
    @Unique
    private static Field bb$findField(Class<?> type) {
        Field cached = bb$generationField;
        if (cached != null) {
            return cached;
        }
        if (bb$fieldTried) {
            return null;
        }
        bb$fieldTried = true;
        try {
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(BB_FIELD_NAME);
                    f.setAccessible(true);
                    bb$generationField = f;
                    return f;
                } catch (NoSuchFieldException ignored) {
                    // try the parent class
                }
            }
            BB_LOGGER.warn("[BuildingBridges] AE2's Annihilation Plane has no '{}' field (AE2 changed?); sky dust generation is left unchanged.", BB_FIELD_NAME);
        } catch (RuntimeException | LinkageError t) {
            BB_LOGGER.warn("[BuildingBridges] Could not read the Annihilation Plane's '{}' field; sky dust generation is left unchanged.", BB_FIELD_NAME, t);
        }
        return null;
    }
}
