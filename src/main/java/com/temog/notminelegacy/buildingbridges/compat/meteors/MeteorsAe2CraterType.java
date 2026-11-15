package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/**
 * What fills the carved bowl of an AE2 meteor site. Same constants in the same order as Applied Energistics' own
 * CraterType (that list is append-only upstream), but defined here so no AE2 class is ever imported. Every filler is a
 * vanilla block, looked up by registry name.
 *
 * Which type a site gets is decided in ONE place, MeteorsAe2SitePlacer.chooseProfile, so a later biome-aware mode
 * only has to replace that method.
 */
public enum MeteorsAe2CraterType {
    /** No bowl at all (AE2 uses it for ocean sites). The egg is simply buried. */
    NONE(null),
    /** Plain air bowl. */
    NORMAL("minecraft:air"),
    LAVA("minecraft:lava"),
    OBSIDIAN("minecraft:obsidian"),
    WATER("minecraft:water"),
    SNOW("minecraft:snow_block"),
    ICE("minecraft:ice");

    private final String fillerId;

    MeteorsAe2CraterType(String fillerId) {
        this.fillerId = fillerId;
    }

    /** Registry name of the filler block, or null for NONE. */
    public String fillerId() {
        return fillerId;
    }

    /**
     * Default state of the filler block, or null for NONE or when the id is not registered. Water and lava come out
     * as source blocks (the default state of a liquid block is level 0).
     */
    BlockState fillerState() {
        if (fillerId == null) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(fillerId);
        if (id == null || !ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        return block == null ? null : block.defaultBlockState();
    }

    /** Case-insensitive lookup by constant name; null if unknown (so config typos never throw). */
    public static MeteorsAe2CraterType parse(String name) {
        if (name == null) {
            return null;
        }
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        for (MeteorsAe2CraterType type : values()) {
            if (type.name().toLowerCase(Locale.ROOT).equals(wanted)) {
                return type;
            }
        }
        return null;
    }
}
