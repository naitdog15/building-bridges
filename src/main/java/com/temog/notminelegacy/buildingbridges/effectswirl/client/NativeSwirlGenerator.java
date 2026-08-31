package com.temog.notminelegacy.buildingbridges.effectswirl.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;

import static com.temog.notminelegacy.buildingbridges.effectswirl.client.GeneratedSwirlArtSpec.*;

/**
 * Pure-Java renderer for deterministic 8x8 symbolic status-effect particles.
 *
 * <p>The effect registry path chooses a symbol by curated keyword first. If no keyword matches,
 * the icon contributes only coarse form measurements; its silhouette and colours are never
 * rendered. A missing or unreadable icon falls back to a CRC32 pick across the complete library.
 * Every concrete silhouette contains two independently authored pixel-art states and is drawn
 * directly at 8x8 with binary alpha. The registered potion tint supplies the normal palette hue;
 * only degenerate tints use a supported saturated icon-colour histogram peak. The resulting
 * hue-shifted palette has a hard keyline, cooler shadows, and warmer highlights, spent across as
 * few as three tones for small/sparse glyphs up to the full five for larger ones (REV 6 density
 * pass: the library favours open/outline/scattered silhouettes over filled discs, targeting
 * Particle Effects' own measured ~26% coverage instead of a uniformly filled mass).
 * Genuinely neutral icon+tint pairs stay desaturated instead of receiving an invented hue.
 * A deterministic sorted-set allocator resolves preferred-family collisions, so every covered
 * effect in the same eligible set receives a unique silhouette.
 *
 * <p>{@link NativeImage#setPixelRGBA} consumes ABGR, so packed output is
 * {@code alpha << 24 | blue << 16 | green << 8 | red}.
 *
 * <p><b>REV 7 (head-noun-first + modifier accent):</b> {@link #keywordGlyph} now scans name
 * tokens right to left so the HEAD noun (the rightmost dictionary hit) wins -- "lava_vision" is
 * a kind of vision, not a kind of lava -- falling back leftward only past tokens that aren't in
 * the dictionary at all. {@link #keywordModifier} then looks for one more token that also maps
 * to a (different) family and, when found, {@link #applyModifierAccent} splices its small
 * {@link #ACCENT_MOTIFS} overlay into the head glyph's own row-strings before they ever reach
 * {@link #renderFrame}, so the accent is governed by the exact same tone/coverage rules as a
 * hand-authored glyph pixel. Ten new head glyphs/families were added for concepts that
 * previously had no keyword at all.
 *
 * <p><b>REV 8 (semantic collision fallback):</b> {@link #assignGlyphs} used to treat a family as
 * fully claimed the instant any effect used it, so a second effect preferring that family was
 * bumped to whatever family happened to be least-used across the whole set -- often one with no
 * conceptual link at all. Collisions now fall through three tiers: another variant of the same
 * preferred family first ({@link #pickUnusedVariant}), then the family's curated
 * {@link #semanticNeighbors}, and only as a genuine last resort the old least-used-family
 * behaviour (now logged). "shield" and "eye" each gained a second variant since real effect names
 * collide on them often enough that tier 1 alone resolves most previously-reported cases.
 *
 * <p><b>REV 9 (last-resort cleanup):</b> "aether:inebriation" and "aether:remedy" matched no
 * keyword at all and fell all the way to the arbitrary hash-picked last-resort tier, stealing
 * WIDE_EYE and BARB from effects that had a genuine {@link #semanticNeighbors} claim on them
 * ("fear" and "debilitating_sting" respectively). {@code remedy}/{@code cure}/{@code antidote}/
 * {@code restore} were added to HEART and {@code inebriation}/{@code inebriated}/{@code drunk}/
 * {@code tipsy}/{@code intoxicated} to SPIRAL so both resolve meaningfully instead. This keyword
 * dictionary must stay byte-identical with the Python engine's {@code KEYWORD_GROUPS}.
 *
 * <p><b>REV 10 (deep cleanup + per-effect procedural variation):</b> removed the dead 24x24-era
 * debug-frame plane ({@link VerificationFrame}'s halo/emblem/shimmer/sparkle fields, populated
 * with transparent placeholders nothing ever read), the unused per-{@link Glyph} {@code FormClass}
 * tag, {@link SourceDecision}'s always-constant percentile/chroma-forced fields, and the
 * compatibility {@code generate} overloads nothing called -- proven byte-identical against the
 * full covered set before and after. On that frozen baseline: {@link #keywordModifiers}
 * generalises REV 7's single modifier accent to every other family-mapped token in the name,
 * right-to-left, budget-capped by the same rule a single accent already used
 * ({@link #applyModifierAccents}); {@link #chooseMutationKinds} picks 1-3 structural mutations
 * from {@link #crc32(String)} of the full effect id and {@link #applyVariation} composes them
 * over the row-grid representation ({@link #mutateMirrorH}, {@link #mutateLimbOffset},
 * {@link #mutateStrokeWeight}, {@link #mutateFrameState}, plus an accent corner re-pick), so two
 * effects sharing a base glyph still render distinguishably; {@link #analyzeIconFeatures} nudges
 * which mutation options are preferred from coarse icon measurements (never the icon's own
 * pixels) when one is staged. {@link #validRows} is the safety net, guaranteeing the composed
 * result can never ship outside the coverage/tone/frame-diff contract.
 */
public final class NativeSwirlGenerator {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Bump for every output-affecting Java-engine change. */
    public static final int GEN_VERSION = 12;

    private NativeSwirlGenerator() {}

    /**
     * Set-aware runtime entry point. {@code assignedGlyph} must come from
     * {@link #assignGlyphs(List)} for the complete sorted eligible set.
     */
    public static void generate(Path effectDir, String safeKey, int color, String category,
                                String effectId, Path iconPath, String assignedGlyph)
            throws IOException {
        Files.createDirectories(effectDir);
        VerificationResult rendered = renderForVerification(
                color, category, effectId, iconPath, assignedGlyph);
        writeFrames(effectDir, safeKey, rendered);
    }

    private static void writeFrames(Path effectDir, String safeKey, VerificationResult rendered)
            throws IOException {
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            try (NativeImage image = imageFromAbgr(
                    rendered.frames().get(frame).compositeAbgr())) {
                writeFrameAtomically(effectDir, safeKey, frame, image);
            }
        }
    }

    /**
     * Package-visible deterministic metrics surface used by the verification harness. {@code
     * category} is accepted only to keep this signature aligned with the public per-effect record
     * shape ({@code id}/{@code safeKey}/{@code color}/{@code category}); symbolic glyph selection
     * never depended on it.
     */
    static VerificationResult renderForVerification(int color, String category, String effectId,
                                                     Path iconPath, String assignedGlyph)
            throws IOException {
        runGoldenAssertions();
        long seed = crc32(effectId == null ? "" : effectId);
        // REV 7 (modifier accent) / REV 10 (full-name consumption): computed once, independent
        // of which branch below ends up choosing the rendered glyph -- see the Selection javadoc.
        KeywordHit keyword = keywordGlyph(effectId);
        KeywordHit modifier = keyword == null ? null
                : keywordModifier(effectId, keyword.keyword(), keyword.family());
        List<GlyphFamily> modifierFamilies = keyword == null ? List.of()
                : keywordModifiers(effectId, keyword.keyword(), keyword.family()).stream()
                        .map(KeywordHit::family).toList();
        Selection selection = assignedGlyph == null
                ? selectGlyph(effectId, iconPath, seed, keyword, modifier, modifierFamilies)
                : assignedSelection(assignedGlyph, modifier, modifierFamilies);
        PaletteChoice paletteChoice = computePaletteChoice(color & 0xFFFFFF, iconPath);
        // REV 10 (procedural variation): every family-mapped token beyond the head may contribute
        // its own accent (Part A), then 1-3 seeded structural mutations are layered on top (Part
        // B), optionally nudged by coarse icon features (Part C) -- see applyVariation. Icon
        // changes are already covered by the manifest's own iconFingerprint cache key and the
        // effect id this is generated under cannot change post-hoc, so no new cache field is
        // needed.
        IconFeatures iconFeatures = analyzeIconFeatures(iconPath);
        VariationResult variation = applyVariation(
                effectId, selection.glyph().frames, selection.modifierFamilies(), iconFeatures);
        boolean modifierApplied = !variation.accentFamiliesApplied().isEmpty();
        List<VerificationFrame> frames = new ArrayList<>(FRAME_COUNT);
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            frames.add(renderFrame(selection.glyph(), paletteChoice.palette(), frame,
                    variation.rows()));
        }
        return new VerificationResult(
                List.copyOf(frames), toDecision(selection, modifierApplied),
                paletteChoice.decision());
    }

    private static VerificationFrame renderFrame(Glyph glyph, Palette palette, int frame) {
        return renderFrame(glyph, palette, frame, null);
    }

    /**
     * {@code rowsOverride} lets a caller (REV 7's modifier accent) supply already-composited
     * row-strings -- a head glyph with a small accent spliced in -- while every other call site
     * keeps reading the glyph's own frames. The tone-distribution logic below is unchanged
     * either way; it only ever reads the local {@code rows} variable.
     */
    private static VerificationFrame renderFrame(Glyph glyph, Palette palette, int frame,
                                                  String[][] rowsOverride) {
        String[] rows = rowsOverride != null ? rowsOverride[frame] : glyph.frames[frame];
        int[] composite = new int[SPRITE_SIZE * SPRITE_SIZE];
        List<Integer> shadowBasePixels = new ArrayList<>();
        List<Integer> lightHighlightPixels = new ArrayList<>();
        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                char tone = rows[y].charAt(x);
                if (tone == '2') {
                    shadowBasePixels.add(y * SPRITE_SIZE + x);
                } else if (tone == '3') {
                    lightHighlightPixels.add(y * SPRITE_SIZE + x);
                }
            }
        }
        shadowBasePixels.sort(NativeSwirlGenerator::compareLightingOrder);
        lightHighlightPixels.sort(NativeSwirlGenerator::compareLightingOrder);
        int baseCount = Math.min(
                shadowBasePixels.size() - 1,
                Math.max(1, (shadowBasePixels.size() + 1) / 2));
        int highlightCount = Math.min(
                lightHighlightPixels.size() - 1,
                Math.max(1, (lightHighlightPixels.size() + 2) / 3));
        boolean[] basePixels = markFirst(shadowBasePixels, baseCount);
        boolean[] highlightPixels = markFirst(lightHighlightPixels, highlightCount);

        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                int index = y * SPRITE_SIZE + x;
                char tone = rows[y].charAt(x);
                composite[index] = switch (tone) {
                    case '1' -> palette.outlineAbgr();
                    case '2' -> basePixels[index]
                            ? palette.baseAbgr() : palette.shadowAbgr();
                    case '3' -> highlightPixels[index]
                            ? palette.highlightAbgr() : palette.lightAbgr();
                    default -> 0;
                };
            }
        }

        return new VerificationFrame(composite);
    }

    private static int compareLightingOrder(int first, int second) {
        int firstX = first % SPRITE_SIZE;
        int firstY = first / SPRITE_SIZE;
        int secondX = second % SPRITE_SIZE;
        int secondY = second / SPRITE_SIZE;
        int diagonal = Integer.compare(firstX + firstY, secondX + secondY);
        if (diagonal != 0) {
            return diagonal;
        }
        int vertical = Integer.compare(firstY, secondY);
        return vertical != 0 ? vertical : Integer.compare(firstX, secondX);
    }

    private static boolean[] markFirst(List<Integer> ordered, int count) {
        boolean[] marked = new boolean[SPRITE_SIZE * SPRITE_SIZE];
        for (int index = 0; index < count; index++) {
            marked[ordered.get(index)] = true;
        }
        return marked;
    }

    private static Palette computePalette(int effectRgb, Path iconPath) {
        return computePaletteChoice(effectRgb, iconPath).palette();
    }

    private static PaletteChoice computePaletteChoice(int effectRgb, Path iconPath) {
        Hsl effect = rgbToHsl(effectRgb);
        boolean registered = effect.saturation() >= REGISTERED_COLOR_MIN_SATURATION
                && effect.lightness() >= REGISTERED_COLOR_MIN_LIGHTNESS
                && effect.lightness() <= REGISTERED_COLOR_MAX_LIGHTNESS;
        Integer iconRgb = registered ? null : dominantIconCluster(iconPath);
        Hsl source;
        String sourceKind;
        int sourceRgb;
        boolean neutral;
        if (registered) {
            source = effect;
            sourceKind = "registered";
            sourceRgb = effectRgb;
            neutral = false;
        } else if (iconRgb != null) {
            source = rgbToHsl(iconRgb);
            sourceKind = "icon-cluster";
            sourceRgb = iconRgb;
            neutral = false;
        } else {
            source = effect;
            sourceKind = "neutral";
            sourceRgb = effectRgb;
            neutral = true;
        }
        double hue = source.hue();
        double saturation = neutral
                ? Math.min(source.saturation(), PALETTE_NEUTRAL_SATURATION_CAP)
                : Math.max(source.saturation(), PALETTE_BASE_SATURATION_FLOOR);
        double outlineSaturation = neutral
                ? saturation * 0.55
                : Math.max(PALETTE_OUTLINE_SATURATION_FLOOR, saturation * 0.55);
        double shadowSaturation = neutral
                ? saturation * 0.72
                : Math.max(PALETTE_SHADOW_SATURATION_FLOOR, saturation * 0.72);
        double lightSaturation = neutral
                ? saturation * 0.88
                : Math.max(PALETTE_LIGHT_SATURATION_FLOOR, saturation * 0.88);
        double highlightSaturation = neutral
                ? saturation * 0.65
                : Math.max(PALETTE_HIGHLIGHT_SATURATION_FLOOR, saturation * 0.65);
        double[] bands = paletteLightnessBands(source.lightness());
        Palette palette = new Palette(
                packHsl(hue + PALETTE_OUTLINE_HUE_SHIFT, outlineSaturation, bands[0]),
                packHsl(hue + PALETTE_SHADOW_HUE_SHIFT, shadowSaturation, bands[1]),
                packHsl(hue, saturation, bands[2]),
                packHsl(hue + PALETTE_LIGHT_HUE_SHIFT, lightSaturation, bands[3]),
                packHsl(hue + PALETTE_HIGHLIGHT_HUE_SHIFT, highlightSaturation, bands[4]));
        return new PaletteChoice(
                palette,
                new PaletteDecision(sourceKind, sourceRgb, hue, saturation, neutral));
    }

    /**
     * REV 6 (lightness correction): outline/shadow/base/light/highlight lightness, spread
     * symmetrically around {@code anchor} (the chosen colour source's own HSL lightness) instead
     * of at fixed absolute positions. The spread shrinks ("room-adaptive") whichever side of the
     * anchor is close to 0 or 1 so every band stays a legal, numerically distinct lightness —
     * base always equals the (clamped) anchor exactly, so a pale registered colour stays pale.
     */
    private static double[] paletteLightnessBands(double lightness) {
        double anchor = Math.max(PALETTE_LIGHTNESS_ANCHOR_MIN,
                Math.min(PALETTE_LIGHTNESS_ANCHOR_MAX, lightness));
        double nominalSpread = 2.0 * PALETTE_LIGHTNESS_GAP;
        double scaleBelow = Math.min(1.0, anchor / nominalSpread);
        double scaleAbove = Math.min(1.0, (1.0 - anchor) / nominalSpread);
        return new double[]{
                anchor - nominalSpread * scaleBelow,
                anchor - PALETTE_LIGHTNESS_GAP * scaleBelow,
                anchor,
                anchor + PALETTE_LIGHTNESS_GAP * scaleAbove,
                anchor + nominalSpread * scaleAbove
        };
    }

    /**
     * Finds §9e's most-saturated dominant icon-colour cluster. Pixels outside the chromatic
     * mid-value range are ignored, RGB is quantized to 4-bit channels, and the bucket with the
     * greatest summed saturation wins. The returned colour is the modal real pixel inside that
     * bucket, never a mean across the icon or across scene elements.
     */
    private static Integer dominantIconCluster(Path iconPath) {
        if (iconPath == null) {
            return null;
        }
        try (InputStream input = Files.newInputStream(iconPath);
             NativeImage image = NativeImage.read(input)) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width <= 0 || height <= 0 || (long) width * height > 512L * 512L) {
                return null;
            }
            Map<Integer, ClusterScore> clusters = new LinkedHashMap<>();
            int opaquePixels = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    int alpha = (abgr >>> 24) & 0xFF;
                    if (alpha <= TRIM_ALPHA_THRESHOLD) {
                        continue;
                    }
                    opaquePixels++;
                    int red = abgr & 0xFF;
                    int green = (abgr >>> 8) & 0xFF;
                    int blue = (abgr >>> 16) & 0xFF;
                    Hsl pixel = rgbToHsl((red << 16) | (green << 8) | blue);
                    if (pixel.saturation() < ICON_CLUSTER_MIN_SATURATION
                            || pixel.lightness() < ICON_CLUSTER_MIN_LIGHTNESS
                            || pixel.lightness() > ICON_CLUSTER_MAX_LIGHTNESS) {
                        continue;
                    }
                    int key = ((red >>> ICON_CLUSTER_CHANNEL_SHIFT) << 8)
                            | ((green >>> ICON_CLUSTER_CHANNEL_SHIFT) << 4)
                            | (blue >>> ICON_CLUSTER_CHANNEL_SHIFT);
                    ClusterScore current = clusters.get(key);
                    if (current == null) {
                        clusters.put(key, new ClusterScore(pixel.saturation(), 1));
                    } else {
                        clusters.put(key, new ClusterScore(
                                current.saturationScore() + pixel.saturation(),
                                current.count() + 1));
                    }
                }
            }
            int bestKey = -1;
            ClusterScore best = null;
            int minimumClusterPixels = Math.max(
                    1, (int) Math.ceil(opaquePixels * ICON_CLUSTER_MIN_OPAQUE_FRACTION));
            for (Map.Entry<Integer, ClusterScore> entry : clusters.entrySet()) {
                ClusterScore candidate = entry.getValue();
                if (candidate.count() < minimumClusterPixels) {
                    continue;
                }
                if (best == null
                        || candidate.saturationScore() > best.saturationScore() + 1.0e-12
                        || (Math.abs(candidate.saturationScore() - best.saturationScore())
                        <= 1.0e-12 && candidate.count() > best.count())
                        || (Math.abs(candidate.saturationScore() - best.saturationScore())
                        <= 1.0e-12 && candidate.count() == best.count()
                        && entry.getKey() < bestKey)) {
                    bestKey = entry.getKey();
                    best = candidate;
                }
            }
            if (best == null) {
                return null;
            }

            Map<Integer, Integer> exactCounts = new LinkedHashMap<>();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    if (((abgr >>> 24) & 0xFF) <= TRIM_ALPHA_THRESHOLD) {
                        continue;
                    }
                    int red = abgr & 0xFF;
                    int green = (abgr >>> 8) & 0xFF;
                    int blue = (abgr >>> 16) & 0xFF;
                    int key = ((red >>> ICON_CLUSTER_CHANNEL_SHIFT) << 8)
                            | ((green >>> ICON_CLUSTER_CHANNEL_SHIFT) << 4)
                            | (blue >>> ICON_CLUSTER_CHANNEL_SHIFT);
                    if (key == bestKey) {
                        int rgb = (red << 16) | (green << 8) | blue;
                        exactCounts.merge(rgb, 1, Integer::sum);
                    }
                }
            }
            int bestRgb = -1;
            int bestCount = -1;
            double bestSaturation = -1.0;
            for (Map.Entry<Integer, Integer> entry : exactCounts.entrySet()) {
                double candidateSaturation = rgbToHsl(entry.getKey()).saturation();
                if (entry.getValue() > bestCount
                        || (entry.getValue() == bestCount
                        && candidateSaturation > bestSaturation + 1.0e-12)
                        || (entry.getValue() == bestCount
                        && Math.abs(candidateSaturation - bestSaturation) <= 1.0e-12
                        && entry.getKey() < bestRgb)) {
                    bestRgb = entry.getKey();
                    bestCount = entry.getValue();
                    bestSaturation = candidateSaturation;
                }
            }
            return bestRgb < 0 ? null : bestRgb;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /**
     * Assigns one unique glyph variant per effect by walking registry IDs in deterministic
     * sorted order.
     *
     * <p><b>REV 8 (semantic collision fallback):</b> a family used to be treated as fully
     * claimed the instant any effect used it, so a second effect preferring that same family was
     * bumped straight to whatever family happened to be least-used across the whole set -- often
     * one with no conceptual relationship at all. Collisions now fall through three tiers, each
     * preserving as much of the original meaning as possible:
     * <ol>
     *   <li>The other variants of the SAME preferred family ({@link #pickUnusedVariant}) -- a
     *       family is only truly exhausted once every one of its variants is in use; each
     *       variant already carries its own guaranteed-unique silhouette, so reusing a family
     *       via a different variant costs nothing. Tried for every candidate in the preference
     *       list (the keyword family first, then any icon-form candidates), not only the first.
     *   <li>{@link #semanticNeighbors} of the effect's HEAD (keyword) family -- meaning-adjacent
     *       families curated by hand, tried in order.
     *   <li>The least-used family in the whole library (the pre-REV-8 behaviour) -- a genuine
     *       last resort, logged so it is never silent.
     * </ol>
     * Distinctness is tracked per GLYPH VARIANT ({@code usedGlyphs}), not per family, since it is
     * variants -- not families -- that must never repeat.
     */
    public static Map<String, GlyphAssignment> assignGlyphs(List<AssignmentInput> inputs) {
        runGoldenAssertions();
        return assignGlyphsInternal(inputs);
    }

    /**
     * Core of {@link #assignGlyphs}, split out so {@link #runGoldenAssertions} can exercise the
     * REV 8 collision-fallback tiers on synthetic inputs without recursing back into itself
     * (the public {@link #assignGlyphs} entry point calls {@link #runGoldenAssertions} first).
     */
    private static Map<String, GlyphAssignment> assignGlyphsInternal(
            List<AssignmentInput> inputs) {
        List<AssignmentInput> sorted = new ArrayList<>(inputs);
        sorted.sort(Comparator.comparing(AssignmentInput::effectId));
        Map<GlyphFamily, Integer> usage = new EnumMap<>(GlyphFamily.class);
        for (GlyphFamily family : GlyphFamily.values()) {
            usage.put(family, 0);
        }
        Set<Glyph> usedGlyphs = new HashSet<>();

        Map<String, GlyphAssignment> assignments = new LinkedHashMap<>();
        for (AssignmentInput input : sorted) {
            String effectId = input.effectId() == null ? "" : input.effectId();
            if (assignments.containsKey(effectId)) {
                throw new IllegalArgumentException("Duplicate effect id " + effectId);
            }
            long seed = crc32(effectId);
            FamilyPreferences preferences = familyPreferences(effectId, input.iconPath(), seed);

            GlyphFamily chosenFamily = null;
            Glyph chosenGlyph = null;
            int preferenceIndex = -1;
            String fallbackTier = "preferred";

            // Tier 1: walk the preference list itself (keyword family, then any icon-form
            // candidates); for EACH candidate, exhaust its own variants before moving on.
            for (int index = 0; index < preferences.families().size(); index++) {
                GlyphFamily candidate = preferences.families().get(index);
                Glyph glyph = pickUnusedVariant(candidate, seed, usedGlyphs);
                if (glyph != null) {
                    chosenFamily = candidate;
                    chosenGlyph = glyph;
                    preferenceIndex = index;
                    fallbackTier = index == 0 ? "preferred" : "preferred-set";
                    break;
                }
            }

            // Tier 2: the head family's curated semantic neighbours.
            if (chosenFamily == null && !preferences.families().isEmpty()) {
                for (GlyphFamily neighbour : semanticNeighbors(preferences.families().get(0))) {
                    Glyph glyph = pickUnusedVariant(neighbour, seed, usedGlyphs);
                    if (glyph != null) {
                        chosenFamily = neighbour;
                        chosenGlyph = glyph;
                        fallbackTier = "neighbourhood";
                        break;
                    }
                }
            }

            // Tier 3: genuine last resort -- least-used family with any variant still free.
            if (chosenFamily == null) {
                GlyphFamily[] families = GlyphFamily.values();
                int minimumUsage = Integer.MAX_VALUE;
                for (GlyphFamily family : families) {
                    if (pickUnusedVariant(family, seed, usedGlyphs) != null) {
                        minimumUsage = Math.min(minimumUsage, usage.get(family));
                    }
                }
                if (minimumUsage == Integer.MAX_VALUE) {
                    throw new IllegalStateException(
                            "No glyph variants remain for " + effectId);
                }
                int offset = (int) (seed % families.length);
                for (int index = 0; index < families.length; index++) {
                    GlyphFamily candidate = families[(offset + index) % families.length];
                    if (usage.get(candidate) == minimumUsage) {
                        Glyph glyph = pickUnusedVariant(candidate, seed, usedGlyphs);
                        if (glyph != null) {
                            chosenFamily = candidate;
                            chosenGlyph = glyph;
                            fallbackTier = "last-resort";
                            break;
                        }
                    }
                }
                LOGGER.warn("swirl_gen: last-resort family fallback for {} ({}) -> {}",
                        effectId, preferences.primaryRule(), familyName(chosenFamily));
            }

            usage.put(chosenFamily, usage.get(chosenFamily) + 1);
            usedGlyphs.add(chosenGlyph);
            Glyph[] variants = variantsFor(chosenFamily);
            int variantIndex = 0;
            for (int index = 0; index < variants.length; index++) {
                if (variants[index] == chosenGlyph) {
                    variantIndex = index;
                    break;
                }
            }
            boolean preferred = preferenceIndex == 0;
            String selectionRule = preferred
                    ? preferences.primaryRule()
                    : "set-fallback:" + preferences.primaryRule()
                    + "->" + familyName(chosenFamily) + "[" + fallbackTier + "]";
            assignments.put(effectId, new GlyphAssignment(
                    familyName(chosenFamily),
                    chosenGlyph.serializedName,
                    variantIndex,
                    selectionRule,
                    preferenceIndex));
        }
        return Map.copyOf(assignments);
    }

    /**
     * REV 8 (semantic collision fallback): deterministically picks the first not-yet-used
     * variant of {@code family} in the same seeded rotation order {@link #selectVariant} itself
     * would use, or {@code null} once every variant of the family is already claimed by an
     * earlier (alphabetically-sorted) effect in this batch.
     */
    private static Glyph pickUnusedVariant(GlyphFamily family, long seed, Set<Glyph> usedGlyphs) {
        Glyph[] variants = variantsFor(family);
        int offset = (int) (seed % variants.length);
        for (int index = 0; index < variants.length; index++) {
            Glyph candidate = variants[(offset + index) % variants.length];
            if (!usedGlyphs.contains(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * REV 8 (semantic collision fallback): meaning-adjacent families tried, in order, once every
     * variant of an effect's preferred family is already claimed. Each list is hand-curated so a
     * collision degrades to something that still reads as the same idea (shield -&gt;
     * rook/anchor/chain, all protection or steadfastness; sun_rays -&gt;
     * star/lantern/sparkle/clover, all warmth/light/fortune) instead of to whatever family
     * happens to be least-used across the whole set. Consulted only for the effect's HEAD
     * (keyword) family and only ever walked one level deep -- a neighbour's own neighbours are
     * never chased. Every family has an entry, even ones unlikely to collide in practice, so a
     * future keyword addition never silently skips straight to the last-resort tier.
     */
    private static GlyphFamily[] semanticNeighbors(GlyphFamily family) {
        return switch (family) {
            case ARROW -> new GlyphFamily[]{
                    GlyphFamily.CHEVRONS, GlyphFamily.WING, GlyphFamily.LIGHTNING};
            case CHEVRONS -> new GlyphFamily[]{
                    GlyphFamily.ARROW, GlyphFamily.WING, GlyphFamily.LIGHTNING};
            case HEART -> new GlyphFamily[]{
                    GlyphFamily.CLOVER, GlyphFamily.SUN_RAYS, GlyphFamily.STAR};
            case BROKEN_HEART -> new GlyphFamily[]{
                    GlyphFamily.HOURGLASS, GlyphFamily.BROKEN_DOWN, GlyphFamily.CRACK};
            case SKULL -> new GlyphFamily[]{
                    GlyphFamily.WIDE_EYE, GlyphFamily.WITHERED_BRANCH, GlyphFamily.WISP};
            case FLAME -> new GlyphFamily[]{
                    GlyphFamily.LANTERN, GlyphFamily.SUN_RAYS, GlyphFamily.LIGHTNING};
            case DROPLET -> new GlyphFamily[]{
                    GlyphFamily.SPLATTER, GlyphFamily.BUBBLE, GlyphFamily.WAVE};
            case SPLASH -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.SPLATTER, GlyphFamily.BUBBLE};
            case SPARKLE -> new GlyphFamily[]{
                    GlyphFamily.STAR, GlyphFamily.SUN_RAYS, GlyphFamily.PRISM};
            case ASTERISK -> new GlyphFamily[]{
                    GlyphFamily.CLAW, GlyphFamily.HORN, GlyphFamily.SPARKLE};
            case SPIRAL -> new GlyphFamily[]{
                    GlyphFamily.CRACK, GlyphFamily.WEB, GlyphFamily.HOURGLASS};
            case RING -> new GlyphFamily[]{
                    GlyphFamily.EYE, GlyphFamily.BUBBLE, GlyphFamily.GEAR};
            case EYE -> new GlyphFamily[]{
                    GlyphFamily.WIDE_EYE, GlyphFamily.PRISM, GlyphFamily.LANTERN};
            case CRESCENT -> new GlyphFamily[]{
                    GlyphFamily.STAR, GlyphFamily.WISP, GlyphFamily.SNOWFLAKE};
            case LIGHTNING -> new GlyphFamily[]{
                    GlyphFamily.FLAME, GlyphFamily.MAGNET, GlyphFamily.ARROW};
            case WEB -> new GlyphFamily[]{
                    GlyphFamily.CHAIN, GlyphFamily.INSECT, GlyphFamily.SPIRAL};
            case SHIELD -> new GlyphFamily[]{
                    GlyphFamily.ROOK, GlyphFamily.ANCHOR, GlyphFamily.CHAIN};
            case CRACK -> new GlyphFamily[]{
                    GlyphFamily.WITHERED_BRANCH, GlyphFamily.SPLATTER, GlyphFamily.BROKEN_DOWN};
            case WING -> new GlyphFamily[]{
                    GlyphFamily.CHEVRONS, GlyphFamily.ARROW, GlyphFamily.SUN_RAYS};
            case BARB -> new GlyphFamily[]{
                    GlyphFamily.CLAW, GlyphFamily.INSECT, GlyphFamily.SPLATTER};
            case INSECT -> new GlyphFamily[]{
                    GlyphFamily.BARB, GlyphFamily.WEB, GlyphFamily.SPLATTER};
            case BROKEN_DOWN -> new GlyphFamily[]{
                    GlyphFamily.BROKEN_HEART, GlyphFamily.HOURGLASS, GlyphFamily.CRACK};
            case WISP -> new GlyphFamily[]{
                    GlyphFamily.SKULL, GlyphFamily.WIDE_EYE, GlyphFamily.CRESCENT};
            case WIDE_EYE -> new GlyphFamily[]{
                    GlyphFamily.EYE, GlyphFamily.SKULL, GlyphFamily.WISP};
            case WITHERED_BRANCH -> new GlyphFamily[]{
                    GlyphFamily.SKULL, GlyphFamily.BROKEN_DOWN, GlyphFamily.CRACK};
            case SUN_RAYS -> new GlyphFamily[]{
                    GlyphFamily.STAR, GlyphFamily.LANTERN, GlyphFamily.SPARKLE,
                    GlyphFamily.CLOVER};
            case CLOVER -> new GlyphFamily[]{
                    GlyphFamily.SUN_RAYS, GlyphFamily.STAR, GlyphFamily.HEART};
            case STAR -> new GlyphFamily[]{
                    GlyphFamily.SUN_RAYS, GlyphFamily.CLOVER, GlyphFamily.SPARKLE};
            case SPLATTER -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.BARB, GlyphFamily.CRACK};
            case TREFOIL -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.INSECT, GlyphFamily.BARB};
            case SHEEN_STREAK -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.SPLASH, GlyphFamily.WAVE};
            case CLAW -> new GlyphFamily[]{
                    GlyphFamily.BARB, GlyphFamily.ASTERISK, GlyphFamily.HORN};
            case HOURGLASS -> new GlyphFamily[]{
                    GlyphFamily.BROKEN_DOWN, GlyphFamily.BROKEN_HEART, GlyphFamily.CHAIN};
            case BUBBLE -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.SPLASH, GlyphFamily.WAVE};
            case ROOK -> new GlyphFamily[]{
                    GlyphFamily.SHIELD, GlyphFamily.ANCHOR, GlyphFamily.CHAIN};
            case ANCHOR -> new GlyphFamily[]{
                    GlyphFamily.ROOK, GlyphFamily.CHAIN, GlyphFamily.SHIELD};
            case CHAIN -> new GlyphFamily[]{
                    GlyphFamily.SHIELD, GlyphFamily.ROOK, GlyphFamily.WEB};
            case SNOWFLAKE -> new GlyphFamily[]{
                    GlyphFamily.PRISM, GlyphFamily.SPARKLE, GlyphFamily.BUBBLE};
            case MAGNET -> new GlyphFamily[]{
                    GlyphFamily.GEAR, GlyphFamily.ANCHOR, GlyphFamily.WAVE};
            case PRISM -> new GlyphFamily[]{
                    GlyphFamily.SPARKLE, GlyphFamily.SNOWFLAKE, GlyphFamily.EYE};
            case LANTERN -> new GlyphFamily[]{
                    GlyphFamily.SUN_RAYS, GlyphFamily.FLAME, GlyphFamily.EYE};
            case HORN -> new GlyphFamily[]{
                    GlyphFamily.CLAW, GlyphFamily.ASTERISK, GlyphFamily.ARROW};
            case WAVE -> new GlyphFamily[]{
                    GlyphFamily.DROPLET, GlyphFamily.BUBBLE, GlyphFamily.SPLASH};
            case GEAR -> new GlyphFamily[]{
                    GlyphFamily.MAGNET, GlyphFamily.ANCHOR, GlyphFamily.ROOK};
        };
    }

    private static FamilyPreferences familyPreferences(
            String effectId, Path iconPath, long seed) {
        LinkedHashSet<GlyphFamily> ordered = new LinkedHashSet<>();
        KeywordHit keyword = keywordGlyph(effectId);
        String primaryRule = "hash";
        if (keyword != null) {
            ordered.add(keyword.family());
            primaryRule = "keyword:" + keyword.keyword();
        }
        if (iconPath != null) {
            try {
                IconAnalysis analysis = analyzeIcon(iconPath);
                GlyphFamily[] candidates = familiesFor(analysis.formClass());
                int offset = (int) (seed % candidates.length);
                for (int index = 0; index < candidates.length; index++) {
                    ordered.add(candidates[(offset + index) % candidates.length]);
                }
                if (keyword == null) {
                    primaryRule = "icon-form:" + analysis.formClass().serializedName;
                }
            } catch (IOException | RuntimeException ignored) {
                // Missing/malformed icons simply omit form preferences.
            }
        }
        return new FamilyPreferences(List.copyOf(ordered), primaryRule);
    }

    private static String familyName(GlyphFamily family) {
        return family.name().toLowerCase(Locale.ROOT);
    }

    private static Selection assignedSelection(String assignedGlyph, KeywordHit modifier,
                                               List<GlyphFamily> modifierFamilies) {
        for (Glyph glyph : Glyph.values()) {
            if (glyph.serializedName.equals(assignedGlyph)) {
                return new Selection(glyph, "set-assigned",
                        "set-assigned:" + assignedGlyph, null,
                        modifier == null ? null : modifier.keyword(),
                        modifier == null ? null : modifier.family(),
                        modifierFamilies);
            }
        }
        throw new IllegalArgumentException("Unknown assigned glyph " + assignedGlyph);
    }

    private static Selection selectGlyph(String effectId, Path iconPath, long seed,
                                         KeywordHit keyword, KeywordHit modifier,
                                         List<GlyphFamily> modifierFamilies) {
        if (keyword != null) {
            return new Selection(selectVariant(keyword.family(), seed), "keyword",
                    "keyword:" + keyword.keyword(), null,
                    modifier == null ? null : modifier.keyword(),
                    modifier == null ? null : modifier.family(),
                    modifierFamilies);
        }

        if (iconPath != null) {
            try {
                IconAnalysis analysis = analyzeIcon(iconPath);
                GlyphFamily[] candidates = familiesFor(analysis.formClass());
                GlyphFamily family = candidates[(int) (seed % candidates.length)];
                Glyph glyph = selectVariant(family, seed);
                return new Selection(glyph, "icon",
                        "icon-form:" + analysis.formClass().serializedName, analysis, null, null,
                        List.of());
            } catch (IOException | RuntimeException ignored) {
                // A stale or malformed staged icon degrades to the same full-library hash pick.
            }
        }

        Glyph[] all = Glyph.values();
        return new Selection(all[(int) (seed % all.length)], "hash", "hash", null, null, null,
                List.of());
    }

    /** Splits an effect id's path (lowercased, namespace stripped) into keyword tokens. */
    private static String[] keywordTokens(String effectId) {
        String value = effectId == null ? "" : effectId.toLowerCase(Locale.ROOT);
        int colon = value.indexOf(':');
        String path = colon >= 0 ? value.substring(colon + 1) : value;
        return path.split("[^a-z0-9]+");
    }

    private static String keywordPath(String effectId) {
        String value = effectId == null ? "" : effectId.toLowerCase(Locale.ROOT);
        int colon = value.indexOf(':');
        return colon >= 0 ? value.substring(colon + 1) : value;
    }

    /**
     * The full keyword dictionary, shared by {@link #keywordGlyph} and {@link #keywordModifier}
     * so both scans agree on what a token means. Returns {@code null} for an unmapped token.
     */
    private static GlyphFamily familyForToken(String token) {
        return switch (token) {
            case "speed", "swift", "swiftness", "fleet", "dash", "haste", "footed" ->
                    GlyphFamily.ARROW;
            case "jump", "jumps", "leap", "bounce", "levitation" -> GlyphFamily.CHEVRONS;
            // REV 9: "remedy"/"cure"/"antidote"/"restore" added alongside the existing healing
            // synonyms so "aether:remedy" (previously an unmapped last-resort hash pick) resolves
            // to HEART.
            case "heal", "health", "regen", "regeneration", "life", "vitality",
                    "remedy", "cure", "antidote", "restore" ->
                    GlyphFamily.HEART;
            case "weak", "weakness", "broken", "debilitate", "debilitating" ->
                    GlyphFamily.BROKEN_HEART;
            case "death", "curse", "doom", "omen" ->
                    GlyphFamily.SKULL;
            case "soul", "soulsteal", "spirit", "spectral" -> GlyphFamily.WISP;
            case "fear", "terror", "panic", "fright", "dread" -> GlyphFamily.WIDE_EYE;
            case "wither", "decay", "blight" -> GlyphFamily.WITHERED_BRANCH;
            case "fire", "lava", "burn", "blaze", "heat", "flammable", "sunbird" ->
                    GlyphFamily.FLAME;
            case "water", "aqua", "rain", "wet", "mermorph" -> GlyphFamily.DROPLET;
            case "poison", "venom", "toxic" -> GlyphFamily.TREFOIL;
            case "blood", "exsanguination" -> GlyphFamily.SPLATTER;
            case "breath", "breathing", "bubble", "bubbles" -> GlyphFamily.BUBBLE;
            case "splash", "ooze", "oozing", "repel", "repellent" ->
                    GlyphFamily.SPLASH;
            case "sparkle", "glitter", "shimmer", "heightened" -> GlyphFamily.SPARKLE;
            case "bless", "blessing", "sunny" -> GlyphFamily.SUN_RAYS;
            case "luck", "fortune" -> GlyphFamily.CLOVER;
            case "star", "hero" -> GlyphFamily.STAR;
            // REV 8: "valor"/"valour" moved out to WING (next to "valkyrie", where they read
            // better); "fury"/"wrath" added alongside "rage" (previously unmapped).
            case "strength", "might", "rage", "fury", "wrath" -> GlyphFamily.ASTERISK;
            // REV 9: "inebriation"/"inebriated"/"drunk"/"tipsy"/"intoxicated" added alongside the
            // existing dizziness/nausea synonyms so "aether:inebriation" (previously an unmapped
            // last-resort hash pick) resolves to SPIRAL.
            case "confusion", "nausea", "flu", "dizzy", "ender",
                    "inebriation", "inebriated", "drunk", "tipsy", "intoxicated" ->
                    GlyphFamily.SPIRAL;
            case "resist", "resistance", "shield", "guard", "armor", "knockback",
                    "trial", "resilience" -> GlyphFamily.SHIELD;
            case "sight", "vision", "eye", "eyes", "blind", "blindness", "senses",
                    "perception", "awareness" -> GlyphFamily.EYE;
            case "moon", "night", "dark", "darkness" -> GlyphFamily.CRESCENT;
            case "shock", "volt", "electric", "spark", "lightning", "transmission" ->
                    GlyphFamily.LIGHTNING;
            case "web", "cling", "clinging", "snare", "sticky" -> GlyphFamily.WEB;
            case "oil", "oiled", "slick", "grease" -> GlyphFamily.SHEEN_STREAK;
            case "quake", "earth", "earthquake", "crush", "crack" -> GlyphFamily.CRACK;
            case "wing", "fly", "flight", "feather", "valkyrie", "valor", "valour" ->
                    GlyphFamily.WING;
            case "tiger", "tigers", "beast", "claw", "fang" -> GlyphFamily.CLAW;
            case "sting", "barb", "thorn" -> GlyphFamily.BARB;
            case "slow", "slowness", "fatigue", "sluggish" -> GlyphFamily.HOURGLASS;
            case "bug", "insect", "pheromone", "pheromones", "swarm", "mosquito" ->
                    GlyphFamily.INSECT;
            case "sap", "drain", "enervate", "enervated", "down" ->
                    GlyphFamily.BROKEN_DOWN;
            // REV 7 (richer vocabulary): new concepts with their own head glyph.
            case "rook", "stabilize", "stabilized", "stabilization", "fortify", "fortified",
                    "bulwark", "tower" -> GlyphFamily.ROOK;
            case "anchor", "weight", "weighted", "heavy", "ballast", "burden",
                    "overencumbered", "encumbered" -> GlyphFamily.ANCHOR;
            case "chain", "chained", "bind", "bound", "tether", "tethered", "shackle",
                    "shackled" -> GlyphFamily.CHAIN;
            case "snowflake", "frost", "frosted", "freeze", "frozen", "chill", "chilled",
                    "ice", "icy" -> GlyphFamily.SNOWFLAKE;
            case "magnet", "magnetic", "attract", "attraction", "pull", "gravity" ->
                    GlyphFamily.MAGNET;
            case "prism", "rainbow", "refract", "refraction", "spectrum", "vertex" ->
                    GlyphFamily.PRISM;
            case "lantern", "illuminate", "illuminated", "radiant", "glow", "glowing" ->
                    GlyphFamily.LANTERN;
            case "horn", "horned", "ram", "charge", "bull" -> GlyphFamily.HORN;
            case "wave", "tide", "tidal", "current", "surge", "swell", "orca", "orcas" ->
                    GlyphFamily.WAVE;
            case "gear", "gears", "mechanism", "engineer", "tinker", "clockwork" ->
                    GlyphFamily.GEAR;
            default -> null;
        };
    }

    /**
     * REV 7 (head-noun-first): picks the family for the HEAD concept of the effect name.
     *
     * <p>English compound names put the head noun LAST -- "lava vision" is a kind of vision,
     * "poison resistance" is a kind of resistance -- so tokens are scanned RIGHT TO LEFT and the
     * first (rightmost) dictionary hit wins. A token to the right that isn't in the dictionary is
     * simply skipped, so the scan keeps walking leftward until it finds one that is. The old
     * left-to-right scan instead locked onto whichever incidental leading word matched first,
     * which is why "lava_vision" used to render as a flame and never reached "vision" at all.
     */
    private static KeywordHit keywordGlyph(String effectId) {
        String path = keywordPath(effectId);
        if ("power_down".equals(path)) {
            return new KeywordHit("power_down", GlyphFamily.BROKEN_DOWN);
        }
        String[] tokens = keywordTokens(effectId);
        for (int index = tokens.length - 1; index >= 0; index--) {
            GlyphFamily family = familyForToken(tokens[index]);
            if (family != null) {
                return new KeywordHit(tokens[index], family);
            }
        }
        return null;
    }

    /**
     * REV 10 (full-name consumption): finds EVERY other token -- besides the head -- that maps to
     * a family, so each can contribute its own accent (REV 7's single-modifier idea,
     * generalised). Scans right-to-left like the head, so the returned list is already in
     * right-to-left PRIORITY order. The literal head token is excluded, a hit resolving to the
     * head's own family is skipped (nothing new to add), and a second token repeating a family
     * already collected is skipped too -- one accent per distinct family, not one per token. A
     * token mapping to no family at all is simply absent, but it still shaped
     * {@link #crc32(String)} upstream, so it is never entirely without effect -- see
     * {@link #applyVariation}.
     */
    private static List<KeywordHit> keywordModifiers(String effectId, String headToken,
                                                      GlyphFamily headFamily) {
        String path = keywordPath(effectId);
        if ("power_down".equals(path)) {
            return List.of();
        }
        String[] tokens = keywordTokens(effectId);
        Set<GlyphFamily> seenFamilies = EnumSet.of(headFamily);
        List<KeywordHit> modifiers = new ArrayList<>();
        for (int index = tokens.length - 1; index >= 0; index--) {
            String token = tokens[index];
            if (token.equals(headToken)) {
                continue;
            }
            GlyphFamily family = familyForToken(token);
            if (family == null || !seenFamilies.add(family)) {
                continue;
            }
            modifiers.add(new KeywordHit(token, family));
        }
        return modifiers;
    }

    /**
     * REV 7 (modifier accent): the single highest-priority modifier, i.e. the first entry of
     * {@link #keywordModifiers} -- kept as its own method because it is the exact REV 7 contract
     * {@link #runGoldenAssertions} still pins byte-for-byte.
     */
    private static KeywordHit keywordModifier(String effectId, String headToken,
                                              GlyphFamily headFamily) {
        List<KeywordHit> modifiers = keywordModifiers(effectId, headToken, headFamily);
        return modifiers.isEmpty() ? null : modifiers.get(0);
    }

    /**
     * Corner orientations tried in order when placing an accent: {@code {flipX, flipY}}.
     * {@link #accentMotif} coordinates are authored top-left-relative; a flipped axis is
     * mirrored across the canvas ({@code SPRITE_SIZE - 1 - value}) so the same motif can anchor
     * at whichever corner is actually free.
     */
    private static final boolean[][] ACCENT_ORIENTATIONS = {
            {false, false}, {true, false}, {false, true}, {true, true},
    };

    /**
     * A tiny 2-4 point motif per family, authored in a 3x3 footprint anchored at (0, 0), that
     * {@link #applyModifierAccent} overlays near a corner of the head glyph when a modifier
     * token resolves to that family. Tone characters mirror the glyph library: '1' outline, '2'
     * shadow/base, '3' light/highlight -- the accent is rendered by the exact same untouched
     * palette machinery as the glyph itself. {@code GlyphFamily.RING} has no keyword mapping
     * (see {@link #familyForToken}), so it can never be chosen as a head or a modifier and has
     * no motif here.
     */
    private static AccentPoint[] accentMotif(GlyphFamily family) {
        return switch (family) {
            case ARROW -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '1'),
                    new AccentPoint(2, 0, '3')};
            case CHEVRONS -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(1, 0, '1')};
            case HEART -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(1, 0, '3'),
                    new AccentPoint(2, 1, '1')};
            case BROKEN_HEART -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '2')};
            case SKULL -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '1'),
                    new AccentPoint(0, 1, '2'), new AccentPoint(1, 1, '2')};
            case FLAME -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(0, 0, '3')};
            case DROPLET -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(0, 1, '2')};
            case SPLASH -> new AccentPoint[]{
                    new AccentPoint(0, 0, '2'), new AccentPoint(1, 0, '1')};
            case SPARKLE -> new AccentPoint[]{
                    new AccentPoint(0, 0, '3'), new AccentPoint(1, 1, '3')};
            case ASTERISK -> new AccentPoint[]{
                    new AccentPoint(1, 0, '1'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1'), new AccentPoint(1, 2, '1')};
            case SPIRAL -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(2, 0, '2')};
            case RING -> null;
            case EYE -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(2, 0, '1'),
                    new AccentPoint(1, 1, '3')};
            case CRESCENT -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '2')};
            case LIGHTNING -> new AccentPoint[]{
                    new AccentPoint(0, 0, '3'), new AccentPoint(1, 1, '1')};
            case WEB -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(1, 0, '2'), new AccentPoint(0, 1, '2')};
            case SHIELD -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '1'),
                    new AccentPoint(0, 1, '1')};
            case CRACK -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(0, 1, '2')};
            case WING -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(1, 0, '3')};
            case BARB -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(1, 0, '1')};
            case INSECT -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '1'),
                    new AccentPoint(0, 1, '3')};
            case BROKEN_DOWN -> new AccentPoint[]{
                    new AccentPoint(0, 0, '2'), new AccentPoint(0, 1, '1')};
            case WISP -> new AccentPoint[]{
                    new AccentPoint(0, 0, '3'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(0, 2, '2')};
            case WIDE_EYE -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(2, 0, '1')};
            case WITHERED_BRANCH -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '2'),
                    new AccentPoint(2, 0, '1')};
            case SUN_RAYS -> new AccentPoint[]{
                    new AccentPoint(1, 0, '3'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1')};
            case CLOVER -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '1'),
                    new AccentPoint(0, 1, '3'), new AccentPoint(1, 1, '3')};
            case STAR -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '3'),
                    new AccentPoint(2, 0, '1')};
            case SPLATTER -> new AccentPoint[]{
                    new AccentPoint(0, 0, '2'), new AccentPoint(1, 1, '1')};
            case TREFOIL -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 0, '3'),
                    new AccentPoint(0, 1, '1')};
            case SHEEN_STREAK -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '2'),
                    new AccentPoint(2, 2, '1')};
            case CLAW -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(2, 2, '2')};
            case HOURGLASS -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(0, 1, '2'),
                    new AccentPoint(0, 2, '1')};
            case BUBBLE -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '3')};
            case ROOK -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(2, 0, '1'),
                    new AccentPoint(1, 1, '2')};
            case ANCHOR -> new AccentPoint[]{
                    new AccentPoint(1, 0, '1'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1'), new AccentPoint(1, 2, '2')};
            case CHAIN -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1'),
                    new AccentPoint(2, 0, '1')};
            case SNOWFLAKE -> new AccentPoint[]{
                    new AccentPoint(1, 0, '3'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1'), new AccentPoint(1, 2, '3')};
            case MAGNET -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(1, 1, '3')};
            case PRISM -> new AccentPoint[]{
                    new AccentPoint(1, 0, '3'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1')};
            case LANTERN -> new AccentPoint[]{
                    new AccentPoint(1, 0, '3'), new AccentPoint(0, 1, '1'),
                    new AccentPoint(2, 1, '1'), new AccentPoint(1, 2, '1')};
            case HORN -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(1, 1, '1')};
            case WAVE -> new AccentPoint[]{
                    new AccentPoint(0, 1, '1'), new AccentPoint(1, 0, '2'),
                    new AccentPoint(2, 1, '1')};
            case GEAR -> new AccentPoint[]{
                    new AccentPoint(0, 0, '1'), new AccentPoint(2, 0, '1'),
                    new AccentPoint(1, 1, '2'), new AccentPoint(1, 2, '1')};
        };
    }

    /**
     * REV 7 (modifier accent): overlays {@link #accentMotif} for {@code modifierFamily} onto both
     * frames of {@code rows} (a {@code String[2][8]}, either a glyph's own library frames or
     * already-mutated rows), trying each corner orientation with the full motif before shrinking
     * it, so the accent never collides with an existing opaque pixel and never pushes either
     * frame's coverage past {@code COVERAGE_MAX_PX}. Returns a new {@code String[2][8]}, or
     * {@code null} if the family has no motif or no placement fits even at the 2-point minimum --
     * callers must fall back to rendering the rows unmodified.
     *
     * <p>REV 10 (accent orientation mutation): {@code orientationOffset} rotates which entry of
     * {@link #ACCENT_ORIENTATIONS} is tried first (still trying every orientation before giving
     * up, just in a different starting order), so a per-effect mutation can steer an accent into
     * a different free corner without touching the collision/budget rules at all. {@code 0} is
     * today's fixed starting order, for every REV 7-era call site.
     */
    private static String[][] applyModifierAccent(String[][] rows, GlyphFamily modifierFamily,
                                                   int orientationOffset) {
        AccentPoint[] motif = accentMotif(modifierFamily);
        if (motif == null || motif.length == 0) {
            return null;
        }
        char[][] frame0 = toCharGrid(rows[0]);
        char[][] frame1 = toCharGrid(rows[1]);
        int opaque0 = countOpaque(rows[0]);
        int opaque1 = countOpaque(rows[1]);

        int orientationCount = ACCENT_ORIENTATIONS.length;
        int offset = ((orientationOffset % orientationCount) + orientationCount) % orientationCount;
        for (int rotation = 0; rotation < orientationCount; rotation++) {
            boolean[] orientation = ACCENT_ORIENTATIONS[(offset + rotation) % orientationCount];
            boolean flipX = orientation[0];
            boolean flipY = orientation[1];
            for (int length = motif.length; length >= 2; length--) {
                if (!accentFits(frame0, frame1, motif, length, flipX, flipY)) {
                    continue;
                }
                if (opaque0 + length > COVERAGE_MAX_PX || opaque1 + length > COVERAGE_MAX_PX) {
                    continue;
                }
                char[][] placed0 = copyGrid(frame0);
                char[][] placed1 = copyGrid(frame1);
                for (int index = 0; index < length; index++) {
                    AccentPoint point = motif[index];
                    int x = flipX ? SPRITE_SIZE - 1 - point.dx() : point.dx();
                    int y = flipY ? SPRITE_SIZE - 1 - point.dy() : point.dy();
                    placed0[y][x] = point.tone();
                    placed1[y][x] = point.tone();
                }
                return new String[][]{gridToRows(placed0), gridToRows(placed1)};
            }
        }
        return null;
    }

    /**
     * REV 10 (full-name consumption): applies EVERY family in {@code modifierFamilies} (already
     * in right-to-left priority order -- see {@link #keywordModifiers}) in turn, threading the
     * row-strings through so each accent sees the ones placed before it and shares the same
     * {@code COVERAGE_MAX_PX} budget and collision rule a single accent already enforced. A
     * family whose motif does not fit anywhere is simply omitted -- REV 7's single-accent
     * fallback, generalised -- so the caller never needs its own retry logic.
     */
    private static AppliedAccents applyModifierAccents(String[][] rows,
                                                        List<GlyphFamily> modifierFamilies,
                                                        int orientationOffset) {
        String[][] current = rows;
        List<GlyphFamily> applied = new ArrayList<>();
        for (GlyphFamily family : modifierFamilies) {
            String[][] candidate = applyModifierAccent(current, family, orientationOffset);
            if (candidate != null) {
                current = candidate;
                applied.add(family);
            }
        }
        return new AppliedAccents(current, applied);
    }

    private record AppliedAccents(String[][] rows, List<GlyphFamily> families) {}

    // ---------------------------------------------------------------------------------------
    // REV 10 -- structural mutation framework (Part B), mirroring swirl_gen.py's mutate_* family
    // byte-for-byte. A small set of composable transforms over the row-grid representation
    // shared by every glyph; no per-glyph special-casing lives here. Each mutator either returns
    // new, already-invariant-checked rows, or {@code null} when it cannot apply to THIS glyph (a
    // no-op like mirroring an already-symmetric silhouette, no eligible pixel, or the result would
    // breach coverage/frame-diff) -- {@link #applyVariation} treats {@code null} exactly like a
    // collision-blocked accent placement: skip it and try the next candidate kind.
    // ---------------------------------------------------------------------------------------

    /**
     * The five per-effect mutation kinds from the user's request. {@link #PRIMARY_MUTATION_KINDS}
     * (the first four) rotate per-effect via {@link #chooseMutationKinds} -- order is
     * load-bearing for determinism/parity, exactly like {@code GlyphFamily}'s declaration order.
     * {@code FRAME_STATE_VARIATION} only ever touches frame 1 (see {@link #mutateFrameState}), so
     * it is always tried last, after the four silhouette-visible kinds, rather than folding it
     * into the same rotation -- see {@link #chooseMutationKinds}.
     */
    private enum MutationKind {
        MIRROR_H, LIMB_OFFSET, STROKE_WEIGHT, ACCENT_ORIENTATION, FRAME_STATE_VARIATION
    }

    private static final MutationKind[] PRIMARY_MUTATION_KINDS = {
            MutationKind.MIRROR_H, MutationKind.LIMB_OFFSET, MutationKind.STROKE_WEIGHT,
            MutationKind.ACCENT_ORIENTATION,
    };

    private interface CellPredicate {
        boolean test(char[][] grid, int x, int y);
    }

    /** Every opaque-grid position satisfying {@code predicate}, in the same diagonal/row/column
     * order {@link #compareLightingOrder} already uses for the base renderer's own pixel picks. */
    private static List<Integer> sortedPositions(char[][] grid, CellPredicate predicate) {
        List<Integer> positions = new ArrayList<>();
        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                if (predicate.test(grid, x, y)) {
                    positions.add(y * SPRITE_SIZE + x);
                }
            }
        }
        positions.sort(NativeSwirlGenerator::compareLightingOrder);
        return positions;
    }

    /** Count of orthogonally-adjacent opaque cells -- 0-1 marks a "limb tip"/isolated dot rather
     * than a structurally load-bearing interior pixel. */
    private static int degree(char[][] grid, int x, int y) {
        int count = 0;
        for (int[] direction : NEIGHBOUR_DIRECTIONS) {
            int nx = x + direction[0];
            int ny = y + direction[1];
            if (nx >= 0 && nx < SPRITE_SIZE && ny >= 0 && ny < SPRITE_SIZE && grid[ny][nx] != '.') {
                count++;
            }
        }
        return count;
    }

    private static final int[][] NEIGHBOUR_DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static int toneCount(char[][] grid, char tone) {
        int count = 0;
        for (char[] row : grid) {
            for (char cell : row) {
                if (cell == tone) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int framesChanged(String[][] rows) {
        int changed = 0;
        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                if (rows[0][y].charAt(x) != rows[1][y].charAt(x)) {
                    changed++;
                }
            }
        }
        return changed;
    }

    /**
     * The same per-glyph contract {@link #runGoldenAssertions} enforces on the hand-authored
     * library (binary tone alphabet, 6-26px coverage, all three tones present, &gt;=4px frame
     * change) -- reused here as {@link #applyVariation}'s safety net so a mutation bug can degrade
     * to "skip the mutation", never to invariant-breaking output.
     */
    private static boolean validRows(String[][] rows) {
        if (rows.length != FRAME_COUNT) {
            return false;
        }
        for (String[] frame : rows) {
            if (frame.length != SPRITE_SIZE) {
                return false;
            }
            int opaque = 0;
            int[] toneCounts = new int[4];
            for (String row : frame) {
                if (row.length() != SPRITE_SIZE) {
                    return false;
                }
                for (int x = 0; x < row.length(); x++) {
                    char character = row.charAt(x);
                    switch (character) {
                        case '.' -> { }
                        case '1' -> { opaque++; toneCounts[1]++; }
                        case '2' -> { opaque++; toneCounts[2]++; }
                        case '3' -> { opaque++; toneCounts[3]++; }
                        default -> { return false; }
                    }
                }
            }
            if (opaque < COVERAGE_MIN_PX || opaque > COVERAGE_MAX_PX) {
                return false;
            }
            if (toneCounts[1] < 1 || toneCounts[2] < 1 || toneCounts[3] < 1) {
                return false;
            }
        }
        return framesChanged(rows) >= 4;
    }

    /** Horizontal mirror of both frames together (so the frame-to-frame diff count is unchanged
     * -- mirroring is a bijection applied identically to both). Inapplicable ({@code null}) when
     * the glyph is already horizontally symmetric, since that would be a pixel-for-pixel no-op. */
    private static String[][] mutateMirrorH(String[][] rows, long seed) {
        String[] mirrored0 = mirrorRows(rows[0]);
        String[] mirrored1 = mirrorRows(rows[1]);
        if (Arrays.equals(mirrored0, rows[0]) && Arrays.equals(mirrored1, rows[1])) {
            return null;
        }
        return new String[][]{mirrored0, mirrored1};
    }

    private static String[] mirrorRows(String[] frame) {
        String[] mirrored = new String[frame.length];
        for (int y = 0; y < frame.length; y++) {
            mirrored[y] = new StringBuilder(frame[y]).reverse().toString();
        }
        return mirrored;
    }

    /**
     * Shifts one limb-tip/isolated pixel (degree &lt;= 1) by exactly one cell, preserving
     * coverage and every tone count exactly (it is the same pixel, relocated). Always targets
     * frame 0 -- the base silhouette -- so this mutation's effect is visible on the frame the
     * "pixels changed vs base" measurement is taken on; {@link #mutateFrameState} is the dedicated
     * mechanism for varying frame 1's relationship to frame 0. {@code directionBias} (REV 10c icon
     * modulation: a "wide" icon) tries the horizontal directions before the vertical ones.
     */
    private static String[][] mutateLimbOffset(String[][] rows, long seed, boolean wideBias) {
        char[][] grid = toCharGrid(rows[0]);
        List<Integer> candidates = sortedPositions(
                grid, (g, x, y) -> g[y][x] != '.' && degree(g, x, y) <= 1);
        if (candidates.isEmpty()) {
            return null;
        }
        int[][] directions = wideBias
                ? new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}
                : new int[][]{{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
        int index = candidates.get((int) (seed % candidates.size()));
        int x = index % SPRITE_SIZE;
        int y = index / SPRITE_SIZE;
        char tone = grid[y][x];
        for (int step = 0; step < directions.length; step++) {
            int[] direction = directions[(int) ((seed + step) % directions.length)];
            int nx = x + direction[0];
            int ny = y + direction[1];
            if (nx < 0 || nx >= SPRITE_SIZE || ny < 0 || ny >= SPRITE_SIZE || grid[ny][nx] != '.') {
                continue;
            }
            char[][] candidateGrid = copyGrid(grid);
            candidateGrid[y][x] = '.';
            candidateGrid[ny][nx] = tone;
            String[][] newRows = {rows[0], rows[1]};
            newRows[0] = gridToRows(candidateGrid);
            if (validRows(newRows)) {
                return newRows;
            }
        }
        return null;
    }

    /**
     * Adds or removes exactly one pixel -- "thicken" grows the outline by one cell touching an
     * existing opaque pixel (or, when {@code scattered} -- REV 10c, a "scattered" icon -- an
     * isolated cell with no opaque neighbour at all, i.e. a scatter mote), "thin" removes one
     * non-tip outline ('1') pixel. Never removes the last pixel of any tone or breaches the
     * coverage band. Always targets frame 0 (see {@link #mutateLimbOffset}'s note on why).
     * {@code preferThicker} (REV 10c: a "dense" icon) tries thicken first.
     */
    private static String[][] mutateStrokeWeight(String[][] rows, long seed, boolean preferThicker,
                                                  boolean scattered) {
        char[][] grid = toCharGrid(rows[0]);
        int opaque = countOpaque(rows[0]);
        boolean thickenFirst = preferThicker || (seed % 2 == 0);
        boolean[] order = {thickenFirst, !thickenFirst};
        for (boolean thicken : order) {
            char[][] candidateGrid;
            if (thicken) {
                if (opaque + 1 > COVERAGE_MAX_PX) {
                    continue;
                }
                List<Integer> candidates = scattered
                        ? sortedPositions(grid, (g, x, y) -> g[y][x] == '.' && degree(g, x, y) == 0)
                        : sortedPositions(grid, (g, x, y) -> g[y][x] == '.' && degree(g, x, y) >= 1);
                if (candidates.isEmpty()) {
                    continue;
                }
                int index = candidates.get((int) (seed % candidates.size()));
                int x = index % SPRITE_SIZE;
                int y = index / SPRITE_SIZE;
                char tone = '1';
                for (int[] direction : NEIGHBOUR_DIRECTIONS) {
                    int nx = x + direction[0];
                    int ny = y + direction[1];
                    if (nx >= 0 && nx < SPRITE_SIZE && ny >= 0 && ny < SPRITE_SIZE
                            && grid[ny][nx] != '.') {
                        tone = grid[ny][nx];
                        break;
                    }
                }
                candidateGrid = copyGrid(grid);
                candidateGrid[y][x] = tone;
            } else {
                if (opaque - 1 < COVERAGE_MIN_PX) {
                    continue;
                }
                List<Integer> candidates = sortedPositions(
                        grid, (g, x, y) -> g[y][x] == '1' && degree(g, x, y) >= 2);
                if (candidates.isEmpty() || toneCount(grid, '1') <= 1) {
                    continue;
                }
                int index = candidates.get((int) (seed % candidates.size()));
                candidateGrid = copyGrid(grid);
                candidateGrid[index / SPRITE_SIZE][index % SPRITE_SIZE] = '.';
            }
            String[][] newRows = {gridToRows(candidateGrid), rows[1]};
            if (validRows(newRows)) {
                return newRows;
            }
        }
        return null;
    }

    /**
     * REV 10 frame-2 state-change variation: converts one pixel that is currently OPAQUE AND
     * IDENTICAL in both frames (i.e. not part of today's animation at all) into a new
     * state-change point by clearing it in frame 2 alone. Only ever ADDS a differing position, so
     * the &gt;=4px frame-diff floor can only rise, never fall, under this mutation.
     */
    private static String[][] mutateFrameState(String[][] rows, long seed) {
        char[][] grid0 = toCharGrid(rows[0]);
        char[][] grid1 = toCharGrid(rows[1]);
        List<Integer> candidates = sortedPositions(
                grid0, (g, x, y) -> g[y][x] == grid1[y][x] && g[y][x] != '.');
        if (candidates.isEmpty() || countOpaque(rows[1]) - 1 < COVERAGE_MIN_PX) {
            return null;
        }
        for (int step = 0; step < candidates.size(); step++) {
            int index = candidates.get((int) ((seed + step) % candidates.size()));
            int x = index % SPRITE_SIZE;
            int y = index / SPRITE_SIZE;
            if (toneCount(grid1, grid1[y][x]) <= 1) {
                continue;
            }
            char[][] candidateGrid1 = copyGrid(grid1);
            candidateGrid1[y][x] = '.';
            String[][] newRows = {rows[0], gridToRows(candidateGrid1)};
            if (validRows(newRows)) {
                return newRows;
            }
        }
        return null;
    }

    private static String[][] applyStructuralMutation(MutationKind kind, String[][] rows,
                                                       long seed, IconFeatures iconFeatures) {
        return switch (kind) {
            case MIRROR_H -> mutateMirrorH(rows, seed);
            case LIMB_OFFSET -> mutateLimbOffset(rows, seed, iconFeatures != null && iconFeatures.wide());
            case STROKE_WEIGHT -> mutateStrokeWeight(rows, seed,
                    iconFeatures != null && iconFeatures.dense(),
                    iconFeatures != null && iconFeatures.scattered());
            case FRAME_STATE_VARIATION -> mutateFrameState(rows, seed);
            case ACCENT_ORIENTATION -> throw new IllegalArgumentException(
                    "accent_orientation has no grid transform -- resolved separately");
        };
    }

    /**
     * REV 10: 1-3 mutations per effect ({@code targetCount}), chosen deterministically from
     * {@code seed} alone -- the SAME {@link #crc32(String)} seed used for glyph/variant/accent
     * selection, so any token that maps to no keyword family at all still shapes the outcome
     * instead of being silently discarded.
     *
     * <p>{@code ordered} rotates {@link #PRIMARY_MUTATION_KINDS} to start at a seed-chosen
     * offset -- the exact {@link #pickUnusedVariant} idiom this file already uses for glyph
     * variants -- with {@code FRAME_STATE_VARIATION} always appended last. That kind only ever
     * touches frame 1, so it can never, by itself, make frame 0 visibly differ from the library
     * base glyph; trying it last means it only ever fills a mutation slot the four
     * silhouette-visible kinds could not.
     */
    private static MutationSelection chooseMutationKinds(long seed) {
        int targetCount = 1 + (int) (seed % 3);
        int primaryCount = PRIMARY_MUTATION_KINDS.length;
        int offset = (int) ((seed % primaryCount));
        MutationKind[] ordered = new MutationKind[primaryCount + 1];
        for (int index = 0; index < primaryCount; index++) {
            ordered[index] = PRIMARY_MUTATION_KINDS[(offset + index) % primaryCount];
        }
        ordered[primaryCount] = MutationKind.FRAME_STATE_VARIATION;
        return new MutationSelection(ordered, targetCount);
    }

    private record MutationSelection(MutationKind[] ordered, int targetCount) {}

    /**
     * REV 10 entry point tying Parts A-C together for one effect's final row-strings.
     *
     * <p>Part A: every family in {@code modifierFamilies} (right-to-left priority order from
     * {@link #keywordModifiers}) may contribute its accent, budget-capped exactly as a single
     * REV 7 accent already was ({@link #applyModifierAccents}).
     *
     * <p>Part B: 1-3 structural mutations chosen from {@link #crc32(String)} of the effect id
     * (see {@link #chooseMutationKinds}), applied in rotation order; an inapplicable kind is
     * skipped in favour of the next untried one so the same seed always tries the same kinds in
     * the same order and a sparse glyph is not left unmutated just because its first pick didn't
     * fit. {@code ACCENT_ORIENTATION} has no grid transform of its own -- when chosen, it
     * re-places Part A's accents with an alternate {@link #ACCENT_ORIENTATIONS} starting corner
     * BEFORE any grid-transform mutation runs (accent placement must settle once, up front, since
     * a later mutation reasons about whatever pixels already exist).
     *
     * <p>Part C: {@code iconFeatures} (see {@link #analyzeIconFeatures} -- coarse bounding-box
     * aspect/fill/cluster measurements only, never the icon's own pixels) nudges which
     * structural-mutation options are preferred; effects with no staged icon pass {@code null}
     * and mutate from the effect id alone.
     *
     * <p>A final {@link #validRows} check is the safety net: if the composed result would somehow
     * breach coverage/tone/frame-diff, this degrades to the accent-only rows, then to
     * {@code baseRows} unmodified, rather than ever shipping invalid output.
     */
    private static VariationResult applyVariation(String effectId, String[][] baseRows,
                                                   List<GlyphFamily> modifierFamilies,
                                                   IconFeatures iconFeatures) {
        long seed = crc32(effectId);
        MutationSelection selection = chooseMutationKinds(seed);
        MutationKind[] orderedKinds = selection.ordered();
        int targetCount = selection.targetCount();
        List<MutationKind> applied = new ArrayList<>();

        int orientationOffset = 0;
        boolean accentOrientationEligible = false;
        for (int index = 0; index < targetCount && index < orderedKinds.length; index++) {
            if (orderedKinds[index] == MutationKind.ACCENT_ORIENTATION) {
                accentOrientationEligible = true;
            }
        }
        if (!modifierFamilies.isEmpty() && accentOrientationEligible) {
            int alternateOffset = 1 + (int) (seed % (ACCENT_ORIENTATIONS.length - 1));
            AppliedAccents defaultAccents = applyModifierAccents(baseRows, modifierFamilies, 0);
            AppliedAccents alternateAccents =
                    applyModifierAccents(baseRows, modifierFamilies, alternateOffset);
            if (!rowsEqual(alternateAccents.rows(), defaultAccents.rows())
                    && validRows(alternateAccents.rows())) {
                orientationOffset = alternateOffset;
                applied.add(MutationKind.ACCENT_ORIENTATION);
            }
        }

        AppliedAccents accented = applyModifierAccents(baseRows, modifierFamilies, orientationOffset);
        String[][] currentRows = accented.rows();
        List<GlyphFamily> accentFamilies = accented.families();

        for (MutationKind kind : orderedKinds) {
            if (applied.size() >= targetCount) {
                break;
            }
            if (kind == MutationKind.ACCENT_ORIENTATION || applied.contains(kind)) {
                continue;
            }
            String[][] candidate = applyStructuralMutation(kind, currentRows, seed, iconFeatures);
            if (candidate == null) {
                continue;
            }
            currentRows = candidate;
            applied.add(kind);
        }

        if (!validRows(currentRows)) {
            accented = applyModifierAccents(baseRows, modifierFamilies, 0);
            currentRows = accented.rows();
            accentFamilies = accented.families();
            applied = List.of();
            if (!validRows(currentRows)) {
                currentRows = baseRows;
                accentFamilies = List.of();
            }
        }

        return new VariationResult(currentRows, List.copyOf(applied), accentFamilies);
    }

    private static boolean rowsEqual(String[][] first, String[][] second) {
        return Arrays.equals(first[0], second[0]) && Arrays.equals(first[1], second[1]);
    }

    private record VariationResult(String[][] rows, List<MutationKind> mutationsApplied,
                                   List<GlyphFamily> accentFamiliesApplied) {}

    /**
     * REV 10 (icon-feature modulation, Part C): coarse, deterministic nudges only -- reuses
     * {@link #analyzeIcon}'s existing measurements/thresholds so an icon classifying as
     * "wide-flat" or "scattered" for icon-form fallback purposes triggers the same intuition here.
     * Returns {@code null} when no icon is staged or it fails to analyze; every caller treats
     * {@code null} as "no nudge" so an effect with no icon still renders correctly, seeded from
     * its name alone. Cache correctness needs no new field for this: the manifest already keys
     * each effect's cached art on {@code iconFingerprint} (an icon change already regenerates) and
     * the effect id it is generated under cannot change post-hoc, so whatever this returns is
     * already covered.
     */
    private static IconFeatures analyzeIconFeatures(Path iconPath) {
        if (iconPath == null) {
            return null;
        }
        try {
            IconAnalysis analysis = analyzeIcon(iconPath);
            return new IconFeatures(
                    analysis.aspectRatio() >= FORM_WIDE_ASPECT,
                    analysis.formClass() == FormClass.SCATTERED,
                    analysis.fillRatio() >= ICON_DENSE_FILL_RATIO);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private record IconFeatures(boolean wide, boolean scattered, boolean dense) {}

    private static boolean accentFits(char[][] frame0, char[][] frame1, AccentPoint[] motif,
                                      int length, boolean flipX, boolean flipY) {
        for (int index = 0; index < length; index++) {
            AccentPoint point = motif[index];
            int x = flipX ? SPRITE_SIZE - 1 - point.dx() : point.dx();
            int y = flipY ? SPRITE_SIZE - 1 - point.dy() : point.dy();
            if (frame0[y][x] != '.' || frame1[y][x] != '.') {
                return false;
            }
        }
        return true;
    }

    private static char[][] toCharGrid(String[] rows) {
        char[][] grid = new char[SPRITE_SIZE][SPRITE_SIZE];
        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                grid[y][x] = rows[y].charAt(x);
            }
        }
        return grid;
    }

    private static char[][] copyGrid(char[][] grid) {
        char[][] copy = new char[grid.length][];
        for (int y = 0; y < grid.length; y++) {
            copy[y] = grid[y].clone();
        }
        return copy;
    }

    private static String[] gridToRows(char[][] grid) {
        String[] rows = new String[grid.length];
        for (int y = 0; y < grid.length; y++) {
            rows[y] = new String(grid[y]);
        }
        return rows;
    }

    private static int countOpaque(String[] rows) {
        int count = 0;
        for (String row : rows) {
            for (int x = 0; x < row.length(); x++) {
                if (row.charAt(x) != '.') {
                    count++;
                }
            }
        }
        return count;
    }

    private static IconAnalysis analyzeIcon(Path iconPath) throws IOException {
        try (InputStream input = Files.newInputStream(iconPath);
             NativeImage image = NativeImage.read(input)) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width <= 0 || height <= 0 || (long) width * height > 512L * 512L) {
                throw new IOException("Icon dimensions are invalid");
            }

            boolean[] opaque = new boolean[width * height];
            int left = width;
            int top = height;
            int right = -1;
            int bottom = -1;
            int opaqueCount = 0;
            double sumX = 0.0;
            double sumY = 0.0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean isOpaque =
                            ((image.getPixelRGBA(x, y) >>> 24) & 0xFF) > TRIM_ALPHA_THRESHOLD;
                    opaque[y * width + x] = isOpaque;
                    if (isOpaque) {
                        opaqueCount++;
                        sumX += x;
                        sumY += y;
                        left = Math.min(left, x);
                        top = Math.min(top, y);
                        right = Math.max(right, x);
                        bottom = Math.max(bottom, y);
                    }
                }
            }
            if (opaqueCount < 4) {
                throw new IOException("Icon has fewer than four opaque pixels");
            }

            int boundsWidth = right - left + 1;
            int boundsHeight = bottom - top + 1;
            int boundsArea = boundsWidth * boundsHeight;
            double aspectRatio = boundsWidth / (double) boundsHeight;
            double fillRatio = opaqueCount / (double) boundsArea;
            double centreX = (left + right) / 2.0;
            double centreY = (top + bottom) / 2.0;
            double centreOffset = Math.hypot(
                    sumX / opaqueCount - centreX,
                    sumY / opaqueCount - centreY) / Math.max(boundsWidth, boundsHeight);

            int symmetryMismatches = 0;
            boolean centreOpaque = false;
            for (int y = top; y <= bottom; y++) {
                for (int x = left; x <= right; x++) {
                    boolean pixel = opaque[y * width + x];
                    boolean opposite =
                            opaque[(top + bottom - y) * width + (left + right - x)];
                    if (pixel != opposite) {
                        symmetryMismatches++;
                    }
                    if (Math.abs(x - centreX) <= 0.5 && Math.abs(y - centreY) <= 0.5
                            && pixel) {
                        centreOpaque = true;
                    }
                }
            }
            double radialMismatch = symmetryMismatches / (double) boundsArea;
            boolean radialSymmetry = radialMismatch <= FORM_RADIAL_MISMATCH_MAX;
            int clusterCount = countClusters(opaque, width, height);
            boolean centreClear = !centreOpaque;

            FormClass formClass;
            if (clusterCount >= 3
                    || (clusterCount > 1 && fillRatio < FORM_SCATTERED_FILL)) {
                formClass = FormClass.SCATTERED;
            } else if (aspectRatio >= FORM_WIDE_ASPECT) {
                formClass = FormClass.WIDE_FLAT;
            } else if (aspectRatio <= FORM_TALL_ASPECT) {
                formClass = FormClass.TALL_THIN;
            } else if (radialSymmetry && centreClear && fillRatio <= FORM_RING_MAX_FILL) {
                formClass = FormClass.RING_LIKE;
            } else if (fillRatio <= FORM_CROSS_MAX_FILL
                    && (radialSymmetry || centreOffset <= FORM_CENTERED_OFFSET_MAX)) {
                formClass = FormClass.CROSS_LIKE;
            } else {
                formClass = FormClass.ROUND_SOLID;
            }

            return new IconAnalysis(
                    left, top, right, bottom,
                    aspectRatio, fillRatio, centreOffset,
                    clusterCount, radialSymmetry, centreClear, formClass);
        }
    }

    private static int countClusters(boolean[] opaque, int width, int height) {
        boolean[] visited = new boolean[opaque.length];
        ArrayDeque<Integer> pending = new ArrayDeque<>();
        int clusters = 0;
        for (int start = 0; start < opaque.length; start++) {
            if (!opaque[start] || visited[start]) {
                continue;
            }
            clusters++;
            visited[start] = true;
            pending.add(start);
            while (!pending.isEmpty()) {
                int index = pending.removeFirst();
                int x = index % width;
                int y = index / width;
                if (x > 0) {
                    enqueue(index - 1, opaque, visited, pending);
                }
                if (x + 1 < width) {
                    enqueue(index + 1, opaque, visited, pending);
                }
                if (y > 0) {
                    enqueue(index - width, opaque, visited, pending);
                }
                if (y + 1 < height) {
                    enqueue(index + width, opaque, visited, pending);
                }
            }
        }
        return clusters;
    }

    private static void enqueue(int index, boolean[] opaque, boolean[] visited,
                                ArrayDeque<Integer> pending) {
        if (opaque[index] && !visited[index]) {
            visited[index] = true;
            pending.add(index);
        }
    }

    private static GlyphFamily[] familiesFor(FormClass formClass) {
        return switch (formClass) {
            case ROUND_SOLID ->
                    new GlyphFamily[]{GlyphFamily.HEART, GlyphFamily.BROKEN_HEART,
                            GlyphFamily.SKULL, GlyphFamily.SHIELD, GlyphFamily.WIDE_EYE,
                            GlyphFamily.CLOVER, GlyphFamily.TREFOIL, GlyphFamily.LANTERN};
            case TALL_THIN ->
                    new GlyphFamily[]{GlyphFamily.FLAME, GlyphFamily.DROPLET,
                            GlyphFamily.LIGHTNING, GlyphFamily.BARB, GlyphFamily.WISP,
                            GlyphFamily.WITHERED_BRANCH, GlyphFamily.HOURGLASS,
                            GlyphFamily.ROOK, GlyphFamily.ANCHOR, GlyphFamily.HORN};
            case WIDE_FLAT ->
                    new GlyphFamily[]{GlyphFamily.ARROW, GlyphFamily.CHEVRONS, GlyphFamily.WING,
                            GlyphFamily.SHEEN_STREAK, GlyphFamily.CLAW, GlyphFamily.MAGNET,
                            GlyphFamily.PRISM};
            case CROSS_LIKE ->
                    new GlyphFamily[]{GlyphFamily.SPARKLE, GlyphFamily.ASTERISK,
                            GlyphFamily.CRACK, GlyphFamily.SUN_RAYS, GlyphFamily.STAR,
                            GlyphFamily.SNOWFLAKE};
            case SCATTERED ->
                    new GlyphFamily[]{GlyphFamily.SPLASH, GlyphFamily.WEB,
                            GlyphFamily.SPLATTER, GlyphFamily.CHAIN, GlyphFamily.WAVE};
            case RING_LIKE ->
                    new GlyphFamily[]{GlyphFamily.SPIRAL, GlyphFamily.RING,
                            GlyphFamily.EYE, GlyphFamily.CRESCENT, GlyphFamily.BUBBLE,
                            GlyphFamily.GEAR};
        };
    }

    private static Glyph selectVariant(GlyphFamily family, long seed) {
        Glyph[] variants = variantsFor(family);
        return variants[(int) (seed % variants.length)];
    }

    private static Glyph[] variantsFor(GlyphFamily family) {
        return switch (family) {
            case ARROW -> new Glyph[]{Glyph.ARROW};
            case CHEVRONS -> new Glyph[]{Glyph.CHEVRONS};
            case HEART -> new Glyph[]{Glyph.HEART};
            case BROKEN_HEART -> new Glyph[]{Glyph.BROKEN_HEART};
            case SKULL -> new Glyph[]{
                    Glyph.SKULL, Glyph.SKULL_HORNED, Glyph.SKULL_CRACKED, Glyph.SKULL_HOLLOW};
            case FLAME -> new Glyph[]{Glyph.FLAME};
            case DROPLET -> new Glyph[]{
                    Glyph.DROPLET, Glyph.DROPLET_DOUBLE,
                    Glyph.DROPLET_POISON, Glyph.DROPLET_SPLIT};
            case SPLASH -> new Glyph[]{Glyph.SPLASH};
            case SPARKLE -> new Glyph[]{
                    Glyph.SPARKLE, Glyph.SPARKLE_DIAMOND,
                    Glyph.SPARKLE_COMET, Glyph.SPARKLE_CLUSTER};
            case ASTERISK -> new Glyph[]{Glyph.ASTERISK};
            case SPIRAL -> new Glyph[]{Glyph.SPIRAL};
            case RING -> new Glyph[]{Glyph.RING};
            case EYE -> new Glyph[]{Glyph.EYE, Glyph.EYE_NARROW};
            case CRESCENT -> new Glyph[]{Glyph.CRESCENT};
            case LIGHTNING -> new Glyph[]{Glyph.LIGHTNING};
            case WEB -> new Glyph[]{
                    Glyph.WEB, Glyph.WEB_FUNNEL, Glyph.WEB_TANGLED, Glyph.WEB_STRAND};
            case SHIELD -> new Glyph[]{Glyph.SHIELD, Glyph.SHIELD_CROSS};
            case CRACK -> new Glyph[]{Glyph.CRACK};
            case WING -> new Glyph[]{Glyph.WING};
            case BARB -> new Glyph[]{Glyph.BARB};
            case INSECT -> new Glyph[]{Glyph.INSECT};
            case BROKEN_DOWN -> new Glyph[]{Glyph.BROKEN_DOWN};
            case WISP -> new Glyph[]{Glyph.WISP};
            case WIDE_EYE -> new Glyph[]{Glyph.WIDE_EYE};
            case WITHERED_BRANCH -> new Glyph[]{Glyph.WITHERED_BRANCH};
            case SUN_RAYS -> new Glyph[]{Glyph.SUN_RAYS};
            case CLOVER -> new Glyph[]{Glyph.CLOVER};
            case STAR -> new Glyph[]{Glyph.STAR};
            case SPLATTER -> new Glyph[]{Glyph.SPLATTER};
            case TREFOIL -> new Glyph[]{Glyph.TREFOIL};
            case SHEEN_STREAK -> new Glyph[]{Glyph.SHEEN_STREAK};
            case CLAW -> new Glyph[]{Glyph.CLAW};
            case HOURGLASS -> new Glyph[]{Glyph.HOURGLASS};
            case BUBBLE -> new Glyph[]{Glyph.BUBBLE};
            case ROOK -> new Glyph[]{Glyph.ROOK};
            case ANCHOR -> new Glyph[]{Glyph.ANCHOR};
            case CHAIN -> new Glyph[]{Glyph.CHAIN};
            case SNOWFLAKE -> new Glyph[]{Glyph.SNOWFLAKE};
            case MAGNET -> new Glyph[]{Glyph.MAGNET};
            case PRISM -> new Glyph[]{Glyph.PRISM};
            case LANTERN -> new Glyph[]{Glyph.LANTERN};
            case HORN -> new Glyph[]{Glyph.HORN};
            case WAVE -> new Glyph[]{Glyph.WAVE};
            case GEAR -> new Glyph[]{Glyph.GEAR};
        };
    }

    private static SourceDecision toDecision(Selection selection, boolean modifierApplied) {
        IconAnalysis icon = selection.iconAnalysis();
        return new SourceDecision(
                selection.sourceKind(),
                icon == null ? -1 : icon.left(),
                icon == null ? -1 : icon.top(),
                icon == null ? -1 : icon.right(),
                icon == null ? -1 : icon.bottom(),
                selection.glyph().serializedName,
                selection.selectionRule(),
                icon == null ? "none" : icon.formClass().serializedName,
                icon == null ? 0.0 : icon.aspectRatio(),
                icon == null ? 0.0 : icon.fillRatio(),
                icon == null ? 0.0 : icon.centreOffset(),
                icon == null ? 0 : icon.clusterCount(),
                icon != null && icon.radialSymmetry(),
                icon != null && icon.centreClear(),
                selection.modifierToken(),
                selection.modifierFamily() == null ? null : familyName(selection.modifierFamily()),
                modifierApplied);
    }

    private static NativeImage imageFromAbgr(int[] pixels) {
        NativeImage image = new NativeImage(SPRITE_SIZE, SPRITE_SIZE, true);
        for (int y = 0; y < SPRITE_SIZE; y++) {
            for (int x = 0; x < SPRITE_SIZE; x++) {
                image.setPixelRGBA(x, y, pixels[y * SPRITE_SIZE + x]);
            }
        }
        return image;
    }

    private static void writeFrameAtomically(Path effectDir, String safeKey, int frame,
                                             NativeImage image) throws IOException {
        Path target = effectDir.resolve(frame + ".png");
        Path temp = Files.createTempFile(effectDir, safeKey + "_" + frame + "_", ".png.tmp");
        try {
            image.writeToFile(temp);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static long crc32(String effectId) {
        CRC32 crc = new CRC32();
        crc.update(effectId.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }

    private static Hsl rgbToHsl(int rgb) {
        double red = ((rgb >> 16) & 0xFF) / 255.0;
        double green = ((rgb >> 8) & 0xFF) / 255.0;
        double blue = (rgb & 0xFF) / 255.0;
        double maximum = Math.max(red, Math.max(green, blue));
        double minimum = Math.min(red, Math.min(green, blue));
        double delta = maximum - minimum;
        double lightness = (maximum + minimum) / 2.0;
        if (delta <= 1.0e-9) {
            return new Hsl(0.0, 0.0, lightness);
        }

        double saturation = delta / (1.0 - Math.abs(2.0 * lightness - 1.0));
        double hue;
        if (maximum == red) {
            hue = 60.0 * (((green - blue) / delta) % 6.0);
        } else if (maximum == green) {
            hue = 60.0 * ((blue - red) / delta + 2.0);
        } else {
            hue = 60.0 * ((red - green) / delta + 4.0);
        }
        return new Hsl(normalizeHue(hue), saturation, lightness);
    }

    private static int packHsl(double hue, double saturation, double lightness) {
        Rgb rgb = hslToRgb(normalizeHue(hue), saturation, lightness);
        return packAbgr(255,
                channel(rgb.red() * 255.0),
                channel(rgb.green() * 255.0),
                channel(rgb.blue() * 255.0));
    }

    private static Rgb hslToRgb(double hue, double saturation, double lightness) {
        if (saturation <= 1.0e-9) {
            return new Rgb(lightness, lightness, lightness);
        }
        double normalizedHue = hue / 360.0;
        double q = lightness < 0.5
                ? lightness * (1.0 + saturation)
                : lightness + saturation - lightness * saturation;
        double p = 2.0 * lightness - q;
        return new Rgb(
                hueChannel(p, q, normalizedHue + 1.0 / 3.0),
                hueChannel(p, q, normalizedHue),
                hueChannel(p, q, normalizedHue - 1.0 / 3.0));
    }

    private static double hueChannel(double p, double q, double hue) {
        double wrapped = hue;
        if (wrapped < 0.0) {
            wrapped += 1.0;
        } else if (wrapped > 1.0) {
            wrapped -= 1.0;
        }
        if (wrapped < 1.0 / 6.0) {
            return p + (q - p) * 6.0 * wrapped;
        }
        if (wrapped < 1.0 / 2.0) {
            return q;
        }
        if (wrapped < 2.0 / 3.0) {
            return p + (q - p) * (2.0 / 3.0 - wrapped) * 6.0;
        }
        return p;
    }

    private static double normalizeHue(double hue) {
        double normalized = hue % 360.0;
        return normalized < 0.0 ? normalized + 360.0 : normalized;
    }

    private static int channel(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }

    private static int packAbgr(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (blue << 16) | (green << 8) | red;
    }

    private static void runGoldenAssertions() {
        // REV 7 (head-noun-first): the head token is now the RIGHTMOST dictionary hit, so every
        // multi-token case below that used to report an earlier/leading token now reports the
        // head noun instead -- the family only changes when the old leading word and the new
        // head word belong to different families (lava_vision, tigers_blessing,
        // poison_resistance).
        if (ART_SPEC_VERSION != 12 || FRAME_COUNT != 2 || CYCLE_TICKS != 16
                || SPRITE_SIZE != 8
                || crc32("alexsmobs:earthquake") != 0x2EBB_7CC9L
                || Glyph.values().length != 58
                || GlyphFamily.values().length != 44
                || !keywordGlyph("alexsmobs:fleet_footed").keyword().equals("footed")
                || keywordGlyph("alexsmobs:fleet_footed").family() != GlyphFamily.ARROW
                || keywordGlyph("alexsmobs:earthquake").family() != GlyphFamily.CRACK
                || !keywordGlyph("alexsmobs:bug_pheromones").keyword().equals("pheromones")
                || keywordGlyph("alexsmobs:bug_pheromones").family() != GlyphFamily.INSECT
                || keywordGlyph("alexsmobs:power_down").family() != GlyphFamily.BROKEN_DOWN
                || keywordGlyph("alexsmobs:soulsteal").family() != GlyphFamily.WISP
                || keywordGlyph("alexsmobs:fear").family() != GlyphFamily.WIDE_EYE
                || keywordGlyph("alexsmobs:sunbird_blessing").family() != GlyphFamily.SUN_RAYS
                || !keywordGlyph("alexsmobs:tigers_blessing").keyword().equals("blessing")
                || keywordGlyph("alexsmobs:tigers_blessing").family() != GlyphFamily.SUN_RAYS
                || !keywordGlyph("alexsmobs:poison_resistance").keyword().equals("resistance")
                || keywordGlyph("alexsmobs:poison_resistance").family() != GlyphFamily.SHIELD
                || keywordGlyph("alexsmobs:exsanguination").family() != GlyphFamily.SPLATTER
                || keywordGlyph("alexsmobs:oiled").family() != GlyphFamily.SHEEN_STREAK
                // The headline diagnosed case: "lava_vision" must resolve to the VISION head
                // (eye), not the leading "lava" token (flame) -- "lava" surfaces instead as the
                // modifier accent.
                || keywordGlyph("alexsmobs:lava_vision").family() != GlyphFamily.EYE
                || !keywordGlyph("alexsmobs:lava_vision").keyword().equals("vision")
                || keywordModifier("alexsmobs:lava_vision", "vision", GlyphFamily.EYE) == null
                || keywordModifier("alexsmobs:lava_vision", "vision", GlyphFamily.EYE).family()
                        != GlyphFamily.FLAME
                // Fallback-when-unmapped: an unmapped LAST token must not swallow an earlier
                // mapped one.
                || !keywordGlyph("test:unknownword_bug").keyword().equals("bug")
                || keywordGlyph("test:unknownword_bug").family() != GlyphFamily.INSECT
                // Same-family modifiers (both tokens resolve to the SAME family) contribute no
                // accent.
                || keywordModifier("alexsmobs:bug_pheromones", "pheromones", GlyphFamily.INSECT)
                        != null
                || keywordModifier("alexsmobs:earthquake", "earthquake", GlyphFamily.CRACK)
                        != null
                // A genuine two-family compound still produces a modifier even though the head
                // changed.
                || keywordModifier("alexsmobs:tigers_blessing", "blessing", GlyphFamily.SUN_RAYS)
                        == null
                || keywordModifier("alexsmobs:tigers_blessing", "blessing", GlyphFamily.SUN_RAYS)
                        .family() != GlyphFamily.CLAW
                // REV 7 (richer vocabulary): spot-check a few of the new concepts, including the
                // user's own "stabilize" -> rook example.
                || keywordGlyph("test:stabilize").family() != GlyphFamily.ROOK
                || keywordGlyph("test:overencumbered").family() != GlyphFamily.ANCHOR
                || keywordGlyph("test:frosted").family() != GlyphFamily.SNOWFLAKE
                // REV 8 (semantic collision fallback): missing synonyms added to the keyword
                // dictionary, and "valor"/"valour" moved from ASTERISK to WING (next to
                // "valkyrie").
                || keywordGlyph("test:dread").family() != GlyphFamily.WIDE_EYE
                || keywordGlyph("test:fury").family() != GlyphFamily.ASTERISK
                || keywordGlyph("test:wrath").family() != GlyphFamily.ASTERISK
                || keywordGlyph("test:perception").family() != GlyphFamily.EYE
                || keywordGlyph("test:awareness").family() != GlyphFamily.EYE
                || keywordGlyph("deep_aether:valkyrie_valor").family() != GlyphFamily.WING
                || keywordGlyph("test:valour").family() != GlyphFamily.WING
                // REV 9 (last-resort cleanup): "aether:inebriation" and "aether:remedy" previously
                // matched no keyword at all and fell to the arbitrary hash-picked last-resort
                // tier, stealing glyphs from effects with a genuine semantic-neighbour claim on
                // them ("fear" off WIDE_EYE, "debilitating_sting" off BARB). Both must now resolve
                // directly via the keyword dictionary.
                || !keywordGlyph("aether:inebriation").keyword().equals("inebriation")
                || keywordGlyph("aether:inebriation").family() != GlyphFamily.SPIRAL
                || !keywordGlyph("aether:remedy").keyword().equals("remedy")
                || keywordGlyph("aether:remedy").family() != GlyphFamily.HEART
                || keywordGlyph("test:drunk").family() != GlyphFamily.SPIRAL
                || keywordGlyph("test:cure").family() != GlyphFamily.HEART) {
            throw new IllegalStateException("Generated swirl art-spec parity assertion failed");
        }
        Glyph lavaGlyph = selectVariant(GlyphFamily.EYE, crc32("alexsmobs:lava_vision"));
        String[][] lavaAccented = applyModifierAccent(lavaGlyph.frames, GlyphFamily.FLAME, 0);
        if (lavaAccented == null) {
            throw new IllegalStateException("lava_vision modifier accent failed to place");
        }
        for (String[] frameRows : lavaAccented) {
            int opaque = countOpaque(frameRows);
            if (opaque < COVERAGE_MIN_PX || opaque > COVERAGE_MAX_PX) {
                throw new IllegalStateException("lava_vision accented coverage out of range: "
                        + opaque);
            }
        }
        double[] roomyBands = paletteLightnessBands(0.5);
        for (int index = 1; index < roomyBands.length; index++) {
            if (roomyBands[index] - roomyBands[index - 1] < PALETTE_LIGHTNESS_GAP - 1.0e-9) {
                throw new IllegalStateException("Palette lightness separation failed");
            }
        }
        for (double extremeAnchor : new double[]{0.0, 1.0, PALETTE_LIGHTNESS_ANCHOR_MIN,
                PALETTE_LIGHTNESS_ANCHOR_MAX}) {
            double[] extremeBands = paletteLightnessBands(extremeAnchor);
            for (int index = 0; index < extremeBands.length; index++) {
                if (extremeBands[index] < -1.0e-9 || extremeBands[index] > 1.0 + 1.0e-9) {
                    throw new IllegalStateException("Palette lightness band left legal range");
                }
                if (index > 0 && extremeBands[index] < extremeBands[index - 1] - 1.0e-9) {
                    throw new IllegalStateException("Palette lightness bands are not monotonic");
                }
            }
        }
        Palette blackFallback = computePalette(0x000000, null);
        int[] neutralTones = {
                blackFallback.outlineAbgr(),
                blackFallback.shadowAbgr(),
                blackFallback.baseAbgr(),
                blackFallback.lightAbgr(),
                blackFallback.highlightAbgr()
        };
        Set<Integer> neutralDistinct = new HashSet<>();
        for (int tone : neutralTones) {
            int red = tone & 0xFF;
            int green = (tone >>> 8) & 0xFF;
            int blue = (tone >>> 16) & 0xFF;
            if (red != green || green != blue) {
                throw new IllegalStateException("Neutral fallback invented a hue");
            }
            neutralDistinct.add(tone);
        }
        if (neutralDistinct.size() != 5) {
            throw new IllegalStateException("Neutral fallback lost five-tone depth");
        }

        Set<String> silhouetteSignatures = new HashSet<>();
        for (Glyph glyph : Glyph.values()) {
            if (glyph.frames.length != FRAME_COUNT) {
                throw new IllegalStateException("Glyph frame count failed: "
                        + glyph.serializedName);
            }
            int changed = 0;
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                int opaque = 0;
                int outlines = 0;
                int shadowBase = 0;
                int lightHighlight = 0;
                if (glyph.frames[frame].length != SPRITE_SIZE) {
                    throw new IllegalStateException("Glyph height failed: "
                            + glyph.serializedName);
                }
                for (int y = 0; y < SPRITE_SIZE; y++) {
                    String row = glyph.frames[frame][y];
                    if (row.length() != SPRITE_SIZE) {
                        throw new IllegalStateException("Glyph width failed: "
                                + glyph.serializedName);
                    }
                    for (int x = 0; x < SPRITE_SIZE; x++) {
                        char pixel = row.charAt(x);
                        if (pixel != '.') {
                            opaque++;
                        }
                        if (pixel == '1') {
                            outlines++;
                        } else if (pixel == '2') {
                            shadowBase++;
                        } else if (pixel == '3') {
                            lightHighlight++;
                        }
                        if (pixel != '.' && pixel != '1' && pixel != '2' && pixel != '3') {
                            throw new IllegalStateException("Unknown glyph tone: " + pixel);
                        }
                        if (frame == 1
                                && pixel != glyph.frames[0][y].charAt(x)) {
                            changed++;
                        }
                    }
                }
                if (opaque < COVERAGE_MIN_PX || opaque > COVERAGE_MAX_PX) {
                    throw new IllegalStateException("Glyph coverage failed: "
                            + glyph.serializedName + "=" + opaque);
                }
                if (outlines < 1 || shadowBase < 1 || lightHighlight < 1) {
                    throw new IllegalStateException("Glyph tone capacity failed: "
                            + glyph.serializedName);
                }
            }
            if (changed < 4) {
                throw new IllegalStateException("Glyph state change failed: "
                        + glyph.serializedName + "=" + changed);
            }
            StringBuilder signature = new StringBuilder(SPRITE_SIZE * SPRITE_SIZE * FRAME_COUNT);
            for (String[] frame : glyph.frames) {
                for (String row : frame) {
                    for (int x = 0; x < row.length(); x++) {
                        signature.append(row.charAt(x) == '.' ? '.' : '#');
                    }
                }
            }
            if (!silhouetteSignatures.add(signature.toString())) {
                throw new IllegalStateException("Duplicate concrete silhouette: "
                        + glyph.serializedName);
            }
            for (VerificationFrame frame : renderForPaletteAssertion(glyph)) {
                Set<Integer> tones = new HashSet<>();
                for (int pixel : frame.compositeAbgr()) {
                    if (((pixel >>> 24) & 0xFF) != 0) {
                        tones.add(pixel);
                    }
                }
                if (tones.size() < TONE_MIN_COUNT || tones.size() > TONE_MAX_COUNT) {
                    throw new IllegalStateException("Glyph palette depth failed: "
                            + glyph.serializedName + "=" + tones.size());
                }
            }
        }

        // REV 8 (semantic collision fallback): two effects that both prefer "shield" must land
        // on two DIFFERENT shield variants (tier 1) rather than one being bumped to an unrelated
        // family.
        Map<String, GlyphAssignment> shieldPair = assignGlyphsInternal(List.of(
                new AssignmentInput("test:alpha_resistance", null),
                new AssignmentInput("test:beta_resistance", null)));
        GlyphAssignment alphaResistance = shieldPair.get("test:alpha_resistance");
        GlyphAssignment betaResistance = shieldPair.get("test:beta_resistance");
        if (!"shield".equals(alphaResistance.family()) || !"shield".equals(betaResistance.family())
                || alphaResistance.glyph().equals(betaResistance.glyph())) {
            throw new IllegalStateException("Shield tier-1 variant collision fallback failed");
        }
        // A third simultaneous "shield" seeker, once both shield variants are spoken for, must
        // fall to tier 2 ("rook" is the first entry of shield's semantic neighbours and nothing
        // else in this batch has touched it), never to an arbitrary least-used family such as
        // "wave".
        Map<String, GlyphAssignment> shieldTrio = assignGlyphsInternal(List.of(
                new AssignmentInput("test:alpha_resistance", null),
                new AssignmentInput("test:beta_resistance", null),
                new AssignmentInput("test:gamma_resistance", null)));
        if (!"rook".equals(shieldTrio.get("test:gamma_resistance").family())) {
            throw new IllegalStateException("Shield tier-2 neighbourhood fallback failed");
        }
        // The headline regression: "sunny" (SUN_RAYS) must NEVER be pushed all the way to
        // SNOWFLAKE merely because some other effect got to SUN_RAYS first, and a genuine
        // "frosted"/snowflake effect must still get its own rightful family untouched.
        Map<String, GlyphAssignment> sunAndFrost = assignGlyphsInternal(List.of(
                new AssignmentInput("aaa:already_sunny", null),
                new AssignmentInput("buzzier_bees:sunny", null),
                new AssignmentInput("twilightforest:frosted", null)));
        if ("snowflake".equals(sunAndFrost.get("buzzier_bees:sunny").family())
                || !"snowflake".equals(sunAndFrost.get("twilightforest:frosted").family())) {
            throw new IllegalStateException("Sunny/frosted snowflake-theft regression failed");
        }

        // REV 10 (full-name consumption): a genuine three-family compound must contribute EVERY
        // other family-mapped token as its own accent, right-to-left, not just the first ("web"
        // is closer to the head "vision" than "lava" is, so it comes first).
        List<KeywordHit> lavaWebModifiers =
                keywordModifiers("test:lava_web_vision", "vision", GlyphFamily.EYE);
        if (lavaWebModifiers.size() != 2
                || !lavaWebModifiers.get(0).keyword().equals("web")
                || lavaWebModifiers.get(0).family() != GlyphFamily.WEB
                || !lavaWebModifiers.get(1).keyword().equals("lava")
                || lavaWebModifiers.get(1).family() != GlyphFamily.FLAME) {
            throw new IllegalStateException("Multi-modifier right-to-left order failed");
        }
        // A repeated family (two tokens mapping to the SAME non-head family, via two different
        // synonyms) contributes only once, keeping the token closest to the head.
        List<KeywordHit> fireLavaModifiers =
                keywordModifiers("test:fire_lava_vision", "vision", GlyphFamily.EYE);
        if (fireLavaModifiers.size() != 1 || !fireLavaModifiers.get(0).keyword().equals("lava")) {
            throw new IllegalStateException("Repeated-family modifier collapse failed");
        }
        if (!keywordModifiers("alexsmobs:bug_pheromones", "pheromones", GlyphFamily.INSECT)
                .isEmpty()) {
            throw new IllegalStateException("Same-family modifier should contribute nothing");
        }

        // REV 10 (structural mutations): 1-3 kinds, FRAME_STATE_VARIATION always tried last (it
        // can never by itself change frame 0 -- see mutateFrameState), the other four seed-rotated.
        for (String probeId : new String[]{
                "alexsmobs:lava_vision", "test:lava_web_vision", "aether:remedy"}) {
            MutationSelection selection = chooseMutationKinds(crc32(probeId));
            MutationKind[] ordered = selection.ordered();
            if (ordered[ordered.length - 1] != MutationKind.FRAME_STATE_VARIATION
                    || ordered.length != MutationKind.values().length
                    || selection.targetCount() < 1 || selection.targetCount() > 3) {
                throw new IllegalStateException("Mutation kind rotation failed for " + probeId);
            }
        }

        // REV 10 (applyVariation): the composed result for a real glyph/effect must still satisfy
        // every per-glyph contract and must actually differ from the unmutated library base --
        // proving the mutation pipeline is reachable and not a no-op.
        VariationResult flameVariation = applyVariation(
                "supplementaries:flammable", Glyph.FLAME.frames, List.of(), null);
        if (!validRows(flameVariation.rows())
                || rowsEqual(flameVariation.rows(), Glyph.FLAME.frames)
                || flameVariation.mutationsApplied().isEmpty()
                || !flameVariation.accentFamiliesApplied().isEmpty()) {
            throw new IllegalStateException("applyVariation smoke test failed for flame");
        }
        // An effect whose modifier family has a motif fit must still degrade gracefully to a
        // valid, accented result -- never raise, never go invalid.
        VariationResult lavaVariation = applyVariation(
                "alexsmobs:lava_vision", Glyph.EYE_NARROW.frames, List.of(GlyphFamily.FLAME), null);
        if (!validRows(lavaVariation.rows())
                || !lavaVariation.accentFamiliesApplied().equals(List.of(GlyphFamily.FLAME))) {
            throw new IllegalStateException("applyVariation accent smoke test failed for lava_vision");
        }
    }

    private static List<VerificationFrame> renderForPaletteAssertion(Glyph glyph) {
        Palette palette = computePalette(0xF0E9E1, null);
        return List.of(renderFrame(glyph, palette, 0), renderFrame(glyph, palette, 1));
    }

    public record VerificationResult(List<VerificationFrame> frames,
                                     SourceDecision decision,
                                     PaletteDecision paletteDecision) {}

    /** A single rendered 8x8 frame, packed ABGR (see {@link NativeImage#setPixelRGBA}). */
    public record VerificationFrame(int[] compositeAbgr) {}

    public record SourceDecision(String sourceKind, int trimLeft, int trimTop,
                                 int trimRight, int trimBottom, String glyph, String selectionRule,
                                 String formClass, double aspectRatio, double fillRatio,
                                 double centreOffset, int clusterCount, boolean radialSymmetry,
                                 boolean centreClear, String modifierToken, String modifierFamily,
                                 boolean modifierApplied) {}

    public record AssignmentInput(String effectId, Path iconPath) {}

    public record GlyphAssignment(String family, String glyph, int variantIndex,
                                  String selectionRule, int preferenceIndex) {}

    public record PaletteDecision(String sourceKind, int sourceRgb, double hue,
                                  double saturation, boolean neutral) {}

    private record Palette(int outlineAbgr, int shadowAbgr, int baseAbgr,
                           int lightAbgr, int highlightAbgr) {}

    private record PaletteChoice(Palette palette, PaletteDecision decision) {}

    private record ClusterScore(double saturationScore, int count) {}

    private record FamilyPreferences(List<GlyphFamily> families, String primaryRule) {}

    private record KeywordHit(String keyword, GlyphFamily family) {}

    /** One point of a REV 7 modifier accent motif, authored top-left-relative. */
    private record AccentPoint(int dx, int dy, char tone) {}

    /**
     * REV 7: {@code modifierToken}/{@code modifierFamily} are populated whenever
     * {@link #keywordModifier} found a second family-mapping token, regardless of which branch
     * (assigned/keyword/icon/hash) chose {@code glyph} -- the modifier is a property of the
     * effect's own name, not of how the head glyph was ultimately picked. REV 10:
     * {@code modifierFamilies} is the same property generalised to every family-mapping token
     * (see {@link #keywordModifiers}), consumed by {@link #applyVariation}; it is empty exactly
     * when {@code modifierFamily} is {@code null}.
     */
    private record Selection(Glyph glyph, String sourceKind, String selectionRule,
                             IconAnalysis iconAnalysis, String modifierToken,
                             GlyphFamily modifierFamily, List<GlyphFamily> modifierFamilies) {}

    private record IconAnalysis(int left, int top, int right, int bottom,
                                double aspectRatio, double fillRatio, double centreOffset,
                                int clusterCount, boolean radialSymmetry, boolean centreClear,
                                FormClass formClass) {}

    private record Hsl(double hue, double saturation, double lightness) {}

    private record Rgb(double red, double green, double blue) {}

    private enum FormClass {
        ROUND_SOLID("round-solid"),
        TALL_THIN("tall-thin"),
        WIDE_FLAT("wide-flat"),
        CROSS_LIKE("cross-like"),
        SCATTERED("scattered"),
        RING_LIKE("ring-like");

        private final String serializedName;

        FormClass(String serializedName) {
            this.serializedName = serializedName;
        }
    }

    private enum GlyphFamily {
        ARROW,
        CHEVRONS,
        HEART,
        BROKEN_HEART,
        SKULL,
        FLAME,
        DROPLET,
        SPLASH,
        SPARKLE,
        ASTERISK,
        SPIRAL,
        RING,
        EYE,
        CRESCENT,
        LIGHTNING,
        WEB,
        SHIELD,
        CRACK,
        WING,
        BARB,
        INSECT,
        BROKEN_DOWN,
        WISP,
        WIDE_EYE,
        WITHERED_BRANCH,
        SUN_RAYS,
        CLOVER,
        STAR,
        SPLATTER,
        TREFOIL,
        SHEEN_STREAK,
        CLAW,
        HOURGLASS,
        BUBBLE,
        // REV 7 (richer vocabulary): ten new families, each with exactly one glyph variant.
        ROOK,
        ANCHOR,
        CHAIN,
        SNOWFLAKE,
        MAGNET,
        PRISM,
        LANTERN,
        HORN,
        WAVE,
        GEAR
    }

    private enum Glyph {
        ARROW("arrow",
                new String[]{
                        "........", "...2....", "....2...", ".1111.2.",
                        "..3....2", ".1111.2.", "....2...", "...2...."
                },
                new String[]{
                        "........", "..2.....", "...2....", "1111.2..",
                        ".3....2.", "1111.2..", "...2....", "..2....."
                }),
        CHEVRONS("chevrons",
                new String[]{
                        "...2....", "..2.2...", ".23.32..", "21...12.",
                        "........", "........", "........", "21...12."
                },
                new String[]{
                        "21...12.", ".23.32..", "..22....", "........",
                        "21...12.", "........", "........", "...2...."
                }),
        HEART("heart",
                new String[]{
                        "........", ".13..31.", "1..33..1", ".1....1.",
                        "..2..2..", "...22...", "........", "........"
                },
                new String[]{
                        "........", "........", ".13..31.", "1..33..1",
                        ".1....1.", "..2..2..", "...22...", "........"
                }),
        BROKEN_HEART("broken_heart",
                new String[]{
                        "........", ".13..31.", "1..33..1", ".1......",
                        "..1...2.", "...2..2.", "........", "........"
                },
                new String[]{
                        "........", ".13..31.", "1..33..1", "1.......",
                        "..1....2", "...2...2", "........", "........"
                }),
        SKULL("skull",
                new String[]{
                        "........", "..1111..", ".1....1.", "1.3..3.1",
                        "12.33.21", ".1....1.", "..1..1..", "........"
                },
                new String[]{
                        "........", "..1111..", ".1....1.", "1.3..3.1",
                        "12.3...1", ".12..21.", "...11...", "........"
                }),
        SKULL_HORNED("skull_horned",
                new String[]{
                        "1......1", ".1....1.", "..1111..", ".12..21.",
                        "1..3...1", ".1....1.", "..1..1..", "........"
                },
                new String[]{
                        ".1....1.", "1......1", ".111111.", ".1....1.",
                        "1..3...1", ".12...1.", "...11...", "........"
                }),
        SKULL_CRACKED("skull_cracked",
                new String[]{
                        "........", "..1111..", ".1....1.", "1.3.3..1",
                        "1..3...1", ".1...21.", "..1..1..", "...11..."
                },
                new String[]{
                        "........", "..1111..", ".1....1.", "1..3.3.1",
                        "1...3..1", ".12...1.", "..1..1..", "...11..."
                }),
        SKULL_HOLLOW("skull_hollow",
                new String[]{
                        "........", ".111111.", "12.....1", "1.3..3.1",
                        "1..33..1", ".1....1.", "..1..1..", "...11..."
                },
                new String[]{
                        "........", "..1111..", ".12...1.", "1.3..3.1",
                        "1..33..1", ".1....1.", ".1....1.", "..1111.."
                }),
        FLAME("flame",
                new String[]{
                        "...1....", "..131...", ".1...1..", "1.....1.",
                        ".1...1..", "..222...", "...1....", "........"
                },
                new String[]{
                        "....1...", "...131..", "..1...1.", ".1.....1",
                        "..1...1.", "...222..", "....1...", "........"
                }),
        DROPLET("droplet",
                new String[]{
                        "........", "...3....", "..232...", "..123...",
                        ".12..2..", ".1....1.", ".1....1.", "..1111.."
                },
                new String[]{
                        "........", "....3...", "...232..", "...123..",
                        "..123.2.", ".1.....1", ".1.....1", "..11111."
                }),
        DROPLET_DOUBLE("droplet_double",
                new String[]{
                        ".3...3..", "2.2.2.2.", "1...1...", ".21...1.",
                        "..1...1.", "........", "........", "........"
                },
                new String[]{
                        "........", "..3...3.", ".2.2.2.2", ".1...1.3",
                        "..1..1..", "...1..1.", "........", "........"
                }),
        DROPLET_POISON("droplet_poison",
                new String[]{
                        ".....1..", "...3.2..", "..2.21..", ".12.32..",
                        "1..3..1.", ".1....1.", "..1..1..", "...11..."
                },
                new String[]{
                        "..1.....", "..2.3...", "..12.2..", "..23.21.",
                        ".1..3..1", ".1....1.", "..1..1..", "...11..."
                }),
        DROPLET_SPLIT("droplet_split",
                new String[]{
                        "...33...", "..2..2..", "........", "..1..1..",
                        ".12...1.", "1..33..1", ".1....1.", "........"
                },
                new String[]{
                        "........", "...33...", "..2.....", ".1....1.",
                        "1..33..1", ".1....1.", "..1..1..", "...11..."
                }),
        SPLASH("splash",
                new String[]{
                        "..3..2..", "1.......", ".2...3..", ".......1",
                        "........", "........", ".1...1..", "...1...."
                },
                new String[]{
                        ".....3..", "..2.....", "1...22..", "...3...1",
                        "........", "........", ".....1..", ".1......"
                }),
        SPARKLE("sparkle",
                new String[]{
                        "...1....", "...2....", "...3....", "122.2..1",
                        "........", "........", "...1....", "........"
                },
                new String[]{
                        "1......1", ".2....2.", "..3..3..", "........",
                        "........", "..3..3..", "........", "1......1"
                }),
        SPARKLE_DIAMOND("sparkle_diamond",
                new String[]{
                        "........", "...1....", "..2.2...", ".23.32..",
                        "1.....31", ".2...2..", "........", "...1...."
                },
                new String[]{
                        "........", "..1..1..", ".23..32.", "..233...",
                        "........", ".2....2.", "..1..1..", "........"
                }),
        SPARKLE_COMET("sparkle_comet",
                new String[]{
                        ".....3..", "...233..", "..23..1.", ".1...1..",
                        "..1.1...", "...1....", "........", "........"
                },
                new String[]{
                        "........", "....3...", "..233...", ".23..1..",
                        "1...1...", ".1.1....", "..1.....", "........"
                }),
        SPARKLE_CLUSTER("sparkle_cluster",
                new String[]{
                        ".....1..", ".1..2.2.", "1.1.3..1", ".1..2...",
                        "...1....", "..1.1...", "...1....", "........"
                },
                new String[]{
                        "........", "..1.....", ".1.1..1.", "..1.23..",
                        "...1...1", "..1.2...", ".1.1..1.", "..1....."
                }),
        ASTERISK("asterisk",
                new String[]{
                        "..1..1..", "...22...", "1..33..1", ".2....2.",
                        ".2....2.", "1......1", "...22...", "..1..1.."
                },
                new String[]{
                        "...1....", ".1.2.1..", "..232...", "12...221",
                        "........", ".1...1..", "...1....", "........"
                }),
        SPIRAL("spiral",
                new String[]{
                        "..1111..", ".12..21.", "1..33..1", "1..1...1",
                        "1......1", ".1....1.", "..111...", "........"
                },
                new String[]{
                        "..111...", ".12...1.", "1......1", "1..1...1",
                        "1..33..1", ".12...1.", "..1111..", "........"
                }),
        RING("ring",
                new String[]{
                        "..1111..", ".13...1.", "12.....1", "1......1",
                        "1......1", "1......1", ".1....1.", "..1111.."
                },
                new String[]{
                        "...11...", ".123.21.", "1......1", "1......1",
                        "1......1", "1......1", ".1....1.", "...11..."
                }),
        EYE("eye",
                new String[]{
                        "........", "..1111..", ".12..21.", "12.3...1",
                        ".1....1.", "..1111..", "........", "........"
                },
                new String[]{
                        "........", "........", "..1111..", ".123321.",
                        "1......1", ".1....1.", "..1111..", "........"
                }),
        CRESCENT("crescent",
                new String[]{
                        "...111..", "..12.1..", ".1..1...", ".1.3....",
                        ".1.3....", ".1..1...", "..1..1..", "...111.."
                },
                new String[]{
                        "..111...", "..1.21..", "...1..1.", "....3.1.",
                        "....3.1.", "...1..1.", "..1..1..", "..111..."
                }),
        LIGHTNING("lightning",
                new String[]{
                        "....31..", "...32...", "..3.....", ".1...1..",
                        "....2...", "..32....", "..1.....", ".1......"
                },
                new String[]{
                        "..13....", "...23...", ".....3..", "..1...1.",
                        "...2....", "....23..", ".....1..", "......1."
                }),
        WEB("web",
                new String[]{
                        "1..11..1", ".2....2.", "..23....", "1......1",
                        "1......1", "........", ".2....2.", "1..11..1"
                },
                new String[]{
                        "..1..1..", "1..22..1", ".2....2.", "...3....",
                        "........", ".2....2.", "1..2...1", "..1..1.."
                }),
        WEB_FUNNEL("web_funnel",
                new String[]{
                        "11....11", ".22..22.", "..23.2..", "........",
                        "..1..1..", ".1....1.", "1......1", "1......1"
                },
                new String[]{
                        "1......1", "12....21", ".12..21.", "..1..1..",
                        "...3....", "..2..2..", "........", "11....11"
                }),
        WEB_TANGLED("web_tangled",
                new String[]{
                        "1.1..1.1", ".2.33.2.", "1.2..2.1", "........",
                        ".2....2.", "1......1", ".2.11.2.", "1......1"
                },
                new String[]{
                        "1......1", ".2.11.2.", "1.2..2.1", ".2....2.",
                        "...33...", "1......1", ".2....2.", "1.1..1.1"
                }),
        WEB_STRAND("web_strand",
                new String[]{
                        "1......1", ".1....1.", "..233...", ".1....1.",
                        "1......1", ".1....1.", "..1..1..", "...11..."
                },
                new String[]{
                        ".1....1.", "1......1", ".12..21.", "..23.2..",
                        ".1....1.", "1......1", ".1....1.", "..1..1.."
                }),
        SHIELD("shield",
                new String[]{
                        "........", "..1111..", ".122221.", "123....1",
                        ".1....1.", "..1..1..", "...11...", "........"
                },
                new String[]{
                        "........", ".111111.", "12233..1", ".1....1.",
                        ".1....1.", "..1..1..", "...11...", "........"
                }),
        CRACK("crack",
                new String[]{
                        "..1.....", "..21.1..", ".....1..", ".12.....",
                        "....31..", "..12..1.", ".1....1.", "........"
                },
                new String[]{
                        ".....1..", "..1.12..", "..1.....", ".....21.",
                        "..13....", ".12..1..", ".1....1.", "........"
                }),
        WING("wing",
                new String[]{
                        "........", ".....1..", "..1.122.", ".1233..1",
                        "1.....1.", ".1..21..", "..11....", "........"
                },
                new String[]{
                        "........", "..1.....", ".122.1..", "123.3.1.",
                        ".1.....1", "..12..1.", "....11..", "........"
                }),
        BARB("barb",
                new String[]{
                        "........", "...1....", "...21...", "1....2..",
                        ".1...321", "..2....1", "...12...", "...1...."
                },
                new String[]{
                        "........", "....1...", "...12...", "..2....1",
                        "123...1.", "1....2..", "...21...", "....1..."
                }),
        INSECT("insect",
                new String[]{
                        "..1..1..", "...22...", "..1331..", ".1....1.",
                        "1......1", ".1.33.1.", "..1..1..", ".1....1."
                },
                new String[]{
                        "1......1", ".1.22.1.", "1.1..1.1", ".1....1.",
                        "1......1", ".1.33.1.", "1.1..1.1", "........"
                }),
        BROKEN_DOWN("broken_down",
                new String[]{
                        "..1..1..", "..2..2..", "..3..3..", ".1.3...1",
                        "..2.....", "........", "...111..", "....1..."
                },
                new String[]{
                        "..1.....", "..2..1..", "..3..2..", ".1......",
                        "......2.", "....2...", "..1.11..", "...1...."
                }),
        WISP("wisp",
                new String[]{
                        "...11...", "..1231..", ".1....1.", ".1....1.",
                        "..2..2..", "...32...", "..12....", ".11....."
                },
                new String[]{
                        "..11....", ".1231...", "1....1..", "1....1..",
                        ".2..2...", "..32....", "...21...", "...11..."
                }),
        WIDE_EYE("wide_eye",
                new String[]{
                        "........", ".11..11.", "12322..1", "2......2",
                        "1..22..1", ".11..11.", "........", "..1..1.."
                },
                new String[]{
                        "........", "..1..1..", ".123321.", "123....1",
                        "2......2", "12.22.21", "..1..1..", "........"
                }),
        WITHERED_BRANCH("withered_branch",
                new String[]{
                        "...1....", "..1.....", ".1.3.1..", "..2.1...",
                        "...1..1.", "..12.2..", ".1...1..", "11......"
                },
                new String[]{
                        "....1...", "...21...", ".1.3.1..", "..1.....",
                        ".1..1...", "..2..1..", ".1....1.", "11....1."
                }),
        SUN_RAYS("sun_rays",
                new String[]{
                        "...1....", ".1.2.1..", "..2.3...", "12....21",
                        "..2.....", ".1.2.1..", "...1....", "........"
                },
                new String[]{
                        "1......1", "..1..1..", "..2332..", ".2....2.",
                        ".2....2.", "..23....", "..1..1..", "1......1"
                }),
        CLOVER("clover",
                new String[]{
                        "..3..3..", "........", ".1....1.", "1......1",
                        ".1....1.", "........", "....2...", "...22..."
                },
                new String[]{
                        "..2..2..", "........", ".1....1.", "1......1",
                        ".1....1.", "........", "....3...", "...33..."
                }),
        STAR("star",
                new String[]{
                        "...1....", "...2....", ".11.11..", "..2..2..",
                        "12....21", "...3....", "..1.21..", ".11..11."
                },
                new String[]{
                        "1......1", ".21..12.", "..2332..", "11....11",
                        "........", ".1....1.", "..1..1..", "...11..."
                }),
        SPLATTER("splatter",
                new String[]{
                        ".1...1..", "..2.....", "....3.1.", ".1...2..",
                        "..2.....", "1.....2.", "..1...1.", "....1..."
                },
                new String[]{
                        "..1..1..", "1...2...", "..3...1.", ".2...1..",
                        "........", ".2...1.1", "...1....", ".1....1."
                }),
        TREFOIL("trefoil",
                new String[]{
                        "..1..1..", ".1....1.", "..1..1..", "12.33.21",
                        "...11...", "12....21", "..2..2..", "...11..."
                },
                new String[]{
                        "...11...", "..2..2..", "12....21", "...11...",
                        "12.33.21", "..1..1..", ".1....1.", "..1..1.."
                }),
        SHEEN_STREAK("sheen_streak",
                new String[]{
                        "1.......", ".21...1.", "..32.1..", ".....1..",
                        "..1.....", ".1......", "1..2..1.", "....1..1"
                },
                new String[]{
                        "...1...1", "..1..12.", ".1...3..", "..1.3...",
                        ".....1..", "......1.", ".21...1.", "1......."
                }),
        CLAW("claw",
                new String[]{
                        "1..1..1.", "2.....2.", ".3...3..", ".2.2....",
                        "..1.1...", "........", "........", "...1...."
                },
                new String[]{
                        ".1..1..1", ".2.....2", "..3...3.", "..2.2...",
                        "...1.1..", "........", "........", "....1..."
                }),
        HOURGLASS("hourglass",
                new String[]{
                        ".111111.", "..2..2..", "...3....", "........",
                        "..1..1..", ".1....1.", ".111111.", "........"
                },
                new String[]{
                        ".111111.", "..1..1..", "...2....", "...3....",
                        "..2..2..", ".1....1.", ".111111.", "........"
                }),
        BUBBLE("bubble",
                new String[]{
                        ".1221...", "12...1..", "........", "1....1..",
                        ".1..1.1.", ".....2..", "..1..3..", "...11..."
                },
                new String[]{
                        "...1221.", "..12...1", "........", "..1....1",
                        ".1.1..1.", "..2.....", "..3..1..", "...11..."
                }),
        // REV 7 (richer vocabulary): ten new glyphs, same authoring style/constraints as above.
        ROOK("rook",
                new String[]{
                        ".1.3.1..", ".111111.", "..1..1..", "..1..1..",
                        "..2..2..", "..1..1..", ".111111.", "........"
                },
                new String[]{
                        ".3.1.1..", ".111111.", "..1..1..", "..1..1..",
                        "..1..2..", "..2..1..", ".111111.", "........"
                }),
        ANCHOR("anchor",
                new String[]{
                        "...3....", "...1....", "..111...", "...1....",
                        "1..1..1.", ".2.1.2..", "..111...", "........"
                },
                new String[]{
                        "....3...", "....1...", "...111..", "....1...",
                        ".1..1..1", "..2.1.2.", "...111..", "........"
                }),
        CHAIN("chain",
                new String[]{
                        "........", ".13.....", "1..1....", ".11.11..",
                        "....2..1", ".....11.", "........", "........"
                },
                new String[]{
                        "........", "....13..", "...1..1.", "..11.11.",
                        ".1..2...", "11......", "........", "........"
                }),
        SNOWFLAKE("snowflake",
                new String[]{
                        "...1....", ".1.2.1..", "..131...", "1..2..1.",
                        "..131...", ".1.2.1..", "...1....", "........"
                },
                new String[]{
                        "...1....", ".1.1.1..", "..232...", "1..1..1.",
                        "..232...", ".1.1.1..", "...1....", "........"
                }),
        MAGNET("magnet",
                new String[]{
                        "1..1....", "1..1....", "1..1....", "1223221.",
                        "1......1", "........", "........", "........"
                },
                new String[]{
                        ".1..1...", ".1..1...", ".1..1...", ".1223221",
                        "1......1", "........", "........", "........"
                }),
        PRISM("prism",
                new String[]{
                        "...1....", "..1.1...", ".1...1..", "12332211",
                        "........", "........", "........", "........"
                },
                new String[]{
                        "....1...", "...1.1..", "..1...1.", "11223321",
                        "........", "........", "........", "........"
                }),
        LANTERN("lantern",
                new String[]{
                        "..1111..", ".13..31.", ".1....1.", ".122221.",
                        "..1..1..", "...11...", "....1...", "........"
                },
                new String[]{
                        "..1111..", ".1....1.", ".122221.", ".13..31.",
                        "..1..1..", "...11...", "....1...", "........"
                }),
        HORN("horn",
                new String[]{
                        "1.......", ".1......", "..1.....", "...1....",
                        "....2...", ".....13.", "......1.", "........"
                },
                new String[]{
                        ".1......", "..1.....", "...1....", "....1...",
                        ".....2..", "......13", ".......1", "........"
                }),
        WAVE("wave",
                new String[]{
                        "........", "........", "1......1", ".11..11.",
                        "..3..3..", "..2..2..", "........", "........"
                },
                new String[]{
                        "........", "1......1", ".11..11.", "..3..3..",
                        "..2..2..", "........", "........", "........"
                }),
        GEAR("gear",
                new String[]{
                        "..3..1..", ".111111.", "1.2..2.1", ".1....1.",
                        "1.2..2.1", ".111111.", "..1..1..", "........"
                },
                new String[]{
                        "..3..1..", ".111111.", "1..2..21", "1......1",
                        "1..2..21", ".111111.", "..1..1..", "........"
                }),
        // REV 8 (semantic collision fallback): a second variant each for "shield" and "eye" --
        // real effect names collide on these two families most often, so tier 1 (another
        // variant of the SAME family) now resolves most collisions directly. Appended at the
        // end, exactly as REV 7's ten glyphs were, so `Glyph.values()` ordering -- and therefore
        // the shared CRC32 hash-fallback pick -- stays byte-identical with the Python `GLYPHS`
        // dict, which appends these two in the same relative order.
        SHIELD_CROSS("shield_cross",
                new String[]{
                        "........", "..1111..", ".1.22.1.", "1..33..1",
                        ".1.33.1.", "..1..1..", "...11...", "........"
                },
                new String[]{
                        "........", ".111111.", "1.2..2.1", ".1.33.1.",
                        "1..22..1", ".1....1.", "..1..1..", "...11..."
                }),
        EYE_NARROW("eye_narrow",
                new String[]{
                        "........", "........", "..1111..", ".1.22.1.",
                        ".1.33.1.", "..1111..", "........", "........"
                },
                new String[]{
                        "........", "........", ".1....1.", "..2222..",
                        "..3333..", ".1....1.", "........", "........"
                });

        private final String serializedName;
        private final String[][] frames;

        Glyph(String serializedName, String[] firstFrame, String[] secondFrame) {
            this.serializedName = serializedName;
            this.frames = new String[][]{firstFrame, secondFrame};
        }
    }
}
