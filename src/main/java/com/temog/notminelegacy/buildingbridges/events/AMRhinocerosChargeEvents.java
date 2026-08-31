package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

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

    private AMRhinocerosChargeEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMRhinocerosChargeEvents.class);
    }

    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof EntityRhinoceros rhino)) return;
        IRhinocerosBridge bridge = (IRhinocerosBridge) rhino;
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
}
