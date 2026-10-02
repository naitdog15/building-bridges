package com.temog.notminelegacy.buildingbridges.client.texture;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Client-only runtime generator of recoloured CAC dragonfly textures (0=blue, 1=green, 2=red).
 * Reads CAC's own texture through the ResourceManager; nothing derived is shipped. Render thread only.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CritterDragonflyTextureFactory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation ORIGINAL =
            new ResourceLocation("crittersandcompanions", "textures/entity/dragonfly.png");
    private static final ResourceLocation PALETTE =
            new ResourceLocation(BuildingBridges.MODID, "critters/dragonfly_palette.json");
    private static final String[] NAMES = {"blue", "green", "red"};

    private static final Map<Integer, ResourceLocation> CACHE = new HashMap<>();
    private static final Map<Integer, ResourceLocation> GENERATED = new HashMap<>();

    private CritterDragonflyTextureFactory() {}

    /** Returns the generated texture, or CAC's original path if anything fails. Never throws. */
    public static synchronized ResourceLocation get(int variant0to2) {
        try {
            if (variant0to2 < 0 || variant0to2 >= NAMES.length || !RenderSystem.isOnRenderThread()) return ORIGINAL;
            ResourceLocation cached = CACHE.get(variant0to2);
            if (cached != null) return cached;
            ResourceLocation result = ORIGINAL;
            try {
                ResourceLocation generated = generate(variant0to2);
                if (generated != null) {
                    GENERATED.put(variant0to2, generated); // generate() has registered it successfully
                    result = generated;
                }
            } catch (Throwable t) {
                LOGGER.warn("[BuildingBridges] Dragonfly texture generation failed for variant {}; using original",
                        variant0to2, t);
            }
            CACHE.put(variant0to2, result);
            return result;
        } catch (Throwable t) {
            return ORIGINAL;
        }
    }

    private static ResourceLocation generate(int variant) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager rm = mc.getResourceManager();
        DragonflyPaletteTransfer.Palette palette;
        try (InputStream in = rm.getResourceOrThrow(PALETTE).open();
                InputStreamReader rd = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            palette = DragonflyPaletteTransfer.parse(JsonParser.parseReader(rd).getAsJsonObject());
        }
        int[][] ramp = palette.ramp(NAMES[variant]);
        if (ramp == null) return null;
        NativeImage src;
        try (InputStream in = rm.getResourceOrThrow(ORIGINAL).open()) {
            src = NativeImage.read(in);
        }
        NativeImage dst = null;
        try {
            int w = src.getWidth(), h = src.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int abgr = src.getPixelRGBA(x, y); // NativeImage 1.20.1: 0xAABBGGRR
                    argb[y * w + x] = (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >> 16) & 0xFF);
                }
            }
            int[] out = DragonflyPaletteTransfer.transfer(argb, w, h, palette, ramp);
            dst = new NativeImage(NativeImage.Format.RGBA, w, h, false);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = out[y * w + x];
                    dst.setPixelRGBA(x, y, (p & 0xFF00FF00) | ((p & 0xFF) << 16) | ((p >> 16) & 0xFF));
                }
            }
        } catch (Throwable t) {
            if (dst != null) dst.close();
            throw t;
        } finally {
            src.close();
        }
        ResourceLocation loc =
                new ResourceLocation(BuildingBridges.MODID, "dynamic/cac_dragonfly/" + NAMES[variant]);
        DynamicTexture tex;
        try {
            tex = new DynamicTexture(dst); // on success DynamicTexture owns dst
        } catch (Throwable t) {
            dst.close();
            throw t;
        }
        try {
            mc.getTextureManager().register(loc, tex);
        } catch (Throwable t) {
            tex.close(); // also closes dst
            throw t;
        }
        return loc;
    }

    private static synchronized void clear() {
        try {
            Minecraft mc = Minecraft.getInstance();
            for (ResourceLocation loc : GENERATED.values()) {
                try {
                    mc.getTextureManager().release(loc);
                } catch (Throwable ignored) {
                    // best effort
                }
            }
        } catch (Throwable ignored) {
            // best effort
        }
        GENERATED.clear();
        CACHE.clear();
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> clear());
    }
}
