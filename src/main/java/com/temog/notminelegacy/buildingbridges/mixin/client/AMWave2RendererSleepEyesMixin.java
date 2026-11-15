package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepEyesLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 2: adds the closed-eyes layer ({@link AmSleepEyesLayer}) at constructor TAIL of the AM renderers of the gorilla,
 * capuchin monkey, kangaroo, sugar glider, skunk, maned wolf and seal, after AM's own layers, so the lids are drawn
 * last. Identical code to the B2 {@code AMRaccoonRendererSleepEyesMixin}, so one mixin with several string targets;
 * each renderer has a single constructor {@code (EntityRendererProvider$Context)} (javap alexsmobs-1.22.9).
 *
 * <p>The overlay follows the base texture the renderer picked this frame ({@code AmSleepEyesLayer.overlayName}), e.g.
 * {@code gorilla_silverback.png} -&gt; {@code gorilla_silverback_eyes_closed.png}, {@code capuchin_monkey_2.png} -&gt;
 * {@code capuchin_monkey_2_eyes_closed.png}, {@code seal/seal_brown_0.png} -&gt; {@code seal_seal_brown_0_eyes_closed.png}.
 * A base without a file (gorilla_funky, the baby seal skin) keeps open eyes. The warped toad is not listed: its closed
 * eyes are AM's own blink textures ({@code AMWarpedToadBlinkSleepMixin}).
 *
 * <p>Wave 3a adds the bison ({@code bison} / {@code bison_sheared}: the overlay follows the sheared base; the snowy coat is
 * a layer drawn before the lids), gazelle, tusklin (saddle and hoof gear layers re-render the posed model and stay),
 * anteater ({@code anteater} / {@code anteater_peter}), gelada monkey (plain, leader, and the unreachable-asleep angry
 * bases) and platypus ({@code platypus} / {@code platypus_perry}; the fedora layer follows the posed head) renderers.
 *
 * <p>Wave 3b/3c adds the komodo dragon, emu (plain, blonde, blue), shoebill, anaconda (only the head renderer: the
 * body segments use {@code RenderAnacondaPart}, which gets no lids; plain, yellow and the shedding bases), crocodile,
 * caiman and orca (four regional bases) renderers. The orca has no pose; the lids are its only sleep look.
 *
 * <p>{@code @Pseudo}, string targets, {@code remap = false}, {@code require = 0}; gated on alexsmobs in
 * {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = {
        "com.github.alexthe666.alexsmobs.client.render.RenderGorilla",
        "com.github.alexthe666.alexsmobs.client.render.RenderCapuchinMonkey",
        "com.github.alexthe666.alexsmobs.client.render.RenderKangaroo",
        "com.github.alexthe666.alexsmobs.client.render.RenderSugarGlider",
        "com.github.alexthe666.alexsmobs.client.render.RenderSkunk",
        "com.github.alexthe666.alexsmobs.client.render.RenderManedWolf",
        "com.github.alexthe666.alexsmobs.client.render.RenderSeal",
        // wave 3a (same single (EntityRendererProvider$Context) constructor, javap alexsmobs-1.22.9)
        "com.github.alexthe666.alexsmobs.client.render.RenderBison",
        "com.github.alexthe666.alexsmobs.client.render.RenderGazelle",
        "com.github.alexthe666.alexsmobs.client.render.RenderTusklin",
        "com.github.alexthe666.alexsmobs.client.render.RenderAnteater",
        "com.github.alexthe666.alexsmobs.client.render.RenderGeladaMonkey",
        "com.github.alexthe666.alexsmobs.client.render.RenderPlatypus",
        // wave 3b/3c (same single (EntityRendererProvider$Context) constructor, javap alexsmobs-1.22.9)
        "com.github.alexthe666.alexsmobs.client.render.RenderKomodoDragon",
        "com.github.alexthe666.alexsmobs.client.render.RenderEmu",
        "com.github.alexthe666.alexsmobs.client.render.RenderShoebill",
        "com.github.alexthe666.alexsmobs.client.render.RenderAnaconda",
        "com.github.alexthe666.alexsmobs.client.render.RenderCrocodile",
        "com.github.alexthe666.alexsmobs.client.render.RenderCaiman",
        "com.github.alexthe666.alexsmobs.client.render.RenderOrca"
}, remap = false)
public abstract class AMWave2RendererSleepEyesMixin {

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$addSleepEyes(EntityRendererProvider.Context context, CallbackInfo ci) {
        try {
            AmSleepEyesLayer.attach((LivingEntityRenderer<?, ?>) (Object) this);
        } catch (Throwable t) {
            // cosmetic: never break renderer construction
        }
    }
}
