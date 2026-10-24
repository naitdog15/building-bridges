package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.starfish_studios.naturalist.common.entity.Snake;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Renders baby Naturalist snakes at half scale. Upstream never breeds snakes, so
 * {@code SnakeRenderer} lacks the {@code isBaby() -> poseStack.scale(0.5)} block every
 * other Naturalist renderer carries; the FX-07f breeding graft
 * ({@code NaturalistSnakeCockroachPredationMixin}) makes babies real, and without this
 * they'd render full-size on a half-size hitbox.
 *
 * <p>{@code SnakeRenderer} doesn't declare {@code render(...)} itself (it inherits it),
 * so injecting there fails at runtime — target the GeckoLib base generically instead,
 * gated by an instanceof check up front, exactly like {@code AerbunnyModelSwapMixin}
 * does with {@code LivingEntityRenderer}. The scale leaks nowhere:
 * {@code EntityRenderDispatcher} pushes/pops the pose around the whole renderer call
 * (same containment Naturalist's own renderers rely on when they scale before
 * {@code super.render}).
 *
 * <p>{@code method = "m_7392_"} (render's real SRG name): unlike the AlexsMobs/Naturalist entity
 * classes elsewhere in this bug class, GeckoLib's own {@code GeoEntityRenderer} is compiled
 * against SRG-named vanilla parent classes even in the "deobfuscated" dev jar (confirmed via
 * javap against run/mods_raw/geckolib-forge-*.jar — {@code EntityRenderer.render}'s override
 * here is literally named {@code m_7392_}, not {@code render}), so the literal readable name
 * fails to bind with {@code remap = false}. See {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for the general background.
 *
 * <p>Gated on {@code naturalist} in {@code BuildingBridgesMixinPlugin}; GeckoLib is a
 * hard dependency of Naturalist, so the target class is guaranteed present.
 */
@Mixin(value = GeoEntityRenderer.class, remap = false)
public abstract class NaturalistSnakeBabyScaleMixin {

    @Inject(method = {"render", "m_7392_"}, remap = false, at = @At("HEAD"))
    private void buildingbridges$scaleBabySnake(Entity entity, float entityYaw, float partialTick,
                                                PoseStack poseStack, MultiBufferSource bufferSource,
                                                int packedLight, CallbackInfo ci) {
        if (entity instanceof Snake snake && snake.isBaby()) {
            poseStack.scale(0.5F, 0.5F, 0.5F);
        }
    }
}
