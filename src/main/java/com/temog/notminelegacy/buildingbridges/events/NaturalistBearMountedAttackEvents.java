package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Mounted-attack relay for tamed Naturalist Bears.
 *
 * When the rider presses LMB on an entity while riding a tamed bear, this handler
 * cancels the player's own melee swing and has the bear perform a full-force swipe
 * at that entity instead — applying the bear's ATTACK_DAMAGE attribute + knockback and
 * playing the existing grab animation ("animation.sf_nba.bear.attack" via IS_GRABBING).
 *
 * A 20-tick cooldown (1 second) is enforced on the bear so rapid LMB clicks do not
 * spam the animation or repeatedly cancel attack packets.
 */
public final class NaturalistBearMountedAttackEvents {

    private NaturalistBearMountedAttackEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearMountedAttackEvents.class);
    }

    @SubscribeEvent
    public static void onPlayerAttack(AttackEntityEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        var vehicle = event.getEntity().getVehicle();
        if (!(vehicle instanceof com.starfish_studios.naturalist.common.entity.Bear)) return;
        if (!(vehicle instanceof IBearTameCompanion tame)) return;
        if (!tame.buildingbridges$participating()) return;
        if (!tame.buildingbridges$isTame()) return;
        if (!tame.buildingbridges$isMountedAttackReady()) return;

        tame.buildingbridges$performMountedAttack(event.getTarget());
        event.setCanceled(true);
    }
}
