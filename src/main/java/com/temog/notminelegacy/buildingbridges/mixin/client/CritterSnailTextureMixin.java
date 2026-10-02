package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.ClientCritterColours;
import com.temog.notminelegacy.buildingbridges.client.texture.CritterSnailTextureFactory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;

/**
 * Renders a dyed CAC snail with a runtime-generated recoloured texture (see
 * {@link CritterSnailTextureFactory}).
 *
 * <p>Server authoritative, clients render what they receive: no colour config is read here; a
 * colour is rendered whenever the server synced one.
 *
 * <p>Hook: {@code SnailModel.getTextureResource(GeoAnimatable)}, the GeckoLib entry point (a javac
 * bridge in SnailModel that just checkcasts and calls the typed
 * {@code getTextureResource(SnailEntity)}). The typed overload cannot be named in a handler
 * signature without a compile dependency on CAC, whereas GeoAnimatable is on the compile classpath;
 * injecting at RETURN of the bridge sees exactly the typed method's result (Gary and baby/adult
 * variant already chosen by CAC). Never throws; any problem leaves CAC's result untouched.
 * Gated on crittersandcompanions AND naturalist in BuildingBridgesMixinPlugin.
 *
 * <p>SAFETY: {@code require = 0} (overrides mixins.json {@code defaultRequire: 1}). This targets CAC
 * internals that cannot be tested without running the game; a descriptor mismatch must silently
 * disable the cosmetic feature, never crash the game on load.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.SnailModel", remap = false)
public abstract class CritterSnailTextureMixin {

    @Inject(method = "getTextureResource(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void bb$dyedSnailTexture(GeoAnimatable animatable, CallbackInfoReturnable<ResourceLocation> cir) {
        try {
            if (!(animatable instanceof Entity entity)) return;
            int colour = ClientCritterColours.getSnail(entity.getId());
            if (colour < 0 || colour > 15) return;
            ResourceLocation current = cir.getReturnValue();
            if (current == null) return;
            String path = current.getPath();
            if (path.endsWith("_gary.png")) return;
            boolean baby = entity instanceof AgeableMob mob && mob.isBaby();
            int variant = 1;
            if (!baby) {
                variant = parseAdultVariant(path);
                if (variant < 0) return;
            }
            ResourceLocation made = CritterSnailTextureFactory.get(colour, variant, baby);
            if (made != null) cir.setReturnValue(made);
        } catch (Throwable ignored) {
            // keep CAC's texture
        }
    }

    /** "textures/entity/snail_2.png" -> 2; anything else -> -1. */
    private static int parseAdultVariant(String path) {
        int slash = path.lastIndexOf('/');
        String file = slash >= 0 ? path.substring(slash + 1) : path;
        if (file.length() == 11 && file.startsWith("snail_") && file.endsWith(".png")) {
            char c = file.charAt(6);
            if (c >= '1' && c <= '3') return c - '0';
        }
        return -1;
    }
}
