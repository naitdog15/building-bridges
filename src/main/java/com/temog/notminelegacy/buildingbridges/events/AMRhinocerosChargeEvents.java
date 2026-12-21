package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Forge event handler for AM Rhinoceros charge behaviour enhancements.
 *
 * <p>Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}
 * only when {@code alexsmobs} is loaded.
 *
 * <h3>Push immunity during wind-up and charge</h3>
 * Without this, a single sword hit stops the rhino cold — the normal melee-attack
 * knockback overrides the nav momentum. We cancel any incoming knockback while the rhino
 * is winding up (BB_IS_PREPARING) or charging (BB_IS_CHARGING) so the charge can only be
 * stopped by:
 *   <ul>
 *     <li>Ramming its target (single decisive hit → charge ends)</li>
 *     <li>The path completing or the {@code MAX_CHARGE_TICKS} timeout</li>
 *     <li>The target dying or fleeing out of {@code canContinueToUse()} range</li>
 *   </ul>
 * This matches how real charging animals behave — they can't be deflected
 * mid-run by a light strike.
 *
 * <p>Implementation note: {@code m_6094_} (isPushable) is not declared in
 * {@code EntityRhinoceros} (only inherited from {@code Animal}), so a HEAD inject
 * on that method fails at runtime in Mixin 0.8.5. This Forge event approach is
 * the correct workaround — it intercepts the knockback vector at the source
 * rather than trying to override pushability.
 */
public final class AMRhinocerosChargeEvents {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Process-wide one-shot guard for {@link #warnMixinMissing()} — see its javadoc. */
    private static final AtomicBoolean WARNED_MIXIN_MISSING = new AtomicBoolean();

    private AMRhinocerosChargeEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMRhinocerosChargeEvents.class);
    }

    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof EntityRhinoceros rhino)) return;
        if (!AmMegafaunaToggle.on()) return;
        if (!(rhino instanceof IRhinocerosBridge bridge)) {
            warnMixinMissing();
            return;
        }
        // Immune while charging (can't be deflected mid-run) AND while winding up (a
        // rhino digging in for a charge shouldn't be shoved off its mark by a light hit).
        if (bridge.buildingbridges$isCharging() || bridge.buildingbridges$isPreparing()) {
            event.setCanceled(true);
            return;
        }
        // A belly-down (lying) sleeping rhino is too heavy to knock back either. A standing doze
        // is left normally movable. (A hit still wakes it via the target/hurt path, after which
        // knockback applies again as usual.)
        if (bridge.buildingbridges$isSleeping() && !bridge.buildingbridges$isSleepStanding()) {
            event.setCanceled(true);
        }
    }

    /** Logs once, process-wide, the moment a rhino turns up without {@link IRhinocerosBridge} —
     *  e.g. the BuildingBridges mixin jar's {@code MixinConfigs} manifest attribute went missing,
     *  so none of this mod's mixins wove in at all. Never throws past this: worst case is normal
     *  vanilla knockback during a charge/sleep, not a crashed knockback event. */
    private static void warnMixinMissing() {
        if (WARNED_MIXIN_MISSING.compareAndSet(false, true)) {
            LOGGER.warn("[BuildingBridges] Alex's Mobs EntityRhinoceros is missing the "
                    + "BuildingBridges rhinoceros bridge mixin (MixinConfigs manifest attribute "
                    + "missing from the jar?); rhino charge/sleep knockback immunity disabled");
        }
    }
}
