package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorCombat;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorSwimAnim;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Two small Crocodile-parity grafts for Naturalist's Alligator, both on methods declared on
 * {@code LivingEntity} (not on {@code Alligator} itself, so — per this project's documented Mixin
 * pitfall on inherited-but-undeclared methods — this targets {@code LivingEntity} generically,
 * gated by an {@code instanceof Alligator} check, matching {@code AlligatorGrabAttackMixin}'s
 * dispatch style):
 *
 * <ul>
 *   <li>{@code isImmobile()} — freezes a stunned Alligator (shield-block reprisal, see
 *       {@code AlligatorGrabAttackMixin}), matching {@code EntityCrocodile.isImmobile()}.</li>
 *   <li>{@code hurt()} — reduces incoming damage to {@code (amount+1)/3} for tamed Alligators hit
 *       by anything other than a player or arrow (matches {@code EntityCrocodile.hurt()} exactly),
 *       unconditionally cancels an in-progress bask on any hit (matches Crocodile's own
 *       {@code hurt()} forcing {@code setOrderedToSit(false)} regardless of source), and cancels
 *       an in-progress post-grip flee if the hit came specifically from whoever it's fleeing —
 *       "forgets the flight and reroutes to attack" per explicit user request, rather than running
 *       out the flee timer while being actively fought back against. All three live in one
 *       {@code @ModifyVariable} on the {@code amount} parameter rather than separate
 *       {@code @Inject}s, since all need to run before the rest of vanilla's {@code hurt()} body.</li>
 * </ul>
 */
@Mixin(LivingEntity.class)
public abstract class AlligatorLivingEntityMixin {

    @Inject(method = "isImmobile", at = @At("RETURN"), cancellable = true)
    private void bb$stunImmobile(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        if (!(((Object) this) instanceof Alligator alligator)) return;
        if (!NaturalistAlligatorToggle.on()) return;
        if (((IAlligatorCombat) alligator).buildingbridges$getStunTicks() > 0) {
            cir.setReturnValue(true);
        }
    }

    @ModifyVariable(method = "hurt", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float bb$onHurt(float amount, DamageSource source) {
        if (!(((Object) this) instanceof Alligator alligator)) return amount;
        if (!NaturalistAlligatorToggle.on()) return amount;

        IAlligatorSwimAnim anim = (IAlligatorSwimAnim) alligator;
        if (anim.buildingbridges$isBasking()) {
            anim.buildingbridges$setBasking(false);
        }

        Entity attacker = source.getEntity();
        IAlligatorCombat combat = (IAlligatorCombat) alligator;
        if (attacker != null && attacker == combat.buildingbridges$getFleeTarget()) {
            combat.buildingbridges$cancelFlee();
        }

        if (attacker != null
                && ((INaturalistAlligatorBridge) alligator).buildingbridges$isTame()
                && !(attacker instanceof Player)
                && !(attacker instanceof AbstractArrow)) {
            return (amount + 1.0F) / 3.0F;
        }
        return amount;
    }
}
