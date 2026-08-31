package com.temog.notminelegacy.buildingbridges.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.world.entity.Entity;

/**
 * Identifies the two "crocodilian grip" species this project bridges (Naturalist's Alligator,
 * Alex's Mobs' Crocodile) so a single shared check can span both without either species' own
 * mixin needing to import the other's class. Both classes are always present at compile time
 * (both mods live in {@code run/mods_raw}) — runtime safety comes from gating the mixins that
 * call this on the relevant modId(s), not from anything in this helper.
 */
public final class CrocodilianGripSupport {

    public static boolean isCrocodilian(Entity entity) {
        return entity instanceof Alligator || entity instanceof EntityCrocodile;
    }

    private CrocodilianGripSupport() {}
}
