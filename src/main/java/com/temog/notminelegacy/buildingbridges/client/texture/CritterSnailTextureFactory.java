package com.temog.notminelegacy.buildingbridges.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client-only runtime generator of dyed Critters and Companions snail textures. Reads CAC's own
 * texture and Naturalist's palette from the installed mods at first use; ships no art. Client thread only.
 */
public final class CritterSnailTextureFactory {
    private static final Logger LOGGER = LoggerFactory.getLogger("BB/SnailTex");
    private static final String[] COLOURS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
            "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final ResourceLocation ADULT_GEO = new ResourceLocation("crittersandcompanions", "geo/entity/snail.geo.json");
    private static final ResourceLocation BABY_GEO = new ResourceLocation("crittersandcompanions", "geo/entity/baby_snail.geo.json");
    private static final ResourceLocation NAT_GEO = new ResourceLocation("naturalist", "geo/entity/snail.geo.json");

    /** key -> generated location, or the original path (negative cache) on failure. */
    private static final Map<Integer, ResourceLocation> CACHE = new HashMap<>();
    private static final List<ResourceLocation> GENERATED = new ArrayList<>();
    private static final Map<Integer, int[]> RAMPS = new HashMap<>();
    private static boolean[] natMask;
    private static boolean[] adultMask;
    private static boolean[] babyMask;

    private CritterSnailTextureFactory() {}

    public static ResourceLocation original(int cacVariant1to3, boolean baby) {
        int v = Math.max(1, Math.min(3, cacVariant1to3));
        return new ResourceLocation("crittersandcompanions",
                baby ? "textures/entity/baby_snail.png" : "textures/entity/snail_" + v + ".png");
    }

    /** Never throws; returns CAC's original texture path on any failure. */
    public static ResourceLocation get(int colour0to15, int cacVariant1to3, boolean baby) {
        ResourceLocation orig = original(cacVariant1to3, baby);
        try {
            if (colour0to15 < 0 || colour0to15 > 15 || !RenderSystem.isOnRenderThread()) return orig;
            int v = Math.max(1, Math.min(3, cacVariant1to3));
            int key = (colour0to15 << 8) | (baby ? 0x80 : v);
            ResourceLocation hit = CACHE.get(key);
            if (hit != null) return hit;
            ResourceLocation made = null;
            try {
                made = generate(colour0to15, v, baby);
            } catch (Throwable t) {
                LOGGER.warn("snail recolour failed (colour {}, variant {}, baby {}); using CAC texture: {}",
                        colour0to15, v, baby, t.toString());
            }
            ResourceLocation result = made != null ? made : orig;
            CACHE.put(key, result);
            return result;
        } catch (Throwable t) {
            return orig;
        }
    }

    private static ResourceLocation generate(int colour, int variant, boolean baby) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager rm = mc.getResourceManager();
        if (natMask == null) {
            boolean[] n = PaletteTransfer.shellMask(readText(rm, NAT_GEO), Set.of("shell"), 64, 64);
            boolean[] a = PaletteTransfer.shellMask(readText(rm, ADULT_GEO), Set.of("body_2"), 64, 64);
            boolean[] b = PaletteTransfer.shellMask(readText(rm, BABY_GEO), Set.of("body_2"), 32, 32);
            natMask = n;
            adultMask = a;
            babyMask = b;
        }
        int[] ramp = RAMPS.get(colour);
        if (ramp == null) {
            ResourceLocation natTex = new ResourceLocation("naturalist", "textures/entity/snail/" + COLOURS[colour] + ".png");
            ramp = PaletteTransfer.extractRamp(readArgb(rm, natTex, 64, 64), natMask);
            if (ramp.length == 0) throw new IllegalStateException("empty ramp");
            RAMPS.put(colour, ramp);
        }
        int size = baby ? 32 : 64;
        int[] src = readArgb(rm, original(variant, baby), size, size);
        int[] out = PaletteTransfer.transfer(src, baby ? babyMask : adultMask, ramp);
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int p = out[y * size + x];
                int abgr = (p & 0xFF00FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16);
                img.setPixelRGBA(x, y, abgr);
            }
        }
        ResourceLocation loc = new ResourceLocation(BuildingBridges.MODID, baby
                ? "dynamic/cac_snail/baby/" + COLOURS[colour]
                : "dynamic/cac_snail/adult/" + COLOURS[colour] + "_" + variant);
        DynamicTexture tex;
        try {
            tex = new DynamicTexture(img);
        } catch (Throwable t) {
            img.close();
            throw t;
        }
        try {
            mc.getTextureManager().register(loc, tex);
        } catch (Throwable t) {
            tex.close();
            throw t;
        }
        GENERATED.add(loc);
        return loc;
    }

    private static String readText(ResourceManager rm, ResourceLocation id) throws Exception {
        Resource r = rm.getResourceOrThrow(id);
        try (InputStream in = r.open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int[] readArgb(ResourceManager rm, ResourceLocation id, int w, int h) throws Exception {
        Resource r = rm.getResourceOrThrow(id);
        try (InputStream in = r.open(); NativeImage img = NativeImage.read(in)) {
            if (img.getWidth() != w || img.getHeight() != h) {
                throw new IllegalStateException(id + " is " + img.getWidth() + "x" + img.getHeight()
                        + ", expected " + w + "x" + h);
            }
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int abgr = img.getPixelRGBA(x, y);
                    px[y * w + x] = (abgr & 0xFF00FF00) | ((abgr >> 16) & 0xFF) | ((abgr & 0xFF) << 16);
                }
            }
            return px;
        }
    }

    /** Drops caches and releases textures; called on resource reload. */
    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (ResourceLocation loc : GENERATED) {
            try {
                mc.getTextureManager().release(loc);
            } catch (Throwable ignored) {
                // best effort
            }
        }
        GENERATED.clear();
        CACHE.clear();
        RAMPS.clear();
        natMask = null;
        adultMask = null;
        babyMask = null;
    }
}
