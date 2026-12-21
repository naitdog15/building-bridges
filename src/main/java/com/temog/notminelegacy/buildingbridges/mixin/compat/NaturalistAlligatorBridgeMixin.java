package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorOwnerDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorReturnToNestGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.AlligatorSitGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} for Naturalist Alligator's tame/owner/sitting
 * infrastructure — see {@link INaturalistAlligatorBridge} for the full rationale (modeled on AM
 * Crocodile's own imprint-on-hatch mechanism for behavioural parity; Alligator has zero native
 * tame/owner infrastructure of its own).
 *
 * <p>Registers the tamed-behaviour goal set (sit, owner defense, return-to-nest) and dispatches
 * the synced state define/NBT persistence to {@code NaturalistAlligatorStateMixin} (see that
 * class's own javadoc for why the state and this interface's implementation had to move OFF this
 * Mob-targeted class specifically — a method-name collision with Bear's own
 * {@code IBearTameCompanion} once both were forced onto the shared {@code Mob.class} target). The
 * actual imprint trigger lives in {@code NaturalistAlligatorEggImprintMixin} (targets the egg
 * block, not the entity); tamed interact behaviour (sit toggle, meat-heal) lives in
 * {@code NaturalistAlligatorTameInteractMixin} (a dispatch mixin onto vanilla {@code Animal},
 * since Alligator itself never declares {@code mobInteract}); the creeper/enderman/owner target
 * veto lives in {@code NaturalistAlligatorNestTargetVetoMixin} (a dispatch mixin onto vanilla
 * {@code Mob}).
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} rather than the string-targeted {@code Alligator}:
 * {@code defineSynchedData}/{@code registerGoals}/{@code addAdditionalSaveData}/
 * {@code readAdditionalSaveData} are all genuine overrides of vanilla {@code Mob} methods, and
 * Mixin's refmap AP does not generate coverage for a vanilla-inherited method reached through a
 * third-party class reference (string OR class-literal target) in this project's configuration —
 * see {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc for the full rationale. Confirmed
 * via bytecode (javap against both the raw and officially-mapped Naturalist jars) that each of
 * Alligator's own overrides calls {@code super.xxx()} unconditionally as its very first
 * instruction, so a TAIL inject on {@code Mob} still runs after Alligator's native logic.
 *
 * <p>Not {@code extends Mob}: Mixin rejects a mixin whose Java supertype IS its own exact
 * {@code @Mixin} target ("Super class of mixin was not found in the hierarchy of target class",
 * confirmed empirically) — the declared supertype must be a proper ancestor, never the same
 * class. {@code extends LivingEntity} instead (a genuine ancestor of {@code Mob}) — no state
 * fields live here anymore, but {@code registerGoals} still needs {@code goalSelector}/
 * {@code targetSelector}, confirmed genuinely declared on {@code Mob} via
 * {@code build/createMcpToSrg/output.tsrg}, so those stay {@code @Shadow}.
 */
@Mixin(Mob.class)
public abstract class NaturalistAlligatorBridgeMixin extends LivingEntity {

    protected NaturalistAlligatorBridgeMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Shadow public GoalSelector goalSelector;
    @Shadow public GoalSelector targetSelector;

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void bb$initData(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        ((INaturalistAlligatorBridge) self).buildingbridges$defineTameData();
    }

    // ================================================================
    //  1. Goal registration
    // ================================================================

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$addTamingGoals(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        this.goalSelector.addGoal(0, SwitchedGoal.on(NaturalistAlligatorToggle::on, new AlligatorSitGoal(self)));
        this.goalSelector.addGoal(5, SwitchedGoal.on(NaturalistAlligatorToggle::on, new AlligatorReturnToNestGoal(self)));
        this.targetSelector.addGoal(0, SwitchedGoal.on(NaturalistAlligatorToggle::on, new AlligatorOwnerDefenseGoal(self)));
    }

    // ================================================================
    //  2. Persistence
    // ================================================================

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void bb$writeTameState(CompoundTag tag, CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        ((INaturalistAlligatorBridge) self).buildingbridges$writeTameNbt(tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void bb$readTameState(CompoundTag tag, CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        ((INaturalistAlligatorBridge) self).buildingbridges$readTameNbt(tag);
    }
}
