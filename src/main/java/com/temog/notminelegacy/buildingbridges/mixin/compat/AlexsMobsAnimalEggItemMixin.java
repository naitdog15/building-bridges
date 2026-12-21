package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * {@code method = "m_7203_"} (use's real SRG name), {@code remap = false}: ItemAnimalEgg's
 * compiled {@code use} override (inherited from vanilla {@code Item}) ships under this SRG name
 * even in the "deobfuscated" dev jar (confirmed via javap against
 * run/mods_raw/alexsmobs-*.jar) — the literal readable name "use" does not exist in the
 * compiled class, and {@code remap = true} does not fix this either (Mixin's own refmap has no
 * entry for a third-party class it never compiled against with obfuscation awareness — confirmed
 * by this exact mixin crashing with remap=true before this fix). See
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc for the general background on this bug
 * class — it is not Naturalist-specific or entity-specific, it applies equally here to a
 * completely different mod's (AlexsMobs) Item subclass.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.item.ItemAnimalEgg")
public abstract class AlexsMobsAnimalEggItemMixin {
    @Inject(method = {"use", "m_7203_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void buildingbridges$throwCockroachOothecaItemEntity(Level level, Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!CockroachConfig.bridgeEnabled()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!CockroachOothecaHelper.isAlexsMobsOotheca(stack)) {
            return;
        }

        player.gameEvent(GameEvent.ITEM_INTERACT_START);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EGG_THROW,
                SoundSource.PLAYERS, 0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));

        if (!level.isClientSide) {
            ItemStack thrownStack = stack.copyWithCount(1);
            ItemEntity item = new ItemEntity(level, player.getX(), player.getEyeY() - 0.1D, player.getZ(), thrownStack);
            Vec3 look = player.getLookAngle();
            item.setDeltaMovement(look.x * 0.7D, look.y * 0.7D + 0.1D, look.z * 0.7D);
            item.setPickUpDelay(20);
            level.addFreshEntity(item);
        }

        player.awardStat(Stats.ITEM_USED.get((Item) (Object) this));
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }

        cir.setReturnValue(InteractionResultHolder.sidedSuccess(stack, level.isClientSide()));
    }
}
