package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Damage-triggered herd rally for AM's {@link EntityElephant}.
 *
 * <p>Complements the proximity-based protection in {@code AMElephantCalfDefenseGoal} /
 * {@code AMElephantCalfShelterGoal} (which react to a {@code young_threats}-listed species or
 * untrusted player merely being nearby): this reacts to an actual hit, from ANY living attacker,
 * regardless of species classification.
 *
 * <p>AM's own self-defense rule only lets tusked adults retaliate when hit directly (see
 * {@code EntityElephant}'s {@code HurtByTargetGoal}/{@code PanicGoal} overrides) — that native
 * rule is left untouched here for the directly-hit individual. The herd-wide alert below is
 * broadened past it, same as {@code AMElephantCalfDefenseGoal}: every non-baby adult (tusked or
 * not) joins in when one of the herd is hurt, not just the tusked ones — a guardian that wasn't
 * itself hit has no competing native {@code PanicGoal} to race against (that goal requires
 * {@code shouldPanic()}, i.e. having been hurt itself), so AM's vanilla {@code MeleeAttackGoal}
 * engages it cleanly regardless of tusks. So this handler:
 * <ul>
 *   <li><b>A tusked adult hurt</b> — targets its attacker directly (self-retaliation, AM's own
 *       native rule, untouched).</li>
 *   <li><b>Any elephant hurt</b> (baby especially, but also a tuskless adult that can only
 *       flee on its own behalf) — every nearby adult of its own species, tusked or not, targets
 *       the attacker instead, so the herd responds even though the one that was actually hit
 *       can't defend itself.</li>
 * </ul>
 *
 * A trusted owner's hit does not become a target (mirrors the proactive goals' player-trust
 * check). Natural damage (fall, fire, drowning — no living attacker) is ignored.
 *
 * <p>Also resets {@link IElephantBridge#buildingbridges$setWakeLock} (the same lock
 * {@code AMElephantSleepGoal} checks) on every elephant touched here, hurt or guardian alike —
 * "resets the sleep cycle" so none of them nod straight back off the instant the fight ends,
 * mirroring the rhino's own combat-wakes-and-keeps-awake behaviour.
 */
public final class AMElephantCalfHurtEvents {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Radius around a hurt elephant that nearby adults (tusked or not) of its own type retaliate within. */
    private static final double HERD_ALERT_RADIUS = 24.0;

    /** Process-wide one-shot guard for {@link #warnMixinMissing()} — see its javadoc. */
    private static final AtomicBoolean WARNED_MIXIN_MISSING = new AtomicBoolean();

    private AMElephantCalfHurtEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AMElephantCalfHurtEvents.class);
    }

    @SubscribeEvent
    public static void onElephantHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof EntityElephant elephant)) return;
        if (elephant.level().isClientSide()) return;
        if (!AmMegafaunaToggle.on()) return;
        // Every cast below (this elephant, and every same-type guardian found further down) relies
        // on IElephantBridge — checked once here, since the mixin that provides it applies (or
        // doesn't) per-class, not per-instance.
        if (!(elephant instanceof IElephantBridge)) {
            warnMixinMissing();
            return;
        }
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return; // natural damage — ignore
        if (isTrustedOwner(elephant, attacker)) return;

        ((IElephantBridge) elephant).buildingbridges$setWakeLock(IElephantBridge.FRIGHT_WAKE_LOCK_TICKS);
        if (!elephant.isBaby() && elephant.isTusked()) {
            elephant.setTarget(attacker);
        }

        EntityType<?> ownType = elephant.getType();
        elephant.level().getEntitiesOfClass(
            EntityElephant.class,
            elephant.getBoundingBox().inflate(HERD_ALERT_RADIUS),
            other -> other != elephant && other.isAlive() && other.getType() == ownType
                    && !other.isBaby()
        ).forEach(guardian -> {
            if (isTrustedOwner(guardian, attacker)) return;
            ((IElephantBridge) guardian).buildingbridges$setWakeLock(IElephantBridge.FRIGHT_WAKE_LOCK_TICKS);
            guardian.setTarget(attacker);
        });
    }

    /** True if {@code attacker} is a player {@code elephant} is tamed by. */
    private static boolean isTrustedOwner(EntityElephant elephant, LivingEntity attacker) {
        if (!(attacker instanceof Player p)) return false;
        return ((IElephantBridge) elephant).buildingbridges$isTrustedPlayer(p);
    }

    /** Logs once, process-wide, the moment an elephant turns up without {@link IElephantBridge} —
     *  e.g. the BuildingBridges mixin jar's {@code MixinConfigs} manifest attribute went missing,
     *  so none of this mod's mixins wove in at all. Never throws past this: worst case is a hurt
     *  elephant that doesn't rally its herd, not a crashed damage event. */
    private static void warnMixinMissing() {
        if (WARNED_MIXIN_MISSING.compareAndSet(false, true)) {
            LOGGER.warn("[BuildingBridges] Alex's Mobs EntityElephant is missing the BuildingBridges "
                    + "elephant bridge mixin (MixinConfigs manifest attribute missing from the jar?); "
                    + "elephant herd-rally/wake-lock bridge disabled");
        }
    }
}
