package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Tortoise;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.ITortoiseFearWithdraw;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemWithdrawSupport;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Grafts ecosystem-driven predator withdraw onto Naturalist's {@code Tortoise}.
 *
 * <h2>Why no new Goal, and why this is a one-boolean addition</h2>
 * Tortoise already ships a COMPLETE withdraw-in-place mechanic end-to-end: {@code HideGoal}
 * (goalSelector priority 1) stops movement, {@code hurt()} gives 20% damage mitigation,
 * {@code knockback()} gives a /4 reduction, and its own GeckoLib {@code hideController}
 * plays the shell animation — all four call sites are driven purely by {@code canHide()}.
 * The ONLY gap versus {@code defense_response: "withdraw"} is that native {@code canHide()}
 * only reacts to nearby non-sneaking players (a {@code TargetingConditions} selector), never
 * to other mobs — there is no {@code AvoidEntityGoal}, {@code PanicGoal}, or any flee goal at
 * all on Tortoise, so "withdraw instead of flee" is trivially satisfied today (there's
 * nothing to flee with). A dedicated Goal object could never fully drive this anyway, since
 * {@code canHide()} is consulted from damage/knockback math and a client-side animation
 * predicate, not just goal selection — the only correct extension point is the boolean
 * itself, upgraded at its single return site.
 *
 * <h2>Why a synced accessor, not a naive re-derive inside canHide()</h2>
 * {@code canHide()} is evaluated on WHICHEVER side calls it — the GeckoLib
 * {@code hideController} calls it directly from the renderer, unsynced. Naturalist's own
 * design works because {@code getNearbyPlayers()} is a pure world-state query, identical on
 * client and server. {@link EcosystemWithdrawSupport} reads {@code EcosystemLoader}, which is
 * populated by a reload listener that only ever fires on the logical/integrated server — a
 * genuine remote multiplayer client never receives that data-pack content. Re-evaluating the
 * helper directly inside {@code canHide()} would therefore silently see empty fears data on
 * a dedicated-server + remote-client topology (the shell animation could desync for
 * spectators even though the server has correctly frozen the entity). Computing the flag
 * server-side once every 10 ticks and mirroring it into a synced
 * {@code EntityDataAccessor<Boolean>} — the same idiom {@code NaturalistBearTamingMixin}
 * already uses for its own synced state, registered via a {@code <clinit>} TAIL inject so
 * the accessor ID follows Tortoise's own three fields without conflict — sidesteps this
 * entirely, and reuses 100% of the native mechanic (goal, damage mitigation, knockback,
 * animation) for free.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Tortoise", remap = false)
public abstract class NaturalistTortoiseWithdrawMixin extends TamableAnimal implements ITortoiseFearWithdraw {

    @Unique
    private static EntityDataAccessor<Boolean> buildingbridges$FEAR_WITHDRAW;

    protected NaturalistTortoiseWithdrawMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerAccessor(CallbackInfo ci) {
        buildingbridges$FEAR_WITHDRAW = SynchedEntityData.defineId(Tortoise.class, EntityDataSerializers.BOOLEAN);
    }

    // <init> TAIL rather than a defineSynchedData inject: confirmed via bytecode that Tortoise's
    // own defineSynchedData() unconditionally calls super.defineSynchedData() (so a Mob-targeted
    // redirect would also work), but by the time Tortoise's own constructor body runs, the Entity
    // constructor further up the chain has already called defineSynchedData() internally — so a
    // TAIL inject here reaches entityData.define() at the same effective point, staying on the
    // Tortoise target directly (matches canHide below, which must stay here — see its own
    // javadoc) without needing a second dispatch class for this one field-defining step. <init>
    // is JVM-reserved, never SRG-remapped.
    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void buildingbridges$defineData(EntityType<? extends TamableAnimal> entityType, Level level, CallbackInfo ci) {
        this.entityData.define(buildingbridges$FEAR_WITHDRAW, false);
    }

    /**
     * Server-only, throttled to once per 10 ticks — a per-tick nearby-entity scan on every
     * wild tortoise is unnecessary cost for a flag that only needs to react at roughly
     * "a predator just wandered into range" cadence. {@code canHide()}'s consumers (goal,
     * damage, animation) all tolerate a few ticks of staleness entering hide; leaving hide
     * already lingers for the rest of the native hide-goal's own cooldown, so the asymmetry
     * is unnoticeable in play.
     *
     * <p>Called from {@code NaturalistTortoiseTickMixin} (dispatches onto vanilla {@code Mob} —
     * {@code aiStep} is a genuine vanilla override, confirmed via bytecode that Tortoise's own
     * override unconditionally calls {@code super.aiStep()}) through the
     * {@link ITortoiseFearWithdraw} bridge, since that dispatch class cannot reach this class's
     * own {@code @Unique} accessor directly.
     */
    @Override
    public void buildingbridges$tickFearScan() {
        if (this.level().isClientSide()) return;
        if (this.tickCount % 10 != 0) return;
        this.entityData.set(buildingbridges$FEAR_WITHDRAW,
                EcosystemWithdrawSupport.hasFearedNeighbor(this, 10.0));
    }

    /**
     * Upgrades a false native result to true when a feared predator is nearby, preserving
     * the native tame-immunity rule — a tamed tortoise never hides, from a player OR a
     * predator, matching Naturalist's own design intent for tamed companions. Native
     * {@code canHide()} already short-circuits to {@code false} for tamed tortoises before
     * this injection runs, so the explicit {@code !isTame()} check here is a defensive
     * belt-and-suspenders against a future Naturalist reorder, not load-bearing today.
     */
    @Inject(method = "canHide", at = @At("RETURN"), cancellable = true, remap = false)
    private void buildingbridges$upgradeCanHide(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && !this.isTame()
                && this.entityData.get(buildingbridges$FEAR_WITHDRAW)) {
            cir.setReturnValue(true);
        }
    }
}
