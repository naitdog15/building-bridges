package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.NestDefenseSupport;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistAlligatorBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * Vetoes Creeper/Enderman (per the user's explicit "must exclude" requirement) and a tamed
 * Alligator's own trusted owner from ever being acquired as a target — covers both the native
 * proximity nest-defense predicate (which has neither exclusion) and any other targeting path.
 *
 * <p>Dispatch mixin onto vanilla {@code Mob.setTarget} (declared directly there, confirmed via
 * the mapped source) rather than {@code Alligator} itself, which never overrides it — the
 * documented "inherited method" Mixin pitfall. A same-tick "clear after acquire" goal-based veto
 * does not work here (it races: the native goal simply reacquires the same target the very next
 * evaluation, before any combat goal runs) — intercepting at the actual assignment point is the
 * only mechanism that reliably prevents acquisition in the first place.
 */
@Mixin(Mob.class)
public abstract class NaturalistAlligatorNestTargetVetoMixin {

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void bb$vetoTarget(@Nullable LivingEntity target, CallbackInfo ci) {
        if (target == null) return;
        if (!(((Object) this) instanceof Alligator alligator)) return;
        if (!NaturalistAlligatorToggle.on()) return;

        if (NestDefenseSupport.isExcludedFromNestAggro(target)) {
            ci.cancel();
            return;
        }

        INaturalistAlligatorBridge bridge = (INaturalistAlligatorBridge) alligator;
        if (target instanceof Player player && bridge.buildingbridges$isTrustedPlayer(player)) {
            ci.cancel();
        }
    }
}
