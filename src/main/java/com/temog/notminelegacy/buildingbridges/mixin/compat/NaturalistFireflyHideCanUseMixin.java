package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gates Naturalist's FireflyHideInGrassGoal.canUse() at night.
 *
 * <p>Naturalist's original behavior fires when the firefly is being sun-burned
 * (i.e. exposed to direct sunlight during day). The user wants fireflies to
 * also occasionally try hiding at night — but rarely, on a 5% roll.
 *
 * <p>If the original {@code canUse()} returned true (it's day, sun-burning),
 * we don't interfere. If it returned false, we override at night with a
 * configurable chance.
 *
 * <p><b>Dispatch mixin onto vanilla {@code MoveToBlockGoal} rather than the string-targeted
 * {@code Firefly$FireflyHideInGrassGoal}</b> — {@code canUse} is declared directly there
 * (overriding {@code Goal}), and Mixin's refmap AP does not cover a vanilla-inherited method
 * reached through a third-party class reference (see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc).
 *
 * <p><b>KNOWN FUNCTIONAL GAP, not just a mechanical crash-fix — flagged rather than silently
 * shipped.</b> Confirmed via bytecode that {@code FireflyHideInGrassGoal.canUse()}'s native body
 * is exactly {@code if (isSunBurnTick()) return super.canUse(); else return false;} — i.e. on the
 * "not sunburn" branch (which covers BOTH plain daytime-non-sunburn AND every night tick — the
 * exact case this feature exists to intercept), the native method returns {@code false} WITHOUT
 * ever calling {@code super.canUse()}. A {@code RETURN}-point inject on {@code MoveToBlockGoal}
 * only ever fires when the native body's control flow actually reaches
 * {@code super.canUse()} — i.e. only on the "is sunburn" branch, where the result is already
 * {@code true} or a real (non-overridable) {@code false} from the super call itself. On the
 * "not sunburn" branch this inject is simply never invoked at all, so the night-hide chance roll
 * below never runs on the path it was designed for: this feature is effectively inert after this
 * fix. This is a genuine, load-bearing behavioural regression versus the original design intent —
 * not decided lightly. Fixing it properly would require either (a) a plain-merge full
 * reimplementation of both {@code isSunBurnTick()}'s check AND {@code MoveToBlockGoal.canUse()}'s
 * own internal cooldown/nearest-target-search logic (the latter not superficially small), which
 * also needs reflection to read the target goal's private {@code firefly} field for
 * {@code isSunBurnTick()}, or (b) accepting the loss. Left as the mechanical redirect (fixes the
 * boot-blocking Mixin crash) pending a decision from the user on whether (a) is worth the
 * reimplementation risk for this minor secondary behaviour.
 *
 * <p>Not {@code extends MoveToBlockGoal}: Mixin rejects a mixin whose Java supertype IS its own
 * exact {@code @Mixin} target ("Super class of mixin was not found in the hierarchy of target
 * class", confirmed empirically) — the declared supertype must be a proper ancestor, never the
 * same class. {@code mob} is reached via {@code @Shadow} instead.
 */
@Mixin(MoveToBlockGoal.class)
public abstract class NaturalistFireflyHideCanUseMixin {

    // NOTE (Mixin merge-collision fix): renamed with a canUse$-specific suffix — both this class
    // and NaturalistFireflyHideMixin are dispatch mixins onto the SAME shared vanilla
    // MoveToBlockGoal.class, and both originally declared a plain (non-@Inject-handler) @Unique
    // static helper named buildingbridges$isFireflyHideGoal + backing fields. Unlike @Inject
    // callback handlers (which Mixin's injector merge logic keeps independent even when multiple
    // mixins reuse the same handler name on a shared target — see the 22 XxxPreyMixin files'
    // identical buildingbridges$addNaturalistPrey handler name for the proven-safe precedent),
    // a plain @Unique member is merged as a genuine class member: the second mixin applied with
    // an identically-named member is silently SKIPPED ("Method overwrite conflict ... Skipping
    // method", confirmed via an actual boot log WARN), so this class's own copy of the helper
    // was dead code at runtime, and buildingbridges$nightHideRoll's own filter therefore never
    // guarded correctly. Fixed by giving every @Unique member here its own name.
    @Unique
    private static Class<?> buildingbridges$canUse$hideGoalClass;
    @Unique
    private static boolean buildingbridges$canUse$hideGoalClassResolved;

    @Shadow protected PathfinderMob mob;

    private static boolean buildingbridges$canUse$isFireflyHideGoal(Object o) {
        if (!buildingbridges$canUse$hideGoalClassResolved) {
            buildingbridges$canUse$hideGoalClassResolved = true;
            try {
                buildingbridges$canUse$hideGoalClass = Class.forName(
                        "com.starfish_studios.naturalist.common.entity.Firefly$FireflyHideInGrassGoal");
            } catch (ClassNotFoundException e) {
                buildingbridges$canUse$hideGoalClass = null;
            }
        }
        return buildingbridges$canUse$hideGoalClass != null && buildingbridges$canUse$hideGoalClass.isInstance(o);
    }

    @Inject(method = "canUse", at = @At("RETURN"), cancellable = true)
    private void buildingbridges$nightHideRoll(CallbackInfoReturnable<Boolean> cir) {
        if (!buildingbridges$canUse$isFireflyHideGoal(this)) return;
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return; // already passing (daytime sun-burn case)
        }
        // NOTE (see class javadoc's KNOWN FUNCTIONAL GAP section): this inject only ever fires on
        // the "is sunburn" branch of the native canUse() (the only branch that reaches
        // super.canUse() and therefore this RETURN point at all) — meaning cir.getReturnValue()
        // is only ever false here because the real MoveToBlockGoal search already failed on THAT
        // branch. The "not sunburn" branch (day-non-sunburn AND every night tick — the case this
        // feature exists to intercept) never reaches this inject point at all, so everything below
        // is presently unreachable in the one case it matters (night). Left in place, matching the
        // original design's shape, pending the fuller reimplementation discussed above; no longer
        // calling `super.canUse()` (no supertype relationship to MoveToBlockGoal is possible here —
        // see class javadoc) since re-invoking the search a second time on an already-failed result
        // would be redundant even if this branch were reachable.
        Level level = this.mob.level();
        if (level.isDay()) {
            return; // not night, leave as-is
        }
        if (!FireflyConfig.bridgeEnabled()) {
            return;
        }
        double chance = FireflyConfig.NIGHT_HIDE_CHANCE.get();
        if (chance <= 0.0D) {
            return;
        }
        if (level.random.nextDouble() < chance) {
            cir.setReturnValue(Boolean.TRUE);
        }
    }
}
