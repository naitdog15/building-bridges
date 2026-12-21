package com.temog.notminelegacy.buildingbridges.mixin.common;

import net.minecraft.ChatFormatting;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Naturalist parity: any snail whose custom name CONTAINS "gary" (ignore case, formatting
 * stripped) counts as Gary, not only the exact name "gary". CAC's real check is
 * {@code SnailEntity.isGaryVariant()} ({@code hasCustomName && strip(name).equalsIgnoreCase("gary")}),
 * which feeds the Gary texture (SnailModel.getTextureResource), ambient/hurt sounds and the purr in
 * TameableBehaviour. A single-method override therefore covers all of them. Target is a string
 * (no CAC compile dependency); {@code isGaryVariant} is CAC's own unobfuscated method name,
 * hence remap = false. {@code @Pseudo} because CAC is not on the compile classpath (no compile dep by design). Gated on crittersandcompanions in BuildingBridgesMixinPlugin.
 *
 * <p>SAFETY: {@code require = 0} (overrides mixins.json {@code defaultRequire: 1}): if CAC changes
 * {@code isGaryVariant} the cosmetic feature is skipped instead of crashing the game on load.
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.SnailEntity", remap = false)
public abstract class CritterSnailGaryMixin {

    @Inject(method = "isGaryVariant", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$containsGary(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (!self.hasCustomName()) {
            cir.setReturnValue(false);
            return;
        }
        // Master off: leave CAC's own exact-name "gary" check alone. Mirrored, because the texture is chosen on the client.
        if (!CrittersBridgeConfig.bridgeEnabledMirrored()) return;
        String name = ChatFormatting.stripFormatting(self.getCustomName().getString());
        cir.setReturnValue(name != null && name.toLowerCase(java.util.Locale.ROOT).contains("gary"));
    }
}
