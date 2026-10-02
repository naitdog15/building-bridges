package com.temog.notminelegacy.buildingbridges.client.texture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Pure (no Minecraft classes) palette transfer for the CAC dragonfly texture. Pixels are plain
 * 0xAARRGGBB ints. Only opaque body-coloured pixels inside the body/body2/head cube UV rects are
 * rewritten; they are mapped by luminance rank onto a destination ramp. Every other pixel (and
 * every alpha byte) is copied unchanged. Mirrors docs/cac/prototype/dragonfly_palette_transfer.py.
 */
public final class DragonflyPaletteTransfer {
    private DragonflyPaletteTransfer() {}

    public static final class Palette {
        final int size;
        final int requiredAlpha;
        final int minGreenOverRed;
        final int minSaturationPct;
        final List<int[]> cubes; // {w,h,d,u,v}
        final Map<String, int[][]> variants; // ramps sorted dark -> light

        Palette(int size, int alpha, int gor, int sat, List<int[]> cubes, Map<String, int[][]> variants) {
            this.size = size;
            this.requiredAlpha = alpha;
            this.minGreenOverRed = gor;
            this.minSaturationPct = sat;
            this.cubes = cubes;
            this.variants = variants;
        }

        public int size() {
            return size;
        }

        public int[][] ramp(String name) {
            return variants.get(name);
        }
    }

    public static Palette parse(JsonObject root) {
        JsonObject rules = root.getAsJsonObject("rules");
        List<int[]> cubes = new ArrayList<>();
        for (JsonElement bone : root.getAsJsonArray("bones")) {
            for (JsonElement cube : bone.getAsJsonObject().getAsJsonArray("cubes")) {
                JsonArray a = cube.getAsJsonArray();
                if (a.size() != 5) throw new IllegalArgumentException("cube needs 5 ints");
                cubes.add(new int[] {a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(),
                        a.get(3).getAsInt(), a.get(4).getAsInt()});
            }
        }
        Map<String, int[][]> variants = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("variants").entrySet()) {
            JsonArray arr = e.getValue().getAsJsonArray();
            if (arr.size() == 0) throw new IllegalArgumentException("empty ramp " + e.getKey());
            int[][] ramp = new int[arr.size()][];
            for (int i = 0; i < ramp.length; i++) {
                JsonArray c = arr.get(i).getAsJsonArray();
                ramp[i] = new int[] {c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt()};
            }
            Arrays.sort(ramp, (x, y) -> Double.compare(lum(x[0], x[1], x[2]), lum(y[0], y[1], y[2])));
            variants.put(e.getKey(), ramp);
        }
        return new Palette(root.get("textureSize").getAsInt(), rules.get("requiredAlpha").getAsInt(),
                rules.get("minGreenOverRed").getAsInt(), rules.get("minSaturationPct").getAsInt(), cubes, variants);
    }

    private static double lum(int r, int g, int b) {
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double lumRgb(int rgb) {
        return lum((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
    }

    private static boolean isBody(int argb, Palette p) {
        int a = argb >>> 24, r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        if (a != p.requiredAlpha) return false;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        return g - r >= p.minGreenOverRed && (mx - mn) * 100 >= p.minSaturationPct * mx;
    }

    /** Returns a new pixel array; the input is not modified. Throws IllegalArgumentException on bad input. */
    public static int[] transfer(int[] argb, int width, int height, Palette palette, int[][] ramp) {
        if (width != palette.size || height != palette.size || argb.length != width * height) {
            throw new IllegalArgumentException("unexpected texture size " + width + "x" + height);
        }
        boolean[] mask = new boolean[argb.length];
        for (int[] c : palette.cubes) {
            int w = c[0], h = c[1], d = c[2], u = c[3], v = c[4];
            int[][] rects = {{u + d, v, w, d}, {u + d + w, v, w, d}, {u, v + d, d, h},
                    {u + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + 2 * d + w, v + d, w, h}};
            for (int[] r : rects) {
                for (int y = r[1]; y < r[1] + r[3]; y++) {
                    for (int x = r[0]; x < r[0] + r[2]; x++) {
                        if (x < 0 || y < 0 || x >= width || y >= height) continue;
                        if (isBody(argb[y * width + x], palette)) mask[y * width + x] = true;
                    }
                }
            }
        }
        TreeSet<Integer> set = new TreeSet<>((x, y) -> {
            int cmp = Double.compare(lumRgb(x), lumRgb(y));
            return cmp != 0 ? cmp : Integer.compare(x, y);
        });
        for (int i = 0; i < mask.length; i++) {
            if (mask[i]) set.add(argb[i] & 0xFFFFFF);
        }
        int n = set.size(), m = ramp.length, idx = 0;
        Map<Integer, Integer> map = new HashMap<>();
        for (int rgb : set) {
            double t = n > 1 ? idx * (m - 1.0) / (n - 1.0) : 0.0;
            int lo = (int) t, hi = Math.min(lo + 1, m - 1);
            double f = t - lo;
            int out = 0;
            for (int k = 0; k < 3; k++) {
                out = (out << 8) | (int) Math.rint(ramp[lo][k] * (1 - f) + ramp[hi][k] * f);
            }
            map.put(rgb, out);
            idx++;
        }
        int[] res = argb.clone();
        for (int i = 0; i < mask.length; i++) {
            if (mask[i]) res[i] = (argb[i] & 0xFF000000) | map.get(argb[i] & 0xFFFFFF);
        }
        return res;
    }
}
