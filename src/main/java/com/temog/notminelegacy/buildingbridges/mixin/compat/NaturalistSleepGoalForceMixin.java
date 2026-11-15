package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.starfish_studios.naturalist.common.entity.core.ai.goal.SleepGoal;
import com.temog.notminelegacy.buildingbridges.client.debug.SleepDebugCommands;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.world.entity.PathfinderMob;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets the {@code /sleep} debug command force a Naturalist sleeper (Bear, Lion, Snake) to sleep
 * regardless of time-of-day.
 *
 * <p>Naturalist's {@code SleepGoal.canContinueToUse()} returns the entity's own time-gated
 * {@code canSleep()}, so simply flipping the sleeping flag doesn't stick — the goal un-sleeps it
 * on the next tick. Here we HEAD-inject both {@code canUse} and {@code canContinueToUse}: while a
 * forced-sleep deadline is stamped in the mob's persistent data (by {@code SleepDebugCommands}),
 * both return {@code true}, so the goal starts immediately (bypassing the movement/time gate) and
 * holds the mob asleep until the deadline passes or {@code /wake} clears it. The goal's own
 * {@code start()} still pins navigation, so the mob stays put.
 *
 * <p>Targets the base {@code SleepGoal}; Bear's {@code BearSleepGoal} subclass inherits these
 * methods (it only overrides {@code start()}), so bears are covered too. Guarded on the
 * {@code naturalist} modId. {@code FORCE_SLEEP_KEY} is a compile-time constant (inlined), so this
 * mixin carries no runtime dependency on the command class.
 */
@Mixin(value = SleepGoal.class, remap = false)
public abstract class NaturalistSleepGoalForceMixin {

    // SleepGoal's `private final E mob` (E extends PathfinderMob) erases to PathfinderMob.
    @Shadow @Final private PathfinderMob mob;

    // method = "m_8036_"/"m_8045_" (canUse/canContinueToUse's real SRG names) — Naturalist's
    // SleepGoal is a third-party Goal subclass; its compiled overrides ship under these SRG
    // names even in the "deobfuscated" dev jar (confirmed via javap against
    // run/mods_raw/naturalist-*.jar), so the literal names fail to bind.
    @Inject(method = {"canUse", "m_8036_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$forceCanUse(CallbackInfoReturnable<Boolean> cir) {
        if (bb$isForcedWake())   { cir.setReturnValue(false); return; }
        if (bb$bearStaysAwake()) { cir.setReturnValue(false); return; } // gameplay wins over debug force-sleep
        if (bb$isForcedSleep())  { cir.setReturnValue(true); }
    }

    @Inject(method = {"canContinueToUse", "m_8045_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$forceCanContinue(CallbackInfoReturnable<Boolean> cir) {
        if (bb$isForcedWake())   { cir.setReturnValue(false); return; }
        if (bb$bearStaysAwake()) { cir.setReturnValue(false); return; }
        if (bb$isForcedSleep())  { cir.setReturnValue(true); }
    }

    /**
     * Bears (only) never fall asleep — and are roused if already asleep — while they have a combat
     * target or were just struck (self or a nearby cub, via the wake lock set by
     * {@code NaturalistBearHurtEvents}). Sleep is reserved for wandering/idle bears. Non-bear
     * sleepers (Lion, Snake) are unaffected — the base {@link SleepGoal} keeps its own behaviour.
     */
    @Unique
    private boolean bb$bearStaysAwake() {
        if (!(this.mob instanceof Bear bear)) return false;
        if (bear.getTarget() != null) return true;
        IBearTameCompanion tame = (IBearTameCompanion) bear;
        if (tame.buildingbridges$isWakeLocked()) return true;
        return bb$honeyedOwnerAway(bear, tame);
    }

    /**
     * A tamed, honeyed bear that should be walking to its owner stays awake (and is roused): temper 1
     * beyond {@code NaturalistBearFollowWhenHoneyed}'s start distance (7 blocks), temper 2 beyond the
     * {@code honeyedTetherDist} of {@code NaturalistBearTetherGoal}. Those goals sit at priority 3 / 4, so
     * they can never interrupt Naturalist's priority-3 {@code SleepGoal} once it runs. Only reachable since
     * {@code NaturalistCanSleepDayFixMixin} lets bears sleep every day (before it they slept on day 1 only).
     */
    @Unique
    private static boolean bb$honeyedOwnerAway(Bear bear, IBearTameCompanion tame) {
        if (!tame.buildingbridges$isTame() || !tame.buildingbridges$isHoneyed()
                || tame.buildingbridges$isOrderedToSit()) return false;
        int temper = tame.buildingbridges$getTemper();
        if (temper != 1 && temper != 2) return false;
        java.util.UUID ownerId = tame.buildingbridges$getOwnerUUID();
        if (ownerId == null) return false;
        net.minecraft.world.entity.player.Player owner = bear.level().getPlayerByUUID(ownerId);
        if (owner == null || !owner.isAlive()) return false;
        double dist = temper == 1 ? 7.0D
                : com.temog.notminelegacy.buildingbridges.config.BearConfig.HONEYED_TETHER_DIST.get();
        return bear.distanceToSqr(owner) > dist * dist;
    }

    @Unique
    private boolean bb$isForcedSleep() {
        return this.mob != null
                && this.mob.getPersistentData().getLong(SleepDebugCommands.FORCE_SLEEP_KEY)
                        > this.mob.level().getGameTime();
    }

    @Unique
    private boolean bb$isForcedWake() {
        return this.mob != null
                && this.mob.getPersistentData().getLong(SleepDebugCommands.FORCE_WAKE_KEY)
                        > this.mob.level().getGameTime();
    }
}
