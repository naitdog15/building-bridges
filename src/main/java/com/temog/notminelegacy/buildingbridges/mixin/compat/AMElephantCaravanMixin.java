package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.github.alexthe666.alexsmobs.entity.ai.ElephantAIFollowCaravan;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes AM's herd-follow goal yield to the grafted water-drinking pair (FX-07c herd drinking).
 *
 * <p>{@code ElephantAIFollowCaravan} (goal priority 7) is how wild AM elephants herd: every
 * untusked elephant joins a caravan behind a tusked leader, and the goal's
 * {@code canContinueToUse} keeps returning true for as long as the chain holds — even while
 * the follower is standing still right next to the head. It therefore owns the MOVE flag
 * near-permanently, which starves everything below it: the priority-8 water goals (and AM's
 * own priority-8 bee-avoid) can simply never start on a caravan follower. In practice only
 * the herd leader ever drank.
 *
 * <p>Fix: while an elephant has <em>drink intent</em> (it is drinking, walking to water, or
 * holding a live herd prompt — see {@link IElephantBridge#buildingbridges$hasDrinkIntent()}),
 * the caravan goal reports unusable. A running instance stops (its own {@code stop()} calls
 * {@code leaveCaravan()}, freeing the MOVE flag for the water goals) and {@code canUse}
 * won't re-join until the drink is over, at which point the follower falls back in line.
 *
 * <p>Guarded on {@code alexsmobs} in {@code BuildingBridgesMixinPlugin} alongside
 * {@code AMElephantBridgeMixin}; the compile-time class reference is safe for the same
 * reason (AM jar in {@code run/mods_raw/}, plugin gates runtime classloading).
 */
@Mixin(value = ElephantAIFollowCaravan.class, remap = false)
public abstract class AMElephantCaravanMixin {

    @Shadow @Final public EntityElephant elephant;

    // method = "m_8036_"/"m_8045_" (canUse/canContinueToUse's real SRG names) — ElephantAIFollowCaravan
    // is a third-party Goal subclass; its compiled canUse()/canContinueToUse() overrides ship under
    // these SRG names even in the "deobfuscated" dev jar, so the literal names fail to bind.
    // Confirmed via javap against run/mods_raw/alexsmobs-*.jar.
    @Inject(method = {"canUse", "m_8036_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$yieldToDrinkOnUse(CallbackInfoReturnable<Boolean> cir) {
        if (AmMegafaunaToggle.on() && ((IElephantBridge) this.elephant).buildingbridges$hasDrinkIntent()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = {"canContinueToUse", "m_8045_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void bb$yieldToDrinkOnContinue(CallbackInfoReturnable<Boolean> cir) {
        if (AmMegafaunaToggle.on() && ((IElephantBridge) this.elephant).buildingbridges$hasDrinkIntent()) {
            cir.setReturnValue(false);
        }
    }
}
