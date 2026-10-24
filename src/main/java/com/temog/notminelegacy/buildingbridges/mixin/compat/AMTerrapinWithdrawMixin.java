package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityTerrapin;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemWithdrawSupport;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Grafts ecosystem-driven predator withdraw onto AM's {@code EntityTerrapin}.
 *
 * <h2>Why this is closer to a from-scratch addition than the Tortoise hook</h2>
 * EntityTerrapin has a genuine, fully-synced withdraw mechanic ({@code RETREATED}, driving
 * both the physics stop — {@code shouldStopMoving()}/{@code travel()} — and the client pose),
 * but it is narrowly triggered: only by a {@code Player} that is jumping/airborne above the
 * terrapin's eye height while it is out of water (an anti-"don't jump on my shell" defense,
 * paired with a retaliatory spin-launch). There is ZERO existing reaction to other mobs — no
 * {@code AvoidEntityGoal}, no fear list, no predator-triggered retreat of any kind (the only
 * other defence is the generic {@code PanicGoal}, flee-on-hurt). So unlike Tortoise, the
 * ecosystem fears list has no native analogue to hook onto here — it must newly drive the
 * existing {@code RETREATED}/{@code hideInShellTimer} state machine directly from
 * {@code tick()}, since there is no Goal at all behind shell-retreat to attach to instead.
 *
 * <h2>Why the timer top-up is REQUIRED, not optional</h2>
 * Calling {@code setRetreated(true)} alone (without also topping up the private
 * {@code hideInShellTimer}) would be silently overwritten back to {@code false} on the very
 * next server tick: native {@code tick()} unconditionally reassigns
 * {@code this.setRetreated(hideInShellTimer > 0 && !isSpinning())} every tick, and this
 * mixin's {@code @Inject} runs at {@code TAIL} — AFTER that line already ran this tick with
 * the OLD (not-yet-topped-up) timer value. So this injection does two things: tops up
 * {@code hideInShellTimer} so every SUBSEQUENT tick's native reassignment naturally
 * re-derives {@code true} (and decays on its own, ~1s, once the threat leaves — exactly
 * mirroring the native player-jump idiom), and explicitly calls {@code setRetreated(true)}
 * once itself to cover the CURRENT tick, which the native line already evaluated before we
 * had a chance to bump the timer.
 *
 * <p>Because {@code hasRetreated()}/{@code RETREATED} is real synced entity data (unlike
 * Tortoise's unsynced {@code canHide()}), this mixin only needs to run server-side — no
 * client-side {@code EcosystemLoader} access is required at all, sidestepping the
 * dedicated-server pitfall documented on {@link EcosystemWithdrawSupport}.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityTerrapin", remap = false)
public abstract class AMTerrapinWithdrawMixin extends Animal {

    @Shadow(remap = false)
    private int hideInShellTimer;

    protected AMTerrapinWithdrawMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    /**
     * Throttled every 10 ticks, matching the Tortoise hook's cadence for the same reason (a
     * per-tick nearby-entity scan on every wild terrapin is unnecessary cost for a flag that
     * only needs to react at "a predator just wandered into range" cadence). Skips entirely
     * while already spinning: the spin-launch counter-attack owns {@code RETREATED} for its
     * own duration via {@code handleSpin()} (which sets it {@code true} unconditionally every
     * spin tick), and topping up the timer mid-spin would only extend a state the spin
     * already re-derives itself once it ends.
     */
    // method = "m_8119_" (tick's real SRG name) — see AMGiantSquidGripMixin's javadoc note for
    // why EntityTerrapin's own compiled tick() override is unreachable under the literal name
    // "tick" (confirmed via javap against run/mods_raw/alexsmobs-*.jar).
    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$tickFearWithdraw(CallbackInfo ci) {
        if (this.level().isClientSide()) return;
        if (this.tickCount % 10 != 0) return;

        EntityTerrapin self = (EntityTerrapin) (Object) this;
        if (self.isSpinning()) return;

        if (EcosystemWithdrawSupport.hasFearedNeighbor(self, 10.0)) {
            this.hideInShellTimer = Math.max(this.hideInShellTimer, 20);
            self.setRetreated(true);
        }
    }
}
