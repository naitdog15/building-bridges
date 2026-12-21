package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import com.temog.notminelegacy.buildingbridges.compat.lso.SereneSeasonsBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import sfiomn.legendarysurvivaloverhaul.LegendarySurvivalOverhaul;
import sfiomn.legendarysurvivaloverhaul.common.integration.sereneseasons.SereneSeasonsModifier;

/**
 * Hardening and same-tick memoisation for LSO's Serene Seasons temperature modifier.
 *
 * <p>{@code remap = false} because LSO is a third-party Forge mod: its own methods keep their
 * source names in the shipped jar (nothing reobfuscates them), so selectors here use
 * {@code getWorldInfluence} and friends verbatim. Every target is declared on
 * {@link SereneSeasonsModifier} itself, so Mixin 0.8.5's inherited-method restriction does not
 * apply.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6 AND {@code sereneseasons}.
 *
 * <p>Three anchors, none of which assumes a line number or an instruction ordinal:
 * <ol>
 *   <li>a cancellable HEAD inject for the suspended/disabled fast path, which also absorbs
 *       {@code WeatherModifier}'s second call for free while a retry window is open;</li>
 *   <li>a redirect of the single {@code getUncaughtWorldInfluence} call — where the failure is
 *       actually observed, where a success is memoised, and where the same-tick memo is read
 *       (behind LSO's own two guards, so a hit can only replace work whose result it knows);</li>
 *   <li>a no-op redirect of the single {@code sereneSeasonsLoaded} PUTSTATIC, so the flag can
 *       never be cleared by this path — it also gates LSO's calendar, season cards, tooltips and
 *       bonemeal. Anchor 2 should already stop the catch block being reached at all; this is the
 *       guarantee that holds even if it isn't.</li>
 * </ol>
 *
 * <p>All state and logging live in {@link SereneSeasonsBreaker}, keyed per level.
 */
@Mixin(value = SereneSeasonsModifier.class, remap = false)
public abstract class LsoSereneSeasonsMixin {

    @Inject(method = "getWorldInfluence", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$suspendedFastPath(Player player, Level level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (SereneSeasonsBreaker.isActive() && SereneSeasonsBreaker.isSuppressed(level)) {
            cir.setReturnValue(0.0f);
        }
    }

    @Redirect(method = "getWorldInfluence",
            at = @At(value = "INVOKE",
                    target = "Lsfiomn/legendarysurvivaloverhaul/common/integration/sereneseasons/SereneSeasonsModifier;getUncaughtWorldInfluence(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)F"),
            remap = false)
    private float buildingbridges$guardedProbe(SereneSeasonsModifier self, Level level, BlockPos pos) {
        if (!SereneSeasonsBreaker.isActive()) {
            return self.getUncaughtWorldInfluence(level, pos);
        }
        float memoised = SereneSeasonsBreaker.memoised(level, pos);
        if (!Float.isNaN(memoised)) {
            return memoised;
        }
        try {
            float value = self.getUncaughtWorldInfluence(level, pos);
            SereneSeasonsBreaker.recordSuccess(level, pos, value);
            return value;
        } catch (Exception | LinkageError failure) {
            // Deliberately not a bare Error: an OutOfMemoryError or StackOverflowError is not
            // ours to swallow. LinkageError is, because a half-present Serene Seasons API is
            // exactly the "something weird has happened" case upstream's try/catch is aimed at.
            SereneSeasonsBreaker.recordFailure(level, failure);
            return 0.0f;
        }
    }

    @Redirect(method = "getWorldInfluence",
            at = @At(value = "FIELD",
                    target = "Lsfiomn/legendarysurvivaloverhaul/LegendarySurvivalOverhaul;sereneSeasonsLoaded:Z",
                    opcode = Opcodes.PUTSTATIC),
            remap = false)
    private void buildingbridges$keepSereneSeasonsLoaded(boolean value) {
        // Swallowing the write IS the fix (anchor 3) — the flag stays true whatever LSO decides.
        // With the master switch off, upstream behaviour: perform the write.
        if (!SereneSeasonsBreaker.isActive()) {
            LegendarySurvivalOverhaul.sereneSeasonsLoaded = value;
        }
    }
}
