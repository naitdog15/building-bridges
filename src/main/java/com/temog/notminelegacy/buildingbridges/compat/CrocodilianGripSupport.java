package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * Identifies the two "crocodilian grip" species this project bridges (Naturalist's Alligator,
 * Alex's Mobs' Crocodile) so a single shared check can span both without either species' own
 * mixin needing to import the other's class. Registry identifiers keep this shared helper safe
 * when either optional mod is absent; directly referencing either implementation class here would
 * make every unrelated {@code Entity.startRiding} call resolve both optional classes.
 */
public final class CrocodilianGripSupport {

    private static final ResourceLocation NATURALIST_ALLIGATOR =
            new ResourceLocation("naturalist", "alligator");
    private static final ResourceLocation ALEXSMOBS_CROCODILE =
            new ResourceLocation("alexsmobs", "crocodile");

    public static boolean isCrocodilian(Entity entity) {
        if (entity == null) return false;
        ResourceLocation entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return NATURALIST_ALLIGATOR.equals(entityTypeId) || ALEXSMOBS_CROCODILE.equals(entityTypeId);
    }

    private CrocodilianGripSupport() {}
}
