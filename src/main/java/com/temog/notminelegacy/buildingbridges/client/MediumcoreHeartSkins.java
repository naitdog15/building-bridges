package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartIconConfig;

import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

/**
 * Swaps a heart sheet for its Mediumcore-faced copy at the draw site of whichever mod is drawing, so every mod keeps its own
 * layout, blink and shake. Active only when Mediumcore is loaded, its local mode is on and its heart texture option is on.
 */
public final class MediumcoreHeartSkins {

    private MediumcoreHeartSkins() {}

    /** Set when a whole health bar (vanilla or Mantle) was drawn faced, so Mediumcore must not paint its red hearts over it. */
    private static boolean barSkinned;

    public static ResourceLocation swap(ResourceLocation original) {
        String id = original.toString();
        ForgeConfigSpec.BooleanValue toggle;
        String file;
        switch (id) {
            case "minecraft:textures/gui/icons.png" -> { toggle = MediumcoreHeartIconConfig.VANILLA; file = "icons"; }
            case "mantle:textures/gui/extra_hearts.png" -> { toggle = MediumcoreHeartIconConfig.MANTLE; file = "extra_hearts"; }
            case "mixedblessings:textures/gui/bleeding_hearts.png" -> { toggle = MediumcoreHeartIconConfig.BLEEDING; file = "bleeding_hearts"; }
            case "aether:textures/gui/life_shard_hearts.png" -> { toggle = MediumcoreHeartIconConfig.LIFESHARD; file = "life_shard_hearts"; }
            case "legendarysurvivaloverhaul:textures/gui/overlay.png" -> { toggle = MediumcoreHeartIconConfig.BROKEN; file = hardcore() ? "lso_overlay_hardcore" : "lso_overlay"; }
            default -> {
                if (!id.startsWith("thedunes:textures/gui/desiccated_")) return original;
                toggle = MediumcoreHeartIconConfig.DESICCATED;
                file = original.getPath().substring("textures/gui/".length(), original.getPath().length() - 4);
            }
        }
        if (!MediumcoreHeartIconConfig.on(toggle) || !active()) return original;
        ResourceLocation skinned = new ResourceLocation(BuildingBridges.MODID, "textures/gui/mediumcore/" + file + ".png");
        if (Minecraft.getInstance().getResourceManager().getResource(skinned).isEmpty()) return original;
        return skinned;
    }

    /** For the two whole-health-bar draw sites only (vanilla and Mantle): swaps, and tells Mediumcore's own overlay to stand down. */
    public static ResourceLocation swapBar(ResourceLocation original) {
        ResourceLocation result = swap(original);
        if (result != original) barSkinned = true;
        return result;
    }

    /** True once per skinned bar; read by the mixin on Mediumcore's own overlay draw. */
    public static boolean consumeBarSkinned() {
        boolean value = barSkinned;
        barSkinned = false;
        return value;
    }

    private static boolean hardcore() {
        return Minecraft.getInstance().level != null && Minecraft.getInstance().level.getLevelData().isHardcore();
    }

    private static boolean looked;
    private static Field proxy;
    private static Field mode;
    private static ForgeConfigSpec.BooleanValue heartTexture;

    /** Mediumcore's local mode flag and its mediumcore_heart_texture option, read by reflection (no compile dependency). */
    public static boolean active() {
        if (!ModList.get().isLoaded("mediumcore")) return false;
        try {
            if (!looked) {
                looked = true;
                Class<?> main = Class.forName("com.github.alexmodguy.mediumcore.Mediumcore");
                proxy = main.getField("PROXY");
                mode = Class.forName("com.github.alexmodguy.mediumcore.client.ClientProxy").getDeclaredField("mediumcoreMode");
                mode.setAccessible(true);
                Object config = main.getField("CONFIG").get(null);
                heartTexture = (ForgeConfigSpec.BooleanValue) config.getClass().getField("mediumcoreHeartTexture").get(config);
            }
            return heartTexture != null && heartTexture.get() && mode.getBoolean(proxy.get(null));
        } catch (Throwable t) {
            return false;
        }
    }
}
