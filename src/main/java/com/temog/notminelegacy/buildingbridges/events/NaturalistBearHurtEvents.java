package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Damage-triggered wake + temper response for the Naturalist Bear.
 *
 * <ul>
 *   <li><b>Any bear hit</b> (adult or cub) gets its sleep wake-lock set, so a napping bear actually
 *       wakes when struck instead of dozing through it.</li>
 *   <li><b>A cub hit</b> additionally wakes every nearby adult bear — a mother rouses the instant her
 *       cub is struck. Which adult then attacks is left to the cub-protection goals.</li>
 *   <li><b>A wild adult hit</b> responds by temper: Gentle/Skittish (temper 1-2) only gets one step
 *       angrier and does NOT fight back; Neutral and up (temper 3+) retaliates against the attacker.</li>
 * </ul>
 *
 * Bee stings never escalate temper ({@code modifyTemper} self-guards) and are never retaliated
 * against. Other bears are never retaliated against here — bear-vs-bear is the scripted standoff's
 * job. Tamed bears keep their existing owner-based handling (this only escalates/retaliates for wild
 * bears). Natural damage (fall, fire, drowning — no living attacker) only sets the wake lock.
 */
public final class NaturalistBearHurtEvents {

    /** Ticks a struck bear is forced awake — long enough to rouse and reassess before it can re-nap. */
    public static final int WAKE_LOCK_TICKS = 100;
    /** Radius around a struck cub within which adult bears wake. */
    private static final double PARENT_ALERT_RADIUS = 24.0;

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Process-wide one-shot guard for {@link #warnMixinMissing()} — see its javadoc. */
    private static final AtomicBoolean WARNED_MIXIN_MISSING = new AtomicBoolean();

    private NaturalistBearHurtEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearHurtEvents.class);
    }

    @SubscribeEvent
    public static void onBearHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Bear bear)) return;
        if (bear.level().isClientSide()) return;
        // Every cast below (this bear, and every same-type adult found further down) relies on
        // IBearTameCompanion — checked once here, since the mixin that provides it applies (or
        // doesn't) per-class, not per-instance.
        if (!(bear instanceof IBearTameCompanion tame)) {
            warnMixinMissing();
            return;
        }
        if (!tame.buildingbridges$participating()) return; // bridge off for this bear
        tame.buildingbridges$setWakeLock(WAKE_LOCK_TICKS); // any hit wakes a sleeping bear

        // Cub struck — rouse every nearby adult bear. Which one attacks is left to the cub-protection goals.
        if (bear.isBaby()) {
            bear.level().getEntitiesOfClass(Bear.class,
                bear.getBoundingBox().inflate(PARENT_ALERT_RADIUS),
                other -> other != bear && !other.isBaby() && other.isAlive()
            ).forEach(adult -> {
                IBearTameCompanion t = (IBearTameCompanion) adult;
                if (t.buildingbridges$participating()) t.buildingbridges$setWakeLock(WAKE_LOCK_TICKS);
            });
            return;
        }

        // Adult temper response is wild-only — tamed bears keep their owner-based handling.
        if (tame.buildingbridges$isTame()) return;

        LivingEntity attacker = event.getSource().getEntity() instanceof LivingEntity le ? le : null;
        if (attacker == null || attacker == bear) return;   // natural damage — woke, nothing more
        if (attacker instanceof Bear) return;               // bear-vs-bear is the standoff's job
        if (attacker instanceof Player player && (player.isCreative() || player.isSpectator())) return;

        if (tame.buildingbridges$getTemper() <= 2) {
            // Gentle/Skittish: a hit only unsettles them — one step angrier, but no retaliation yet.
            // modifyTemper self-guards bee stings, so a bee can't push a timid bear's temper up.
            tame.buildingbridges$modifyTemper(1);
        } else if (!(attacker instanceof Bee)) {
            // Neutral (3) and up: fight back. (A bee sting isn't worth chasing.)
            bear.setTarget(attacker);
        }
    }

    /** Logs once, process-wide, the moment a bear turns up without {@link IBearTameCompanion} —
     *  e.g. the BuildingBridges mixin jar's {@code MixinConfigs} manifest attribute went missing,
     *  so none of this mod's mixins wove in at all. Never throws past this: worst case is a hurt
     *  bear that doesn't wake/retaliate, not a crashed damage event. */
    private static void warnMixinMissing() {
        if (WARNED_MIXIN_MISSING.compareAndSet(false, true)) {
            LOGGER.warn("[BuildingBridges] Naturalist Bear is missing the BuildingBridges bear "
                    + "taming/companion mixin (MixinConfigs manifest attribute missing from the "
                    + "jar?); bear wake/temper-on-hit bridge disabled");
        }
    }
}
