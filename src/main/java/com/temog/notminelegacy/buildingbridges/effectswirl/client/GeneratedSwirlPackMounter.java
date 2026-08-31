package com.temog.notminelegacy.buildingbridges.effectswirl.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlConfig;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Builds and mounts the external generated-effect-swirl resource pack before the first reload.
 *
 * <p>The external root is created before taking its process lock. A lock loser performs no writes
 * at all and proceeds directly to full validation of the pack already on disk. The lock holder
 * generates only into external staging, promotes validated frames transactionally, commits the
 * complete master texture list before pruning, and writes the cache-only manifest last.
 *
 * <p>Mounting is deliberately stricter than cache lookup: metadata and master JSON are structurally
 * checked, every resource location is whitelisted, and every generated PNG must be a bounded,
 * regular non-symlink file that decodes at the canonical art-spec dimensions.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GeneratedSwirlPackMounter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // Rev 5 adds set-aware glyph assignment and therefore binds every cache entry to the
    // complete sorted eligible-id set as well as its concrete assigned glyph.
    private static final int FORMAT_VERSION = 4;
    private static final int ART_SPEC_VERSION = GeneratedSwirlArtSpec.ART_SPEC_VERSION;
    private static final int PACK_FORMAT = 15;
    private static final int FRAME_COUNT = GeneratedSwirlArtSpec.FRAME_COUNT;
    private static final int SPRITE_SIZE = GeneratedSwirlArtSpec.SPRITE_SIZE;
    private static final long MAX_PNG_BYTES = 64L * 1024L;
    private static final int MAX_ICON_COMPRESSED_BYTES = 256 * 1024;
    private static final int MAX_ICON_DECODED_PIXELS = 512 * 512;

    private static final String PACK_ID = "buildingbridges/generated_effect_swirls";
    private static final Component PACK_TITLE =
            Component.literal("BuildingBridges: Generated Effect Swirls");
    private static final String SCRIPT_RESOURCE =
            "/assets/buildingbridges/scripts/swirl_gen.py";
    private static final Pattern SAFE_DIRECTORY = Pattern.compile("^[a-z0-9_]{1,64}$");

    private static final Path EXTERNAL_ROOT = FMLPaths.CONFIGDIR.get()
            .resolve("buildingbridges")
            .resolve("generated_effect_swirls")
            .toAbsolutePath().normalize();
    private static final Path PACK_DIR = EXTERNAL_ROOT.resolve("pack");
    private static final Path PACK_META = PACK_DIR.resolve("pack.mcmeta");
    private static final Path PARTICLE_JSON = PACK_DIR.resolve("assets")
            .resolve(BuildingBridges.MODID).resolve("particles")
            .resolve("generated_effect_swirl.json");
    private static final Path GENERATED_ROOT = PACK_DIR.resolve("assets")
            .resolve(BuildingBridges.MODID).resolve("textures").resolve("particle")
            .resolve("generated");
    private static final Path STAGING_ROOT = EXTERNAL_ROOT.resolve("staging");
    private static final Path STAGING_ICONS = STAGING_ROOT.resolve("icons");
    private static final Path MANIFEST_PATH = EXTERNAL_ROOT.resolve("manifest.json");
    private static final Path SCRIPT_PATH = EXTERNAL_ROOT.resolve("swirl_gen.py");
    private static final Path JOB_PATH = EXTERNAL_ROOT.resolve("gen_job.json");
    private static final Path LOCK_PATH = EXTERNAL_ROOT.resolve(".lock");

    private GeneratedSwirlPackMounter() {}

    /**
     * Performs eager generation while the effect registry is frozen and before client resources
     * have been read, then contributes the validated pack at top priority.
     */
    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }

        try {
            // Contractual ordering: create only the external root before attempting the lock.
            Files.createDirectories(EXTERNAL_ROOT);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not create generated swirl root {}; "
                    + "the external pack will not be mounted", EXTERNAL_ROOT, exception);
            return;
        }

        FileChannel channel = null;
        FileLock lock = null;
        try {
            channel = FileChannel.open(LOCK_PATH, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE);
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException exception) {
                // A second loader in this JVM follows the same read-only loser path.
                lock = null;
            }

            if (lock == null) {
                closeQuietly(channel);
                validateAndMount(event);
                return;
            }

            PreparedAssets prepared = null;
            try {
                prepared = prepareWritablePack();
            } catch (Exception exception) {
                LOGGER.warn("[BuildingBridges] Failed to prepare the generated swirl pack; "
                        + "existing valid content may still mount", exception);
            }

            if (prepared != null) {
                try {
                    if (GeneratedSwirlConfig.get().generateTextures()) {
                        regeneratePack(prepared);
                    }
                } catch (Exception exception) {
                    LOGGER.warn("[BuildingBridges] Generated swirl texture phase failed; "
                            + "existing valid content may still mount", exception);
                }
            }
        } catch (Exception exception) {
            // Failure to acquire/open the lock never authorizes unlocked writes.
            LOGGER.warn("[BuildingBridges] Could not acquire generated swirl pack lock {}; "
                    + "continuing read-only", LOCK_PATH, exception);
        } finally {
            if (lock != null) {
                try {
                    lock.release();
                } catch (Exception exception) {
                    LOGGER.warn("[BuildingBridges] Could not release generated swirl pack lock",
                            exception);
                }
            }
            closeQuietly(channel);
        }

        validateAndMount(event);
    }

    /** Ensures writable pack structure and refreshes the unpacked script by bundled SHA-256. */
    private static PreparedAssets prepareWritablePack() throws IOException {
        Files.createDirectories(PARTICLE_JSON.getParent());
        Files.createDirectories(GENERATED_ROOT);
        Files.createDirectories(STAGING_ROOT);

        if (!isPackMetaValid(PACK_META)) {
            JsonObject root = new JsonObject();
            JsonObject pack = new JsonObject();
            pack.addProperty("pack_format", PACK_FORMAT);
            pack.addProperty("description",
                    "Auto-generated status-effect swirl textures");
            root.add("pack", pack);
            writeJsonAtomically(PACK_META, root);
        }

        byte[] bundledScript;
        try (InputStream input =
                     GeneratedSwirlPackMounter.class.getResourceAsStream(SCRIPT_RESOURCE)) {
            if (input == null) {
                throw new IOException("Missing bundled resource " + SCRIPT_RESOURCE);
            }
            bundledScript = input.readAllBytes();
        }
        String scriptSha256 = sha256Hex(bundledScript);
        if (!Files.isRegularFile(SCRIPT_PATH, LinkOption.NOFOLLOW_LINKS)
                || !scriptSha256.equals(sha256Hex(Files.readAllBytes(SCRIPT_PATH)))) {
            writeBytesAtomically(SCRIPT_PATH, bundledScript);
        }

        return new PreparedAssets("py-" + scriptSha256.substring(0, 12),
                "java-" + NativeSwirlGenerator.GEN_VERSION);
    }

    /** Runs delta generation, transactional master/prune cleanup, and manifest-last commit. */
    private static void regeneratePack(PreparedAssets prepared) {
        List<EffectSpec> eligible = assignGlyphs(resolveEffectIcons(uniqueEligibleEffects()));
        String eligibleSetFingerprint = eligibleSetFingerprint(eligible);
        Manifest manifest = readManifest();
        boolean sameEligibleSet =
                eligibleSetFingerprint.equals(manifest.eligibleSetFingerprint());
        Map<String, ManifestEntry> committedEntries = new LinkedHashMap<>();
        Set<String> includedSafeKeys = new LinkedHashSet<>();
        List<EffectSpec> regeneration = new ArrayList<>();

        for (EffectSpec effect : eligible) {
            ManifestEntry old = manifest.effects().get(effect.id().toString());
            if (isCacheHit(effect, old, prepared, sameEligibleSet)) {
                committedEntries.put(effect.id().toString(), old);
                includedSafeKeys.add(effect.safeKey());
            } else {
                regeneration.add(effect);
            }
        }

        Map<String, GeneratedEngine> generated = generateToStaging(regeneration);
        for (EffectSpec effect : regeneration) {
            GeneratedEngine engine = generated.get(effect.id().toString());
            if (engine == null) {
                continue;
            }
            try {
                promote(effect);
                String fingerprint = engine == GeneratedEngine.PYTHON
                        ? prepared.pythonFingerprint() : prepared.javaFingerprint();
                ManifestEntry entry = new ManifestEntry(effect.color(), effect.category(),
                        effect.safeKey(), engine.serializedName(), fingerprint,
                        effect.iconFingerprint(), effect.assignedGlyph());
                committedEntries.put(effect.id().toString(), entry);
                includedSafeKeys.add(effect.safeKey());
            } catch (Exception exception) {
                LOGGER.warn("[BuildingBridges] Could not promote generated swirl frames for {}; "
                        + "runtime fallback art will be used", effect.id(), exception);
            }
        }

        // A frame set that changed or disappeared after its cache/generation check must not enter
        // the master JSON. Failed regeneration is intentionally excluded even if stale live files
        // from an older engine remain valid on disk.
        Set<String> validSafeKeys = new LinkedHashSet<>();
        Map<String, ManifestEntry> validEntries = new LinkedHashMap<>();
        for (EffectSpec effect : eligible) {
            if (includedSafeKeys.contains(effect.safeKey())
                    && validFrames(effectDirectory(GENERATED_ROOT, effect.safeKey()))) {
                validSafeKeys.add(effect.safeKey());
                ManifestEntry entry = committedEntries.get(effect.id().toString());
                if (entry != null) {
                    validEntries.put(effect.id().toString(), entry);
                }
            }
        }

        try {
            writeMasterJson(eligible, validSafeKeys);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not commit generated swirl master JSON; "
                    + "prune and manifest update skipped", exception);
            clearStagingRemnants();
            return;
        }

        try {
            pruneGeneratedDirectories(validSafeKeys);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not completely prune stale generated swirl art",
                    exception);
        }

        clearStagingRemnants();

        try {
            writeManifest(validEntries, eligibleSetFingerprint);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not write generated swirl manifest; "
                    + "the next launch will safely regenerate", exception);
        }
    }

    /**
     * Detects duplicate computed safe keys across the whole eligible set and skips every collider,
     * logging exactly one aggregate warning rather than allowing silent directory sharing.
     */
    private static List<EffectSpec> uniqueEligibleEffects() {
        Map<String, List<ResourceLocation>> idsBySafeKey = new LinkedHashMap<>();
        Map<ResourceLocation, EffectSpec> specs = new LinkedHashMap<>();

        for (ResourceLocation id : CoveredEffects.sortedEligibleIds()) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect == null) {
                continue;
            }
            String safeKey = CoveredEffects.safeKey(id);
            EffectSpec spec = new EffectSpec(id, safeKey, effect.getColor() & 0xFFFFFF,
                    effect.getCategory().name(), null, "missing", null);
            specs.put(id, spec);
            idsBySafeKey.computeIfAbsent(safeKey, ignored -> new ArrayList<>()).add(id);
        }

        Set<String> collisions = new HashSet<>();
        List<String> descriptions = new ArrayList<>();
        for (Map.Entry<String, List<ResourceLocation>> entry : idsBySafeKey.entrySet()) {
            if (entry.getValue().size() > 1) {
                collisions.add(entry.getKey());
                descriptions.add(entry.getKey() + "=" + entry.getValue());
            }
        }
        if (!collisions.isEmpty()) {
            LOGGER.warn("[BuildingBridges] Duplicate generated swirl safe keys detected; all "
                    + "colliders will use runtime fallback art: {}", descriptions);
        }

        List<EffectSpec> result = new ArrayList<>();
        for (EffectSpec spec : specs.values()) {
            if (!collisions.contains(spec.safeKey())) {
                result.add(spec);
            }
        }
        return result;
    }

    /**
     * Resolves every icon exactly once at AddPackFinders time and converts it to a plain staging
     * path consumed by both generators.
     *
     * <p>This is intentionally an honest best-effort heuristic, not a claim that the bytes equal
     * the HUD icon. Resource-pack overrides are not loaded yet; an atlas source may use
     * unstitch/aliases; and IClientMobEffectExtensions may render an icon without this conventional
     * texture at all. The deterministic lookup order is: namespace-named mod file first, then
     * ModList order. Any miss or rejection selects the always-valid geometric fallback.
     */
    private static List<EffectSpec> resolveEffectIcons(List<EffectSpec> effects) {
        try {
            clearStagingEffect("icons");
            Files.createDirectories(STAGING_ICONS);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not prepare generated swirl icon staging; "
                    + "all effects will use geometric fallback", exception);
            return effects;
        }

        List<EffectSpec> resolved = new ArrayList<>(effects.size());
        for (EffectSpec effect : effects) {
            IconResolution icon = resolveEffectIcon(effect);
            resolved.add(new EffectSpec(effect.id(), effect.safeKey(), effect.color(),
                    effect.category(), icon.path(), icon.fingerprint(), null));
        }
        return resolved;
    }

    /** Applies the deterministic allocator once to the complete resolved eligible set. */
    private static List<EffectSpec> assignGlyphs(List<EffectSpec> effects) {
        List<NativeSwirlGenerator.AssignmentInput> inputs = effects.stream()
                .map(effect -> new NativeSwirlGenerator.AssignmentInput(
                        effect.id().toString(), effect.iconPath()))
                .toList();
        Map<String, NativeSwirlGenerator.GlyphAssignment> assignments =
                NativeSwirlGenerator.assignGlyphs(inputs);
        List<EffectSpec> assigned = new ArrayList<>(effects.size());
        for (EffectSpec effect : effects) {
            NativeSwirlGenerator.GlyphAssignment assignment =
                    assignments.get(effect.id().toString());
            if (assignment == null) {
                throw new IllegalStateException("Missing swirl glyph assignment for "
                        + effect.id());
            }
            assigned.add(new EffectSpec(effect.id(), effect.safeKey(), effect.color(),
                    effect.category(), effect.iconPath(), effect.iconFingerprint(),
                    assignment.glyph()));
        }
        return List.copyOf(assigned);
    }

    private static String eligibleSetFingerprint(List<EffectSpec> effects) {
        String sortedIds = String.join("\n", effects.stream()
                .map(effect -> effect.id().toString())
                .sorted()
                .toList());
        return sha256Hex(sortedIds.getBytes(StandardCharsets.UTF_8));
    }

    private static IconResolution resolveEffectIcon(EffectSpec effect) {
        String relative = "assets/" + effect.id().getNamespace()
                + "/textures/mob_effect/" + effect.id().getPath() + ".png";
        String metadataRelative = relative + ".mcmeta";
        List<IconCandidate> candidates = new ArrayList<>();

        // Namespace == modid in the overwhelming majority of mods, so this has precedence.
        var primary = ModList.get().getModFileById(effect.id().getNamespace());
        if (primary != null) {
            IconCandidate candidate = readIconCandidate(
                    primary.getFile().getFileName(),
                    primary.getFile().findResource(relative),
                    primary.getFile().findResource(metadataRelative));
            if (candidate != null) {
                candidates.add(candidate);
            }
        }

        // Scan in the ModList-provided order. Even when the primary hit, scanning lets us emit
        // the required one-per-effect aggregate ambiguity warning without changing precedence.
        for (var modFile : ModList.get().getModFiles()) {
            if (primary != null && modFile == primary) {
                continue;
            }
            IconCandidate candidate = readIconCandidate(
                    modFile.getFile().getFileName(),
                    modFile.getFile().findResource(relative),
                    modFile.getFile().findResource(metadataRelative));
            if (candidate != null) {
                candidates.add(candidate);
            }
        }

        if (candidates.size() > 1) {
            List<String> names = candidates.stream().map(IconCandidate::name).toList();
            LOGGER.warn("[BuildingBridges] Multiple mod files contain the conventional icon for "
                    + "{}; using the deterministic first candidate {}. Candidates: {}",
                    effect.id(), candidates.get(0).name(), names);
        }
        if (candidates.isEmpty()) {
            return IconResolution.missing();
        }

        try {
            return extractCanonicalIcon(effect, candidates.get(0));
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Conventional icon for {} was rejected; "
                    + "using geometric fallback", effect.id(), exception);
            return IconResolution.missing();
        }
    }

    /**
     * Opens and bounded-reads the icon in one guarded operation. There is deliberately no
     * Files.exists/read split: a mod jar filesystem's continued liveness is not a contract.
     */
    private static IconCandidate readIconCandidate(String name, Path iconResource,
                                                   Path metadataResource) {
        byte[] iconBytes;
        try (InputStream input = Files.newInputStream(iconResource)) {
            iconBytes = readBounded(input, MAX_ICON_COMPRESSED_BYTES);
        } catch (Exception ignored) {
            return null;
        }

        boolean animated = false;
        try (InputStream input = Files.newInputStream(metadataResource)) {
            byte[] metadata = readBounded(input, MAX_ICON_COMPRESSED_BYTES);
            JsonElement parsed = JsonParser.parseString(
                    new String(metadata, StandardCharsets.UTF_8));
            animated = parsed.isJsonObject()
                    && parsed.getAsJsonObject().has("animation");
        } catch (Exception ignored) {
            // A missing/malformed sibling is treated as a normal static texture.
        }
        return new IconCandidate(name, iconBytes, animated);
    }

    private static IconResolution extractCanonicalIcon(EffectSpec effect,
                                                       IconCandidate candidate)
            throws IOException {
        byte[] canonical;
        try (InputStream input = new ByteArrayInputStream(candidate.bytes());
             NativeImage decoded = NativeImage.read(input)) {
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            if (width <= 0 || height <= 0
                    || (long) width * height > MAX_ICON_DECODED_PIXELS) {
                throw new IOException("Decoded icon dimensions exceed the 512x512 pixel bound");
            }

            if (candidate.animated()) {
                if (height < width) {
                    throw new IOException("Animated icon strip is shorter than its frame width");
                }
                try (NativeImage frameZero = new NativeImage(width, width, true)) {
                    for (int y = 0; y < width; y++) {
                        for (int x = 0; x < width; x++) {
                            frameZero.setPixelRGBA(x, y, decoded.getPixelRGBA(x, y));
                        }
                    }
                    validateOpaquePixels(frameZero);
                    canonical = encodeIcon(frameZero, effect.safeKey());
                }
            } else {
                validateOpaquePixels(decoded);
                // Static icons preserve their exact bounded source bytes. Animated strips are
                // canonicalized to a metadata-free frame-zero PNG above.
                canonical = candidate.bytes();
            }
        }

        Path output = STAGING_ICONS.resolve(effect.safeKey() + ".png");
        writeBytesAtomically(output, canonical);
        return new IconResolution(output,
                sha256Hex(canonical).substring(0, 16));
    }

    private static void validateOpaquePixels(NativeImage image) throws IOException {
        int opaque = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (((image.getPixelRGBA(x, y) >>> 24) & 0xFF)
                        > GeneratedSwirlArtSpec.TRIM_ALPHA_THRESHOLD) {
                    opaque++;
                    if (opaque >= 4) {
                        return;
                    }
                }
            }
        }
        throw new IOException("Icon is fully transparent or has fewer than four opaque pixels");
    }

    private static byte[] encodeIcon(NativeImage image, String safeKey) throws IOException {
        Path temp = Files.createTempFile(STAGING_ICONS,
                "." + safeKey + "-frame0-", ".png.tmp");
        try {
            image.writeToFile(temp);
            return Files.readAllBytes(temp);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static byte[] readBounded(InputStream input, int maximum) throws IOException {
        byte[] bytes = input.readNBytes(maximum + 1);
        if (bytes.length > maximum) {
            throw new IOException("Resource exceeds bounded read limit " + maximum);
        }
        return bytes;
    }

    private static boolean isCacheHit(EffectSpec effect, ManifestEntry entry,
                                      PreparedAssets prepared, boolean sameEligibleSet) {
        if (!sameEligibleSet
                || entry == null
                || entry.color() != effect.color()
                || !entry.category().equals(effect.category())
                || !entry.safeKey().equals(effect.safeKey())
                || !entry.iconFingerprint().equals(effect.iconFingerprint())
                || !entry.assignedGlyph().equals(effect.assignedGlyph())) {
            return false;
        }

        String currentFingerprint;
        if ("java".equals(entry.engine())) {
            currentFingerprint = prepared.javaFingerprint();
        } else if ("python".equals(entry.engine())) {
            currentFingerprint = prepared.pythonFingerprint();
        } else {
            return false;
        }
        return currentFingerprint.equals(entry.engineFingerprint())
                && validFrames(effectDirectory(GENERATED_ROOT, effect.safeKey()));
    }

    /**
     * Clears every requested staging slot, runs Python once, validates its per-effect output, then
     * clears and regenerates each missing/invalid effect with NativeImage.
     */
    private static Map<String, GeneratedEngine> generateToStaging(
            List<EffectSpec> regeneration) {
        Map<String, GeneratedEngine> result = new HashMap<>();
        if (regeneration.isEmpty()) {
            return result;
        }

        List<EffectSpec> writable = new ArrayList<>();
        for (EffectSpec effect : regeneration) {
            try {
                clearStagingEffect(effect.safeKey());
                Files.createDirectories(effectDirectory(STAGING_ROOT, effect.safeKey()));
                writable.add(effect);
            } catch (Exception exception) {
                LOGGER.warn("[BuildingBridges] Could not prepare swirl staging slot for {}; "
                        + "this effect will use runtime fallback art", effect.id(), exception);
            }
        }

        if (!writable.isEmpty()) {
            List<PythonSwirlGenerator.EffectJob> jobs = new ArrayList<>(writable.size());
            for (EffectSpec effect : writable) {
                jobs.add(new PythonSwirlGenerator.EffectJob(effect.id().toString(),
                        effect.safeKey(), effect.color(),
                        effect.category() + "|glyph=" + effect.assignedGlyph(),
                        effect.iconPath()));
            }
            try {
                PythonSwirlGenerator.generate(SCRIPT_PATH, JOB_PATH, STAGING_ROOT, jobs);
            } finally {
                try {
                    Files.deleteIfExists(JOB_PATH);
                } catch (Exception exception) {
                    LOGGER.warn("[BuildingBridges] Could not remove transient swirl generation "
                            + "job {}", JOB_PATH, exception);
                }
            }
        }

        for (EffectSpec effect : writable) {
            Path effectDir = effectDirectory(STAGING_ROOT, effect.safeKey());
            if (validFrames(effectDir)) {
                result.put(effect.id().toString(), GeneratedEngine.PYTHON);
                continue;
            }

            try {
                clearStagingEffect(effect.safeKey());
                NativeSwirlGenerator.generate(effectDir, effect.safeKey(), effect.color(),
                        effect.category(), effect.id().toString(), effect.iconPath(),
                        effect.assignedGlyph());
                if (validFrames(effectDir)) {
                    result.put(effect.id().toString(), GeneratedEngine.JAVA);
                } else {
                    LOGGER.warn("[BuildingBridges] Both swirl engines produced invalid frames "
                            + "for {}; runtime fallback art will be used", effect.id());
                }
            } catch (Exception exception) {
                LOGGER.warn("[BuildingBridges] Could not generate valid swirl frames for {}; "
                        + "runtime fallback art will be used", effect.id(), exception);
            }
        }
        return result;
    }

    /** Promotes the complete already-validated frame set through unique same-directory temps. */
    private static void promote(EffectSpec effect) throws IOException {
        Path stagedDir = effectDirectory(STAGING_ROOT, effect.safeKey());
        if (!validFrames(stagedDir)) {
            throw new IOException("Staged frames failed validation for " + effect.id());
        }

        Path liveDir = effectDirectory(GENERATED_ROOT, effect.safeKey());
        ensureContainedDirectory(GENERATED_ROOT, liveDir);
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            Path staged = stagedDir.resolve(frame + ".png");
            Path target = liveDir.resolve(frame + ".png");
            Path temp = Files.createTempFile(liveDir, "." + frame + "-", ".png.tmp");
            try {
                Files.move(staged, temp, StandardCopyOption.REPLACE_EXISTING);
                moveReplacing(temp, target);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    /** Commits fallback entries first, then every valid eligible effect in registry-id order. */
    private static void writeMasterJson(List<EffectSpec> eligible, Set<String> validSafeKeys)
            throws IOException {
        JsonArray textures = new JsonArray();
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            textures.add(BuildingBridges.MODID + ":generated_fallback/" + frame);
        }
        for (EffectSpec effect : eligible) {
            if (!validSafeKeys.contains(effect.safeKey())) {
                continue;
            }
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                textures.add(BuildingBridges.MODID + ":generated/"
                        + effect.safeKey() + "/" + frame);
            }
        }

        JsonObject root = new JsonObject();
        root.add("textures", textures);
        writeJsonAtomically(PARTICLE_JSON, root);
    }

    /**
     * Enumerates actual one-level children and deletes only expected frame names after resolving
     * every directory/file to a real path contained beneath the real generated root.
     */
    private static void pruneGeneratedDirectories(Set<String> justWrittenSafeKeys)
            throws IOException {
        Path rootReal = GENERATED_ROOT.toRealPath();
        try (DirectoryStream<Path> children = Files.newDirectoryStream(GENERATED_ROOT)) {
            for (Path child : children) {
                String name = child.getFileName().toString();
                if (!SAFE_DIRECTORY.matcher(name).matches()
                        || justWrittenSafeKeys.contains(name)
                        || !Files.isDirectory(child)) {
                    continue;
                }

                Path childReal;
                try {
                    childReal = child.toRealPath();
                } catch (IOException exception) {
                    continue;
                }
                if (!strictlyContained(rootReal, childReal)) {
                    LOGGER.warn("[BuildingBridges] Refusing to prune generated swirl directory "
                            + "outside the real generated root: {}", child);
                    continue;
                }

                List<Path> frames = new ArrayList<>();
                boolean safe = true;
                for (int frame = 0; frame < FRAME_COUNT; frame++) {
                    Path candidate = child.resolve(frame + ".png");
                    if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                        continue;
                    }
                    Path fileReal;
                    try {
                        fileReal = candidate.toRealPath();
                    } catch (IOException exception) {
                        safe = false;
                        break;
                    }
                    if (!strictlyContained(rootReal, fileReal)
                            || !strictlyContained(childReal, fileReal)) {
                        safe = false;
                        break;
                    }
                    frames.add(candidate);
                }
                if (!safe) {
                    LOGGER.warn("[BuildingBridges] Refusing to prune generated swirl directory "
                            + "with an escaping frame path: {}", child);
                    continue;
                }

                for (Path frame : frames) {
                    Files.deleteIfExists(frame);
                }
                try {
                    Files.delete(child);
                } catch (DirectoryNotEmptyException ignored) {
                    // Unknown files are never deleted; their presence deliberately preserves dir.
                }
            }
        }
    }

    /** Deletes only safe, real-path-contained files in one-level staging effect directories. */
    private static void clearStagingRemnants() {
        try {
            if (!Files.isDirectory(STAGING_ROOT)) {
                return;
            }
            Path rootReal = STAGING_ROOT.toRealPath();
            try (DirectoryStream<Path> children = Files.newDirectoryStream(STAGING_ROOT)) {
                for (Path child : children) {
                    if (!SAFE_DIRECTORY.matcher(child.getFileName().toString()).matches()
                            || !Files.isDirectory(child)) {
                        continue;
                    }
                    clearContainedOneLevelDirectory(rootReal, child);
                }
            }
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not completely clear swirl staging remnants",
                    exception);
        }
    }

    private static void clearStagingEffect(String safeKey) throws IOException {
        Path effectDir = effectDirectory(STAGING_ROOT, safeKey);
        if (!Files.exists(effectDir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Path rootReal = STAGING_ROOT.toRealPath();
        clearContainedOneLevelDirectory(rootReal, effectDir);
    }

    private static void clearContainedOneLevelDirectory(Path rootReal, Path directory)
            throws IOException {
        Path directoryReal = directory.toRealPath();
        if (!strictlyContained(rootReal, directoryReal)) {
            throw new IOException("Refusing to clear escaping directory " + directory);
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                Path entryReal = entry.toRealPath();
                if (!strictlyContained(rootReal, entryReal)
                        || !strictlyContained(directoryReal, entryReal)
                        || Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Refusing to clear unsafe staging entry " + entry);
                }
            }
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                Files.delete(entry);
            }
        }
        Files.delete(directory);
    }

    private static void writeManifest(Map<String, ManifestEntry> entries,
                                      String eligibleSetFingerprint) throws IOException {
        JsonObject effects = new JsonObject();
        for (Map.Entry<String, ManifestEntry> mapEntry : entries.entrySet()) {
            ManifestEntry entry = mapEntry.getValue();
            JsonObject json = new JsonObject();
            json.addProperty("color", entry.color());
            json.addProperty("category", entry.category());
            json.addProperty("safeKey", entry.safeKey());
            json.addProperty("engine", entry.engine());
            json.addProperty("engineFingerprint", entry.engineFingerprint());
            json.addProperty("iconFingerprint", entry.iconFingerprint());
            json.addProperty("assignedGlyph", entry.assignedGlyph());
            effects.add(mapEntry.getKey(), json);
        }

        JsonObject root = new JsonObject();
        root.addProperty("formatVersion", FORMAT_VERSION);
        root.addProperty("artSpecVersion", ART_SPEC_VERSION);
        root.addProperty("eligibleSetFingerprint", eligibleSetFingerprint);
        root.add("effects", effects);
        writeJsonAtomically(MANIFEST_PATH, root);
    }

    /** Corrupt or wrong-version manifests are cache misses, never deletion instructions. */
    private static Manifest readManifest() {
        if (!Files.isRegularFile(MANIFEST_PATH, LinkOption.NOFOLLOW_LINKS)) {
            return Manifest.empty();
        }
        try (Reader reader = Files.newBufferedReader(MANIFEST_PATH, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                throw new IllegalArgumentException("Manifest root is not an object");
            }
            JsonObject root = parsed.getAsJsonObject();
            if (requiredInt(root, "formatVersion") != FORMAT_VERSION
                    || requiredInt(root, "artSpecVersion") != ART_SPEC_VERSION
                    || !root.has("eligibleSetFingerprint")
                    || !root.has("effects") || !root.get("effects").isJsonObject()) {
                throw new IllegalArgumentException("Manifest schema/version mismatch");
            }

            Map<String, ManifestEntry> effects = new HashMap<>();
            for (Map.Entry<String, JsonElement> mapEntry
                    : root.getAsJsonObject("effects").entrySet()) {
                if (!mapEntry.getValue().isJsonObject()) {
                    continue;
                }
                try {
                    JsonObject entry = mapEntry.getValue().getAsJsonObject();
                    ManifestEntry value = new ManifestEntry(
                            requiredInt(entry, "color"),
                            requiredString(entry, "category"),
                            requiredString(entry, "safeKey"),
                            requiredString(entry, "engine"),
                            requiredString(entry, "engineFingerprint"),
                            requiredString(entry, "iconFingerprint"),
                            requiredString(entry, "assignedGlyph"));
                    effects.put(mapEntry.getKey(), value);
                } catch (Exception ignored) {
                    // One malformed entry is a cache miss for that effect only.
                }
            }
            return new Manifest(
                    requiredString(root, "eligibleSetFingerprint"),
                    Map.copyOf(effects));
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Generated swirl manifest is corrupt; "
                    + "treating it as an empty cache", exception);
            return Manifest.empty();
        }
    }

    /** Full pre-mount validation; this method is strictly read-only. */
    private static void validateAndMount(AddPackFindersEvent event) {
        try {
            if (!isPackMetaValid(PACK_META) || !isMasterJsonValid(PARTICLE_JSON)) {
                LOGGER.warn("[BuildingBridges] Generated swirl pack failed validation and will "
                        + "not be mounted; bundled fallback art remains active");
                return;
            }

            Pack.ResourcesSupplier supplier =
                    id -> new PathPackResources(id, PACK_DIR, true);
            Pack pack = Pack.readMetaAndCreate(PACK_ID, PACK_TITLE, true, supplier,
                    PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Generated swirl pack metadata was rejected; "
                        + "the external pack will not be mounted");
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Mounted generated effect swirl pack at TOP priority");
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not validate/mount generated swirl pack; "
                    + "bundled fallback art remains active", exception);
        }
    }

    private static boolean isPackMetaValid(Path path) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(path)) {
            return false;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                return false;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (!root.has("pack") || !root.get("pack").isJsonObject()) {
                return false;
            }
            JsonObject pack = root.getAsJsonObject("pack");
            JsonElement description = pack.get("description");
            return description != null && !description.isJsonNull()
                    && (description.isJsonObject() || description.isJsonArray()
                    || description.isJsonPrimitive()
                    && description.getAsJsonPrimitive().isString())
                    && requiredInt(pack, "pack_format") == PACK_FORMAT;
        } catch (Exception exception) {
            return false;
        }
    }

    /**
     * Requires the first {@value #FRAME_COUNT} entries to be exactly the fallback frames, in
     * order, before checking the remainder; protects against hand-edited/stale external jsons
     * that would otherwise mount at TOP priority with the fallback sprites left unstitched.
     */
    private static boolean isMasterJsonValid(Path path) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(path)) {
            return false;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                return false;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (root.size() != 1 || !root.has("textures")
                    || !root.get("textures").isJsonArray()) {
                return false;
            }

            JsonArray textures = root.getAsJsonArray("textures");
            if (textures.size() < FRAME_COUNT) {
                return false;
            }
            for (int frame = 0; frame < FRAME_COUNT; frame++) {
                JsonElement entry = textures.get(frame);
                String expected = BuildingBridges.MODID + ":generated_fallback/" + frame;
                if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()
                        || !expected.equals(entry.getAsString())) {
                    return false;
                }
            }

            Path generatedReal = GENERATED_ROOT.toRealPath();
            for (int index = FRAME_COUNT; index < textures.size(); index++) {
                JsonElement entry = textures.get(index);
                if (!entry.isJsonPrimitive()
                        || !entry.getAsJsonPrimitive().isString()
                        || !validTextureReference(entry.getAsString(), generatedReal)) {
                    return false;
                }
            }
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    private static boolean validTextureReference(String raw, Path generatedReal)
            throws IOException {
        ResourceLocation location = new ResourceLocation(raw);
        if (!BuildingBridges.MODID.equals(location.getNamespace())) {
            return false;
        }

        String path = location.getPath();
        String[] parts = path.split("/");
        if (parts.length == 2 && "generated_fallback".equals(parts[0])) {
            return isFrameNumber(parts[1]);
        }
        if (parts.length != 3 || !"generated".equals(parts[0])
                || !SAFE_DIRECTORY.matcher(parts[1]).matches()
                || !isFrameNumber(parts[2])) {
            return false;
        }

        Path directory = GENERATED_ROOT.resolve(parts[1]);
        if (!Files.isDirectory(directory)) {
            return false;
        }
        Path directoryReal = directory.toRealPath();
        if (!strictlyContained(generatedReal, directoryReal)) {
            return false;
        }
        return validPng(directory.resolve(parts[2] + ".png"));
    }

    /** Full §6 PNG validation shared by staged, live, and mount-gate checks. */
    private static boolean validFrames(Path effectDir) {
        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            if (!validPng(effectDir.resolve(frame + ".png"))) {
                return false;
            }
        }
        return true;
    }

    private static boolean validPng(Path path) {
        try {
            if (Files.isSymbolicLink(path)
                    || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            long size = Files.size(path);
            if (size <= 0L || size > MAX_PNG_BYTES) {
                return false;
            }
            try (InputStream input = Files.newInputStream(path);
                 NativeImage image = NativeImage.read(input)) {
                return image.getWidth() == SPRITE_SIZE && image.getHeight() == SPRITE_SIZE;
            }
        } catch (Exception exception) {
            return false;
        }
    }

    private static void ensureContainedDirectory(Path root, Path child) throws IOException {
        Files.createDirectories(root);
        Path rootReal = root.toRealPath();
        if (Files.exists(child, LinkOption.NOFOLLOW_LINKS)) {
            Path childReal = child.toRealPath();
            if (!Files.isDirectory(child) || !strictlyContained(rootReal, childReal)) {
                throw new IOException("Directory escapes generated root: " + child);
            }
            return;
        }
        Files.createDirectory(child);
        Path childReal = child.toRealPath();
        if (!strictlyContained(rootReal, childReal)) {
            throw new IOException("Created directory escapes generated root: " + child);
        }
    }

    private static Path effectDirectory(Path root, String safeKey) {
        if (!SAFE_DIRECTORY.matcher(safeKey).matches()) {
            throw new IllegalArgumentException("Unsafe generated swirl key: " + safeKey);
        }
        return root.resolve(safeKey);
    }

    private static boolean strictlyContained(Path rootReal, Path childReal) {
        return !rootReal.equals(childReal) && childReal.startsWith(rootReal);
    }

    private static boolean isFrameNumber(String value) {
        return value.length() == 1 && value.charAt(0) >= '0'
                && value.charAt(0) < '0' + FRAME_COUNT;
    }

    private static int requiredInt(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(name + " must be a number");
        }
        BigDecimal number = value.getAsBigDecimal();
        try {
            return number.intValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(name + " must be a 32-bit integer", exception);
        }
    }

    private static String requiredString(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(name + " must be a string");
        }
        return value.getAsString();
    }

    private static void writeJsonAtomically(Path target, JsonElement json) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(),
                "." + target.getFileName() + "-", ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(json), StandardCharsets.UTF_8,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            moveReplacing(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void writeBytesAtomically(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(),
                "." + target.getFileName() + "-", ".tmp");
        try {
            Files.write(temp, bytes, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            moveReplacing(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Every supported Java runtime provides SHA-256",
                    exception);
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // A later full validation decides whether the pack can be mounted.
        }
    }

    private record PreparedAssets(String pythonFingerprint, String javaFingerprint) {}

    private record EffectSpec(ResourceLocation id, String safeKey, int color, String category,
                              Path iconPath, String iconFingerprint, String assignedGlyph) {}

    private record Manifest(String eligibleSetFingerprint,
                            Map<String, ManifestEntry> effects) {
        private static Manifest empty() {
            return new Manifest("", Map.of());
        }
    }

    private record ManifestEntry(int color, String category, String safeKey, String engine,
                                 String engineFingerprint, String iconFingerprint,
                                 String assignedGlyph) {}

    private record IconCandidate(String name, byte[] bytes, boolean animated) {}

    private record IconResolution(Path path, String fingerprint) {
        private static IconResolution missing() {
            return new IconResolution(null, "missing");
        }
    }

    private enum GeneratedEngine {
        PYTHON("python"), JAVA("java");

        private final String serializedName;

        GeneratedEngine(String serializedName) {
            this.serializedName = serializedName;
        }

        private String serializedName() {
            return this.serializedName;
        }
    }
}
