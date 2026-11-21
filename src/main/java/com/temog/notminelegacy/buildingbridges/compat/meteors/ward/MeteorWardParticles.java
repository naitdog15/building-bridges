package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Picks the particle id Remnant Stars trails toward the tribute chest. Oh No, More Meteors! variants use their own
 * trail particle, the Sky Stone variant uses BB's spark, everything else a vanilla particle. All ids are
 * SimpleParticleTypes (no option data), checked against the registry so a missing mod falls back to vanilla.
 */
final class MeteorWardParticles {
    static final String FALLBACK = "minecraft:flame";

    private MeteorWardParticles() {}

    /** Id for the variant claim ("" or foreign = plain). Never null. */
    static String pick(String claim) {
        String id = switch (claim == null ? "" : claim) {
            case "ohnomoremeteors:cindrite" -> MeteorWardGate.onmm() ? "ohnomoremeteors:cindrite_ember" : null;
            case "ohnomoremeteors:rimerite" -> MeteorWardGate.onmm() ? "ohnomoremeteors:rimerite_shard" : null;
            case "ohnomoremeteors:veyrite" -> MeteorWardGate.onmm() ? "ohnomoremeteors:veyrite_spark" : null;
            case MeteorsAe2Marker.CLAIM_VALUE -> "buildingbridges:sky_stone_spark";
            default -> null;
        };
        if (id != null && registered(id)) {
            return id;
        }
        return FALLBACK;
    }

    private static boolean registered(String id) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            return rl != null && ForgeRegistries.PARTICLE_TYPES.containsKey(rl);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
