package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swaps in a closed-eye texture while the AM Elephant is asleep, so a dozing elephant actually
 * looks asleep instead of staring wide-eyed.
 *
 * <p>Same full-texture-swap technique as {@code RenderRhinocerosSleepTextureMixin} — replaces
 * the earlier {@code ElephantSleepEyeOverlayLayer} translucent-decal approach, which redrew the
 * same posed geometry with a mostly-transparent overlay. That technique is fragile under
 * shaderpacks (Iris/OptiFine can handle custom translucent {@code RenderType}s very differently
 * from vanilla) and, even without one, a 3-texel decal was too subtle to read at normal view
 * distance. A plain {@code getTextureLocation()} swap uses the exact same code path as every
 * other texture choice this renderer already makes, so it's immune to both problems.
 *
 * <p>{@code elephant_sleep.png} / {@code elephant_tusks_sleep.png} are AM's own
 * {@code elephant.png} / {@code elephant_tusks.png} with only the eye pixels repainted (see
 * {@code tools/generate_elephant_sleep_textures.py}) — both base skins share byte-identical eye
 * pixel positions, so each gets its own sleep variant, mirrored the same way
 * {@code RenderElephant.getTextureLocation} itself picks between them.
 *
 * <p>{@code getTextureLocation(EntityElephant)} is declared on {@code RenderElephant} (an
 * override of the vanilla method), so this HEAD inject resolves in Mixin 0.8.5. Same pattern as
 * {@code RenderRhinocerosSleepTextureMixin}.
 */
@OnlyIn(Dist.CLIENT)
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.RenderElephant", remap = false)
public abstract class RenderElephantSleepTextureMixin {

    private static final ResourceLocation BB$ELEPHANT_SLEEP_TEXTURE =
            new ResourceLocation("buildingbridges", "textures/entity/elephant/elephant_sleep.png");
    private static final ResourceLocation BB$ELEPHANT_TUSKS_SLEEP_TEXTURE =
            new ResourceLocation("buildingbridges", "textures/entity/elephant/elephant_tusks_sleep.png");

    @Inject(
        method = "getTextureLocation(Lcom/github/alexthe666/alexsmobs/entity/EntityElephant;)Lnet/minecraft/resources/ResourceLocation;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false)
    private void bb$sleepTexture(EntityElephant entity, CallbackInfoReturnable<ResourceLocation> cir) {
        if (entity instanceof IElephantBridge bridge && bridge.buildingbridges$isSleeping()) {
            cir.setReturnValue(entity.isTusked() && !entity.isBaby()
                    ? BB$ELEPHANT_TUSKS_SLEEP_TEXTURE
                    : BB$ELEPHANT_SLEEP_TEXTURE);
        }
    }
}
