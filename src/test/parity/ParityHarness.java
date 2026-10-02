import com.google.gson.JsonParser;
import com.temog.notminelegacy.buildingbridges.client.texture.DragonflyPaletteTransfer;
import com.temog.notminelegacy.buildingbridges.client.texture.PaletteTransfer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/** Headless parity harness. args: modsDir paletteJson outDir. Writes <outDir>/snail_<colour>_<v>.png, snail_<colour>_baby.png, dragonfly_<name>.png */
public class ParityHarness {
    static final String[] COLOURS = {"white","orange","magenta","light_blue","yellow","lime","pink","gray",
            "light_gray","cyan","purple","blue","brown","green","red","black"};
    static ZipFile cac, nat;

    static byte[] read(ZipFile z, String n) throws IOException {
        try (InputStream in = z.getInputStream(z.getEntry(n))) { return in.readAllBytes(); }
    }
    static int[] argb(ZipFile z, String n, int w, int h) throws IOException {
        BufferedImage im = ImageIO.read(new ByteArrayInputStream(read(z, n)));
        if (im.getWidth() != w || im.getHeight() != h) throw new IllegalStateException(n + " size " + im.getWidth() + "x" + im.getHeight());
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w); // converts to non-premultiplied sRGB ARGB, like PIL convert("RGBA")
        return p;
    }
    static void save(int[] px, int w, int h, File f) throws IOException {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        im.setRGB(0, 0, w, h, px, 0, w);
        ImageIO.write(im, "png", f);
    }
    static String txt(ZipFile z, String n) throws IOException { return new String(read(z, n), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        File mods = new File(a[0]); File out = new File(a[2]); out.mkdirs();
        cac = new ZipFile(new File(mods, "crittersandcompanions-forge-1.20.1-2.7.1.jar"));
        nat = new ZipFile(new File(mods, "naturalist-5.0pre4+forge-1.20.1.jar"));
        String C = "assets/crittersandcompanions/", N = "assets/naturalist/";
        boolean[] natMask = PaletteTransfer.shellMask(txt(nat, N + "geo/entity/snail.geo.json"), Set.of("shell"), 64, 64);
        boolean[] adMask = PaletteTransfer.shellMask(txt(cac, C + "geo/entity/snail.geo.json"), Set.of("body_2"), 64, 64);
        boolean[] bbMask = PaletteTransfer.shellMask(txt(cac, C + "geo/entity/baby_snail.geo.json"), Set.of("body_2"), 32, 32);
        int[] baby = argb(cac, C + "textures/entity/baby_snail.png", 32, 32);
        int n = 0;
        for (int ci = 0; ci < 16; ci++) {
            int[] ramp = PaletteTransfer.extractRamp(argb(nat, N + "textures/entity/snail/" + COLOURS[ci] + ".png", 64, 64), natMask);
            for (int v = 1; v <= 3; v++) {
                int[] src = argb(cac, C + "textures/entity/snail_" + v + ".png", 64, 64);
                save(PaletteTransfer.transfer(src, adMask, ramp), 64, 64, new File(out, "snail_" + COLOURS[ci] + "_" + v + ".png")); n++;
            }
            save(PaletteTransfer.transfer(baby, bbMask, ramp), 32, 32, new File(out, "snail_" + COLOURS[ci] + "_baby.png")); n++;
        }
        DragonflyPaletteTransfer.Palette pal;
        try (Reader r = Files.newBufferedReader(Paths.get(a[1]), StandardCharsets.UTF_8)) {
            pal = DragonflyPaletteTransfer.parse(JsonParser.parseReader(r).getAsJsonObject());
        }
        int[] df = argb(cac, C + "textures/entity/dragonfly.png", 64, 64);
        String[] names = {"blue", "green", "red"};
        for (int i = 0; i < 3; i++) {
            save(DragonflyPaletteTransfer.transfer(df, 64, 64, pal, pal.ramp(names[i])), 64, 64, new File(out, "dragonfly_" + i + "_" + names[i] + ".png")); n++;
        }
        System.out.println("wrote " + n + " pngs to " + out);
    }
}
