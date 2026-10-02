package com.temog.notminelegacy.buildingbridges.client.texture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure palette-transfer core (no Minecraft types; pixels are 0xAARRGGBB ints). Mirrors
 * docs/cac/prototype/snail_palette_transfer.py. Contains no art; it only recolours masked pixels
 * of a texture supplied at runtime.
 */
public final class PaletteTransfer {
    private PaletteTransfer() {}

    /** Builds a w*h mask from the box-UV unwrap of every cube under the named bones of a Bedrock geo json. */
    public static boolean[] shellMask(String geoJson, Set<String> bones, int w, int h) {
        boolean[] mask = new boolean[w * h];
        JsonObject geo = JsonParser.parseString(geoJson).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        for (JsonElement be : geo.getAsJsonArray("bones")) {
            JsonObject bone = be.getAsJsonObject();
            if (!bones.contains(bone.get("name").getAsString()) || !bone.has("cubes")) continue;
            for (JsonElement ce : bone.getAsJsonArray("cubes")) {
                JsonObject c = ce.getAsJsonObject();
                JsonArray size = c.getAsJsonArray("size");
                JsonArray uv = c.getAsJsonArray("uv"); // box uv only; these models use no per-face uv
                int sw = (int) Math.round(size.get(0).getAsDouble());
                int sh = (int) Math.round(size.get(1).getAsDouble());
                int sd = (int) Math.round(size.get(2).getAsDouble());
                int u = uv.get(0).getAsInt();
                int v = uv.get(1).getAsInt();
                int[][] rects = {
                        {u + sd, v, sw, sd}, {u + sd + sw, v, sw, sd},
                        {u, v + sd, sd, sh}, {u + sd, v + sd, sw, sh},
                        {u + sd + sw, v + sd, sd, sh}, {u + 2 * sd + sw, v + sd, sw, sh}};
                for (int[] r : rects) {
                    for (int y = r[1]; y < r[1] + r[3]; y++) {
                        for (int x = r[0]; x < r[0] + r[2]; x++) {
                            if (x >= 0 && x < w && y >= 0 && y < h) mask[y * w + x] = true;
                        }
                    }
                }
            }
        }
        return mask;
    }

    /** RGB values of opaque (alpha > 0) source pixels inside the mask. */
    public static int[] extractRamp(int[] argb, boolean[] mask) {
        int n = 0;
        int[] tmp = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            if (mask[i] && (argb[i] >>> 24) != 0) tmp[n++] = argb[i] & 0xFFFFFF;
        }
        return Arrays.copyOf(tmp, n);
    }

    /**
     * Returns a recoloured copy. Only masked, non-transparent pixels change; alpha is preserved exactly.
     * Each distinct colour gets the midpoint quantile of its luminance rank, mapped onto the ramp sorted by luminance.
     */
    public static int[] transfer(int[] argb, boolean[] mask, int[] rampRgb) {
        int[] out = argb.clone();
        if (rampRgb.length == 0) return out;
        Map<Integer, List<Integer>> groups = new HashMap<>();
        int n = 0;
        for (int i = 0; i < argb.length; i++) {
            if (mask[i] && (argb[i] >>> 24) != 0) {
                groups.computeIfAbsent(argb[i] & 0xFFFFFF, k -> new ArrayList<>()).add(i);
                n++;
            }
        }
        if (n == 0) return out;
        int[] ramp = sortByLuminance(rampRgb);
        List<Integer> order = new ArrayList<>(groups.keySet());
        order.sort(PaletteTransfer::compare);
        double cum = 0;
        for (int colour : order) {
            List<Integer> idx = groups.get(colour);
            double q = (cum + idx.size() / 2.0) / n;
            cum += idx.size();
            int k = Math.min(ramp.length - 1, Math.max(0, (int) (q * ramp.length)));
            int rgb = ramp[k];
            for (int i : idx) out[i] = (argb[i] & 0xFF000000) | rgb;
        }
        return out;
    }

    private static int compare(int a, int b) {
        int c = Double.compare(luminance(a), luminance(b));
        return c != 0 ? c : Integer.compare(a, b);
    }

    private static int[] sortByLuminance(int[] rgb) {
        Integer[] boxed = new Integer[rgb.length];
        for (int i = 0; i < rgb.length; i++) boxed[i] = rgb[i];
        Arrays.sort(boxed, PaletteTransfer::compare);
        int[] r = new int[rgb.length];
        for (int i = 0; i < r.length; i++) r[i] = boxed[i];
        return r;
    }

    static double luminance(int rgb) {
        return 0.2126 * lin((rgb >> 16) & 255) + 0.7152 * lin((rgb >> 8) & 255) + 0.0722 * lin(rgb & 255);
    }

    private static double lin(int c8) {
        double c = c8 / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
