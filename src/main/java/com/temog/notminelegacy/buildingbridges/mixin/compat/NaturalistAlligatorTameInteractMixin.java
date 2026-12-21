package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.starfish_studios.naturalist.core.registry.NaturalistTags;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tamed-Alligator interact behaviour (sit toggle, meat-heal) — a direct mirror of AM Crocodile's
 * own {@code mobInteract} (empty-hand toggles sit/stand, food heals 10 HP), per the user's
 * request that tamed Alligators behave like tamed AM Crocodiles as much as possible.
 *
 * <p>Dispatch mixin onto vanilla {@code Animal} (confirmed: {@code Animal.mobInteract} is
 * declared directly there, lines 127+ of the mapped source) rather than {@code Alligator}
 * itself, which never overrides it — injecting into an inherited-but-undeclared method fails at
 * runtime per this project's documented Mixin pitfall.
 */
@Mixin(Animal.class)
public abstract class NaturalistAlligatorTameInteractMixin {

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
    private void bb$tameInteract(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (!(((Object) this) instanceof Alligator alligator)) return;
        if (!NaturalistAlligatorToggle.on()) return;
        INaturalistAlligatorBridge bridge = (INaturalistAlligatorBridge) alligator;
        if (!bridge.buildingbridges$isTame()) return;
        if (!bridge.buildingbridges$isTrustedPlayer(player)) return;

        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) {
            bridge.buildingbridges$setOrderedToSit(!bridge.buildingbridges$isOrderedToSit());
            cir.setReturnValue(InteractionResult.sidedSuccess(alligator.level().isClientSide()));
            return;
        }

        if (held.is(NaturalistTags.ItemTags.ALLIGATOR_FOOD_ITEMS) && alligator.getHealth() < alligator.getMaxHealth()) {
            alligator.heal(10.0F);
            if (!player.getAbilities().instabuild) held.shrink(1);
            alligator.playSound(SoundEvents.GENERIC_EAT, 1.0F, 1.0F);
            cir.setReturnValue(InteractionResult.sidedSuccess(alligator.level().isClientSide()));
        }
    }
}
