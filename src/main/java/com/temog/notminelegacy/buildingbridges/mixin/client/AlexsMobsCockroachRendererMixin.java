package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBurrowState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.RenderCockroach")
public abstract class AlexsMobsCockroachRendererMixin {
    @Unique
    private static Field buildingbridges$shadowRadiusField;

    @Unique
    private static Field buildingbridges$shadowStrengthField;

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void buildingbridges$removeTinyCockroachShadow(CallbackInfo ci) {
        buildingbridges$setRendererFloat(this, "shadowRadius", 0.0F);
        buildingbridges$setRendererFloat(this, "shadowStrength", 0.0F);
    }

    // The generic MobRenderer<T, M>.scale(T, PoseStack, float) override here is specialized to
    // EntityCockroach, not the erased LivingEntity — confirmed via javap against
    // run/mods_raw/alexsmobs-*.jar (RenderCockroach declares exactly one scale() overload, taking
    // EntityCockroach directly, no synthetic LivingEntity-erased bridge). The previous descriptor
    // (LivingEntity) never matched any real method, so this inject silently never fired — masked
    // by require = 0. Fixed to the real descriptor and require dropped back to its default (1).
    @Inject(
            method = "scale(Lcom/github/alexthe666/alexsmobs/entity/EntityCockroach;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            at = @At("HEAD"),
            remap = false
    )
    private void buildingbridges$flattenBurrowingCockroach(EntityCockroach entity, PoseStack poseStack,
                                                           float partialTick, CallbackInfo ci) {
        if (entity instanceof CockroachBurrowState burrowState && burrowState.buildingbridges$isBurrowing()) {
            poseStack.scale(1.35F, 0.18F, 1.35F);
        }
    }

    @Unique
    private static void buildingbridges$setRendererFloat(Object renderer, String fieldName, float value) {
        try {
            Field field = "shadowRadius".equals(fieldName)
                    ? buildingbridges$getShadowRadiusField(renderer.getClass())
                    : buildingbridges$getShadowStrengthField(renderer.getClass());
            field.setFloat(renderer, value);
        } catch (ReflectiveOperationException ignored) {
            // Leave vanilla shadow values if renderer internals change.
        }
    }

    @Unique
    private static Field buildingbridges$getShadowRadiusField(Class<?> rendererClass) throws NoSuchFieldException {
        if (buildingbridges$shadowRadiusField == null) {
            buildingbridges$shadowRadiusField = buildingbridges$getAccessibleField(rendererClass, "shadowRadius");
        }
        return buildingbridges$shadowRadiusField;
    }

    @Unique
    private static Field buildingbridges$getShadowStrengthField(Class<?> rendererClass) throws NoSuchFieldException {
        if (buildingbridges$shadowStrengthField == null) {
            buildingbridges$shadowStrengthField = buildingbridges$getAccessibleField(rendererClass, "shadowStrength");
        }
        return buildingbridges$shadowStrengthField;
    }

    @Unique
    private static Field buildingbridges$getAccessibleField(Class<?> type, String fieldName) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }
}
