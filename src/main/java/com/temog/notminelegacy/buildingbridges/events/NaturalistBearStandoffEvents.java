package com.temog.notminelegacy.buildingbridges.events;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Safety net that keeps a bear ALIVE while it is rearing in an active standoff.
 *
 * The fight itself is fully scripted by {@link com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearStandoffGoal}:
 * it applies its own non-lethal blows via setHealth and decides the winner/loser by health.
 * This handler exists ONLY to floor any OTHER incoming damage (a stray bee, a player swipe,
 * fall damage mid-grapple) at 1 heart so a bear locked in the rearing animation can't be
 * killed out from under the scripted fight.
 *
 * Scope is deliberately narrow — it triggers only when the victim's synced IS_STANDOFF flag
 * is true (i.e. it is actively rearing within close range of its rival). A bear NOT in a
 * standoff takes full damage as normal. This is important: the universal bear-vs-bear cap that
 * used to live here silently prevented adult bears from ever killing cubs, which broke the
 * cub-death temper-lock mechanic. Gating on IS_STANDOFF restores that — cubs are never in a
 * standoff, so lethal blows against them are no longer capped.
 */
public final class NaturalistBearStandoffEvents {

    private NaturalistBearStandoffEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearStandoffEvents.class);
    }

    @SubscribeEvent
    public static void onStandoffBearDamage(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (!(event.getEntity() instanceof Bear victim)) return;
        if (!(victim instanceof IBearTameCompanion tame)) return;
        if (!tame.buildingbridges$participating()) return;

        // Apply the floor-at-2HP cap for the ENTIRE fight plus the post-standoff window.
        //
        // CRITICAL: gate on hasStandoffPartner(), NOT isStandoff().  isStandoff() is the synced
        // POSE flag — it's only true within 2.5 blocks AND facing.  Naturalist's melee reach is
        // larger than 2.5 blocks, so if we gated the cap on isStandoff() there is a window where
        // the melee goal (activated by the mutual targets set in start()) lands a real, uncapped
        // hurt() blow before the bears are close/aligned enough for IS_STANDOFF to go true.  That
        // window is exactly how a bear was still being killed.
        //
        // hasStandoffPartner() is true for the whole fight (pairing set in start(), cleared in
        // stop()), so it caps EVERY hurt() path — melee, fall, fire — at 1 heart from the first
        // tick of the fight.  The post-standoff window then covers the 3-second aftermath.
        boolean protected_ = tame.buildingbridges$hasStandoffPartner()
                || tame.buildingbridges$isStandoff()
                || tame.buildingbridges$getPostStandoffProtectionTicks() > 0;
        if (!protected_) return;

        // Never let a bear in or immediately after a standoff be reduced below 1 heart.
        float allowed = Math.max(0f, victim.getHealth() - 2.0f);
        if (event.getAmount() > allowed) {
            event.setAmount(allowed);
        }
    }
}
