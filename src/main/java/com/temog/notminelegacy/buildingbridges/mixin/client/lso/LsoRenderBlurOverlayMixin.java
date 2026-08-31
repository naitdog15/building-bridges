package com.temog.notminelegacy.buildingbridges.mixin.client.lso;

import com.temog.notminelegacy.buildingbridges.compat.lso.client.LsoBlurGuardClientEvents;

import net.minecraft.world.entity.player.Player;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import sfiomn.legendarysurvivaloverhaul.client.render.RenderBlurOverlay;
import sfiomn.legendarysurvivaloverhaul.client.shaders.FocusShader;

/**
 * Suppresses LSO's low-hydration screen blur while an Oculus/Iris shader pack is in use — the
 * reflective PostChain hijack behind it breaks under shader packs.
 *
 * <p>Skipping activation is not enough. The blur works by having {@code FocusShader} call
 * {@code GameRenderer#loadEffect}, taking ownership of the game's single post-processing chain; a
 * chain loaded before the shader pack was switched on stays live and keeps blurring the screen. So
 * an already-active {@code FocusShader} is explicitly shut down and the shadowed field cleared,
 * which is also what makes the guard survive the shader pack being toggled mid-session.
 *
 * <p>The intensity ramp in {@code updateBlurIntensity} is deliberately left running: it is pure
 * state that the (cancelled) render reads, so the blur resumes at the correct strength the moment
 * shaders are turned off. The only thing taken out of it is the one-shot "Vision is getting blurry"
 * chat message — redirecting the {@code hasShownBlurWarning} read (not its write) means the whole
 * message branch is skipped while suppressed, so the one-shot is still unspent and the player is
 * told once, later, when the blur can actually be seen.
 *
 * <p>LSO's frost/heat texture overlays are ordinary {@code IGuiOverlay} draws with no PostChain
 * involvement and are not touched here.
 *
 * <p>{@code remap = false} — LSO's own methods and fields keep their source names in the shipped
 * jar. {@code render} and {@code updateBlurIntensity} are both static and declared on
 * {@link RenderBlurOverlay} itself, as are both shadowed fields.
 *
 * <p>{@link RenderBlurOverlay} is {@code @OnlyIn(Dist.CLIENT)}, so this mixin is declared in
 * buildingbridges.mixins.json's {@code "client"} array — listing it under {@code "mixins"} would
 * crash a dedicated server. Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6 AND
 * ({@code oculus} OR {@code iris}).
 */
@Mixin(value = RenderBlurOverlay.class, remap = false)
public abstract class LsoRenderBlurOverlayMixin {

    @Shadow
    private static FocusShader focusShader;

    @Shadow
    private static boolean hasShownBlurWarning;

    @Inject(
            method = "render(Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 1)
    private static void buildingbridges$suppressBlurUnderShaderPack(Player player, CallbackInfo ci) {
        if (!LsoBlurGuardClientEvents.isBlurSuppressed()) {
            return;
        }
        if (focusShader != null) {
            focusShader.stopRender();
            focusShader = null;
        }
        ci.cancel();
    }

    @Redirect(
            method = "updateBlurIntensity(Lnet/minecraft/world/entity/player/Player;)V",
            at = @At(
                    value = "FIELD",
                    target = "Lsfiomn/legendarysurvivaloverhaul/client/render/RenderBlurOverlay;hasShownBlurWarning:Z",
                    opcode = Opcodes.GETSTATIC),
            remap = false,
            require = 1)
    private static boolean buildingbridges$holdBlurWarningUnderShaderPack() {
        return hasShownBlurWarning || LsoBlurGuardClientEvents.isBlurSuppressed();
    }
}
