package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swaps in a closed-eye texture while the AM Rhinoceros is asleep, so a sleeping rhino
 * actually looks asleep instead of staring wide-eyed.
 *
 * <p>{@code rhinoceros_sleep.png} is AM's own {@code rhinoceros.png} with only the eye pixels
 * repainted — the open white-sclera/black-pupil eyes become soft dark closed lids, styled after
 * the thin horizontal eyes on Naturalist's rhino. It applies to adults and calves alike (both
 * share this texture path). A sleeping rhino is never angry (sleep requires no target), so we
 * don't need a sleeping variant of {@code rhinoceros_angry.png}.
 *
 * <p>{@code getTextureLocation(EntityRhinoceros)} is declared on {@code RenderRhinoceros}
 * (an override of the vanilla method), so this HEAD inject resolves in Mixin 0.8.5. Same
 * pattern as {@code AerbunnyTextureVariantMixin}.
 */
@OnlyIn(Dist.CLIENT)
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.RenderRhinoceros", remap = false)
public abstract class RenderRhinocerosSleepTextureMixin {

    private static final ResourceLocation BB$RHINO_SLEEP_TEXTURE =
            new ResourceLocation("buildingbridges", "textures/entity/rhinoceros_sleep.png");

    @Inject(
        method = "getTextureLocation(Lcom/github/alexthe666/alexsmobs/entity/EntityRhinoceros;)Lnet/minecraft/resources/ResourceLocation;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false)
    private void bb$sleepTexture(EntityRhinoceros entity, CallbackInfoReturnable<ResourceLocation> cir) {
        if (entity instanceof IRhinocerosBridge bridge && bridge.buildingbridges$isSleeping()) {
            cir.setReturnValue(BB$RHINO_SLEEP_TEXTURE);
        }
    }
}
