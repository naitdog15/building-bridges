package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.config.toggle.AerbunnyOverhaulToggle;
import com.temog.notminelegacy.noaddedsugar.config.NoAddedSugarConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives Aerbunnies an ambient idle sound. Targets Mob (which declares getAmbientSound)
 * because Aerbunny inherits the method and does not override it — injecting directly
 * into a soft-target that doesn't declare the method fails at runtime in Mixin 0.8.5.
 *
 * Same registry-key guard pattern used by AerbunnyPhysicsMixin: no compile-time
 * import of the Aerbunny class, so the mixin is safe when Aether is absent
 * (plugin blocks application; the instanceof check is never reached).
 */
@Mixin(Mob.class)
public abstract class AerbunnyAmbientSoundMixin {

    private static final ResourceLocation AERBUNNY_KEY = new ResourceLocation("aether", "aerbunny");

    @Unique
    private static volatile Class<?> buildingbridges$aerbunnyClass;

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$aerbunnyAmbient(CallbackInfoReturnable<SoundEvent> cir) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        if (!buildingbridges$isAerbunny()) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        Mob self = (Mob)(Object)this;
        cir.setReturnValue(self.isBaby()
                ? VariantSoundRegistry.AERBUNNY_BABY_AMBIENT.get()
                : VariantSoundRegistry.AERBUNNY_AMBIENT.get());
    }

    @Unique
    private boolean buildingbridges$isAerbunny() {
        Mob self = (Mob)(Object)this;
        Class<?> cached = buildingbridges$aerbunnyClass;
        if (cached != null) return cached.isInstance(self);
        if (AERBUNNY_KEY.equals(ForgeRegistries.ENTITY_TYPES.getKey(self.getType()))) {
            buildingbridges$aerbunnyClass = self.getClass();
            return true;
        }
        return false;
    }
}
