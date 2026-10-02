package com.temog.notminelegacy.buildingbridges.ecosystem;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Vanilla-only helpers for treating Critters and Companions mobs as prey (no CAC compile dependency). */
public final class CritterPrey {

    private static final ResourceLocation SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    private static Boolean cacLoaded;

    private CritterPrey() {}

    public static boolean isCritterSnail(LivingEntity e) {
        return SNAIL.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
    }

    public static boolean cacLoaded() {
        if (cacLoaded == null) {
            cacLoaded = ModList.get().isLoaded("crittersandcompanions");
        }
        return cacLoaded;
    }
}
