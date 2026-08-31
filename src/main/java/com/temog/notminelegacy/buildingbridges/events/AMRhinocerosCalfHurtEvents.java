package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Damage-triggered wake + retaliation for AM's {@link EntityRhinoceros}.
 *
 * <p>Complements the proximity-based protection in {@code AMRhinocerosCalfDefenseGoal} /
 * {@code AMRhinocerosCalfShelterGoal} (which react to a {@code young_threats}-listed species or
 * untrusted player merely being nearby): this reacts to an actual hit, from ANY living attacker,
 * regardless of species classification.
 *
 * <ul>
 *   <li><b>Any rhino hurt</b> (adult or calf) targets its attacker and sets the sleep-cycle wake
 *       lock ({@link IRhinocerosBridge#WAKE_LOCK_TICKS}) — this is what makes a sleeping rhino
 *       actually wake up and stay awake when struck, rather than the disturbance/target check
 *       merely happening to catch it a tick later.</li>
 *   <li><b>A calf hurt</b> additionally makes every nearby adult of its own type target the
 *       attacker and wake — a rhino mother defends her young the instant it's struck, even if
 *       the attacker isn't on the ecosystem young-threats list (e.g. a player).</li>
 * </ul>
 *
 * A trusted player's hit does not become a target for the rhino it's trusted by (mirrors the
 * melee/charge/defense goals), but the wake lock is still set — being hit still interrupts a nap
 * regardless of who did it. Natural damage (fall, fire, drowning — no living attacker) is ignored.
 */
public final class AMRhinocerosCalfHurtEvents {

    /** Radius around a hurt calf that nearby adults of its own type retaliate/wake within. */
    private static final double PARENT_ALERT_RADIUS = 24.0;

    private AMRhinocerosCalfHurtEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMRhinocerosCalfHurtEvents.class);
    }

    @SubscribeEvent
    public static void onRhinoHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof EntityRhinoceros rhino)) return;
        if (rhino.level().isClientSide()) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return; // natural damage — ignore

        wakeAndTarget(rhino, attacker);

        if (!rhino.isBaby()) return;

        // Calf hurt — every nearby adult of the same type wakes and retaliates too.
        rhino.level().getEntitiesOfClass(
            EntityRhinoceros.class,
            rhino.getBoundingBox().inflate(PARENT_ALERT_RADIUS),
            other -> other != rhino && !other.isBaby() && other.isAlive()
        ).forEach(parent -> wakeAndTarget(parent, attacker));
    }

    /** Resets the sleep-cycle wake lock and, unless {@code attacker} is a player {@code rhino} trusts, targets it. */
    private static void wakeAndTarget(EntityRhinoceros rhino, LivingEntity attacker) {
        IRhinocerosBridge bridge = (IRhinocerosBridge) rhino;
        bridge.buildingbridges$setWakeLock(IRhinocerosBridge.WAKE_LOCK_TICKS);
        if (attacker instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p)) return;
        rhino.setTarget(attacker);
    }
}
