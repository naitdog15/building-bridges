package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fix F1: Naturalist's {@code Bear.canSleep}, {@code Lion.canSleep} and {@code Snake.canSleep} compare the
 * CUMULATIVE world clock {@code Level.getDayTime()} (SRG {@code m_46468_}) against time-of-day constants
 * with no {@code % 24000}, so after world day 1 they never sleep again. javap of naturalist-5.0pre4
 * (the one {@code invokevirtual Level.m_46468_} at offset 4 of each {@code canSleep}, stored to the only
 * long local, no {@code lrem}):
 * <ul>
 *   <li>Bear: sleeps for 6000 &lt; t &lt; 23000 except 12000 &lt;= t &lt;= 18000 (not angry, not in water)</li>
 *   <li>Lion: 6000 &lt; t &lt; 13000 (no target, not in water)</li>
 *   <li>Snake (snake, coral_snake, rattlesnake): 12000 &lt; t &lt; 28000 except 18000 &lt; t &lt; 23000 (not angry,
 *       not in water); the window up to 28000 means "until 4000 of the next morning"</li>
 * </ul>
 *
 * <p>The fix keeps Naturalist's own constants (so a Naturalist update of the windows is followed): the
 * {@code getDayTime} call inside {@code canSleep} is redirected to the time of the current day
 * {@code d = floorMod(t, 24000)}; if that pass answers false, {@code canSleep} is evaluated once more with
 * {@code d + 24000}. So {@code canSleep} = original(d) OR original(d + 24000), which is exactly the intended
 * daily window including the snake's wrap past midnight; for bear and lion the second pass can never match.
 * Config {@code fixNaturalistSleepWindows} (default true) in {@code alex-mobs-&-naturalist-sleep.toml};
 * false = the original raw-counter behaviour, read at every call.
 *
 * <p>Unaffected: the {@code /sleep} {@code /wake} debug force and the bear stay-awake rules
 * ({@code NaturalistSleepGoalForceMixin} answers at HEAD of {@code SleepGoal.canUse/canContinueToUse}, before
 * {@code canSleep} runs); {@code NaturalistBearReturnToDenGoal} already uses {@code % 24000}.
 *
 * <p>{@code canSleep} is Naturalist's own interface method ({@code SleepingAnimal}), not obfuscated:
 * {@code remap = false}. The redirected call is vanilla: {@code remap = true} on the {@code @At} so the refmap
 * maps {@code getDayTime} to {@code m_46468_} in production (precedent {@code AMGiantSquidGripMixin}).
 * {@code @Pseudo}, string targets, {@code require = 0}: a miss leaves Naturalist's behaviour unchanged.
 * Gated by the {@code Naturalist*} prefix catch-all in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = {
        "com.starfish_studios.naturalist.common.entity.Bear",
        "com.starfish_studios.naturalist.common.entity.Lion",
        "com.starfish_studios.naturalist.common.entity.Snake"
})
public abstract class NaturalistCanSleepDayFixMixin {

    private static final long BB_DAY_LENGTH = 24000L;

    /** True while canSleep is re-evaluated with d + 24000 (server thread; plain per-entity field). */
    @Unique
    private boolean bb$nextMorningPass;
    /** Set by the redirect when it rewrote the day time during the current canSleep call. */
    @Unique
    private boolean bb$dayFixApplied;

    @Shadow(remap = false)
    public abstract boolean canSleep();

    @Redirect(method = "canSleep", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getDayTime()J", remap = true))
    private long bb$timeOfDay(Level level) {
        long t = level.getDayTime();
        if (!AmNatSleepConfig.fixNaturalistSleepWindows()) {
            return t;
        }
        this.bb$dayFixApplied = true;
        long d = Math.floorMod(t, BB_DAY_LENGTH);
        return this.bb$nextMorningPass ? d + BB_DAY_LENGTH : d;
    }

    @Inject(method = "canSleep", remap = false, require = 0, at = @At("RETURN"), cancellable = true)
    private void bb$alsoTryNextMorning(CallbackInfoReturnable<Boolean> cir) {
        if (this.bb$nextMorningPass) {
            return; // inner pass: its own result is returned to the outer pass below
        }
        boolean applied = this.bb$dayFixApplied;
        this.bb$dayFixApplied = false;
        if (!applied || cir.getReturnValueZ()) {
            return;
        }
        this.bb$nextMorningPass = true;
        try {
            if (this.canSleep()) {
                cir.setReturnValue(true);
            }
        } finally {
            this.bb$nextMorningPass = false;
            this.bb$dayFixApplied = false;
        }
    }
}
