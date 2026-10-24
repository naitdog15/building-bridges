package com.temog.notminelegacy.buildingbridges.client;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Combines Vanilla Backport's biome-based animal variants with Quark's variant
 * textures. In warm/cold biomes, VB's unique models and textures are used.
 * In temperate biomes (where VB defaults to the vanilla texture), Quark's
 * UUID-based texture variety is applied instead.
 *
 * All calls to VB and Quark are done via cached reflection so this mod doesn't
 * need a compile-time dependency on either.
 *
 * This class lives in the NotMineLegacy umbrella as a chain tool linking
 * VB and Quark animal variants. Remnant Stars' ritual system calls into
 * {@link #forceRitualVariant} via the SyncRitualVariant packet.
 *
 * Wolf is not combined here: Quark offers no wolf variants, and VanillaBackport 1.2.1+ renders its
 * own wolf variants, so this helper leaves wolves to VB/vanilla unless a ritual- or Masquerade-forced
 * texture applies. Those forced textures arrive through this same {@link #forceRitualVariant} path — see
 * {@link #getCombinedWolfTexture} for why it is resolved separately from the cow/pig/chicken
 * {@link #getCombined} pipeline.
 */
public final class VariantCombinerHelper {
    private static final Logger LOGGER = LogManager.getLogger("NotMineLegacy/VariantCombiner");

    // Vanilla textures — VB's TEMPERATE variants map to these exact paths
    private static final ResourceLocation VANILLA_COW     = new ResourceLocation("minecraft", "textures/entity/cow/cow.png");
    private static final ResourceLocation VANILLA_PIG     = new ResourceLocation("minecraft", "textures/entity/pig/pig.png");
    private static final ResourceLocation VANILLA_CHICKEN = new ResourceLocation("minecraft", "textures/entity/chicken.png");

    // ---- Hardcoded Quark texture lists (includes vanilla as index 0) ----
    // Actual paths: assets/quark/textures/model/entity/variants/<name>.png
    // Quark adds cow1..cow4 → 5 total (vanilla + 4 variants)
    private static final List<ResourceLocation> QUARK_COW_TEXTURES = List.of(
            VANILLA_COW,
            new ResourceLocation("quark", "textures/model/entity/variants/cow1.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/cow2.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/cow3.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/cow4.png")
    );
    // Quark adds pig1..pig3 → 4 total
    private static final List<ResourceLocation> QUARK_PIG_TEXTURES = List.of(
            VANILLA_PIG,
            new ResourceLocation("quark", "textures/model/entity/variants/pig1.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/pig2.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/pig3.png")
    );
    // Quark adds chicken1..chicken6 → 7 total
    private static final List<ResourceLocation> QUARK_CHICKEN_TEXTURES = List.of(
            VANILLA_CHICKEN,
            new ResourceLocation("quark", "textures/model/entity/variants/chicken1.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/chicken2.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/chicken3.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/chicken4.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/chicken5.png"),
            new ResourceLocation("quark", "textures/model/entity/variants/chicken6.png")
    );

    /** Size of the spatial hash grid cell in blocks. Animals in the same cell get the same variant. */
    private static final int HERD_REGION_SIZE = 48;

    // ---- VB reflection ----
    private static Method vbGetHolder;   // VariantDataHolder.getHolder(Entity) -> Optional
    private static Method vbGetVariant;  // VariantDataHolder.getVariantData() -> Optional
    private static Method vbAsset;       // ModelAndTexture.asset()
    private static Method vbPath;        // ClientAsset.path()
    private static boolean vbReady;

    /** Cache: variant concrete class → its record accessor modelAndTexture() */
    private static final Map<Class<?>, Method> MODEL_AND_TEXTURE_CACHE = new ConcurrentHashMap<>();

    // ---- Quark detection ----
    private static boolean quarkReady;

    private static boolean initialized;

    // ---- Locked-for-life texture cache ----
    // Once an animal is assigned a texture, it keeps it for its lifespan.
    // Key: entity network ID → locked texture.
    private static final Map<Integer, ResourceLocation> LOCKED_TEXTURES = new ConcurrentHashMap<>();

    // ---- Ritual-forced textures ----
    // Ritual-summoned animals can have a specific Quark texture forced.
    // This overrides both VB biome variants and Quark herd textures.
    // Key: entity network ID → forced texture.
    private static final Map<Integer, ResourceLocation> RITUAL_FORCED_TEXTURES = new ConcurrentHashMap<>();

    // ---- Masquerade-forced textures (SE-01 standin render override) ----
    // A Masquerade standin dummy is a fresh, never-ticked, never-world-joined entity — its own
    // computed texture would be wrong (positioned at the REAL entity's location, not the
    // partner's, so the spatial herd hash picks the wrong cell; persisted VB/NBT state is
    // whatever a brand new entity starts with). MixedBlessings resolves the PARTNER's actual
    // current texture directly (via getCombinedTexture(partner), unaffected by any of this) and
    // forces it onto the dummy's own entity id every frame it renders — highest priority, above
    // even a ritual override, since a standin should never show anything but exactly what its
    // partner currently looks like. Piggybacks on the same LAST_SEEN_AT_MS staleness sweep as
    // everything else so an id stops being forced once its standin stops rendering, without
    // MixedBlessings needing to explicitly notify this class when a pairing ends.
    private static final Map<Integer, ResourceLocation> MASQUERADE_FORCED_TEXTURES = new ConcurrentHashMap<>();

    // ---- canChangeVariant flag ----
    // Decided once per entity at first encounter. Only entities with this flag
    // will ever run the expensive nearby-scan for herd conversion.
    // Roughly 1 in 5 animals can potentially convert (20% base roll).
    private static final Map<Integer, Boolean> CAN_CHANGE_VARIANT = new ConcurrentHashMap<>();
    private static final float CAN_CHANGE_ROLL = 0.20f; // 20% of animals are eligible

    // ---- Gradual herd conversion ----
    // Only eligible (canChangeVariant) MINORITY animals accumulate pressure.
    // Majority variant in the area is immune. After ~22 minutes of sustained
    // minority status near 5+ majority neighbors, a 5% roll triggers conversion.
    private static final Map<Integer, Long>    LAST_CHECK_TICK       = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> CONVERSION_PRESSURE   = new ConcurrentHashMap<>();

    /** Entities currently shaking before their texture changes. Key → target texture. */
    private static final Map<Integer, ResourceLocation> CONVERTING_TARGETS = new ConcurrentHashMap<>();
    /** Tick when the shaking animation started for a converting entity. */
    private static final Map<Integer, Long> CONVERTING_START_TICK = new ConcurrentHashMap<>();
    /** Last wall-clock time each entity id was seen by this helper. */
    private static final Map<Integer, Long> LAST_SEEN_AT_MS = new ConcurrentHashMap<>();

    // Check every ~22 minutes (26400 ticks). Threshold = 1 full check cycle.
    private static final int   CHECK_INTERVAL_TICKS_DEFAULT = 26400;  // ~22 minutes
    private static final int   CONVERSION_THRESHOLD_DEFAULT = 26400;  // 1 successful check = eligible for roll
    private static final int   PRESSURE_DECAY_DEFAULT       = 26400;  // full reset if conditions fail once

    private static int     checkIntervalTicks  = CHECK_INTERVAL_TICKS_DEFAULT;
    private static int     conversionThreshold = CONVERSION_THRESHOLD_DEFAULT;
    private static float   conversionChance    = 0.05f;   // 5% per roll after threshold
    private static double  nearbyRadius        = 16.0;    // scan radius in blocks
    private static int     minMajorityNearby   = 5;       // need 5+ majority-variant neighbors
    private static int     pressureDecay       = PRESSURE_DECAY_DEFAULT;
    private static int     shakeDurationTicks  = 200;     // 10 seconds of shaking
    // Cache control: avoid full nukes (which cause visible variant resets + GC spikes).
    // We instead evict stale IDs incrementally and prune oldest IDs if we still exceed a hard cap.
    private static final int   CACHE_HARD_LIMIT = 1800;
    private static final int   CACHE_TRIM_TARGET = 1400;
    private static final int   MAX_PRUNE_BATCH = 256;
    private static final long  STALE_ENTRY_TTL_MS = 5L * 60L * 1000L;
    private static final long  CLEANUP_INTERVAL_MS = 30L * 1000L;
    private static volatile long lastCleanupAtMs = 0L;
    private static boolean debugMode           = false;

    private VariantCombinerHelper() {}

    // ------------------------------------------------------------------
    //  Debug / test API — called from commands
    // ------------------------------------------------------------------

    /** Enable fast-forward mode: 5 sec check, 10 sec threshold, 2 majority neighbors. */
    public static void enableDebugMode() {
        debugMode = true;
        checkIntervalTicks  = 100;    // 5 seconds
        conversionThreshold = 200;    // 10 seconds
        pressureDecay       = 200;
        minMajorityNearby   = 2;      // only need 2 majority neighbors
        conversionChance    = 1.0f;   // 100% in debug (guaranteed conversion)
        LOGGER.info("[HerdTest] Debug speedup ENABLED — check=5s, threshold=10s, minMajority=2, chance=100%");
    }

    /** Reset to normal production timings. */
    public static void disableDebugMode() {
        debugMode = false;
        checkIntervalTicks  = CHECK_INTERVAL_TICKS_DEFAULT;
        conversionThreshold = CONVERSION_THRESHOLD_DEFAULT;
        pressureDecay       = PRESSURE_DECAY_DEFAULT;
        minMajorityNearby   = 5;
        conversionChance    = 0.05f;
        LOGGER.info("[HerdTest] Debug speedup DISABLED — normal timings restored");
    }

    public static boolean isDebugMode() { return debugMode; }

    /**
     * Forces an entity to immediately start converting to a random different variant.
     * Returns true if the entity was found and the conversion was triggered.
     */
    public static boolean forceConvert(Entity entity) {
        init();
        int id = entity.getId();
        ResourceLocation current = LOCKED_TEXTURES.get(id);

        // Determine which texture list to use
        List<ResourceLocation> textures;
        if (entity instanceof Cow)          textures = QUARK_COW_TEXTURES;
        else if (entity instanceof Pig)     textures = QUARK_PIG_TEXTURES;
        else if (entity instanceof Chicken) textures = QUARK_CHICKEN_TEXTURES;
        else return false;

        // Pick a different variant
        ResourceLocation target = null;
        for (ResourceLocation tex : textures) {
            if (!tex.equals(current)) {
                target = tex;
                break;
            }
        }
        if (target == null) return false;

        // Immediately enter shaking state
        CONVERTING_TARGETS.put(id, target);
        CONVERTING_START_TICK.put(id, entity.level().getGameTime());
        LOGGER.info("[HerdTest] Forced animal {} to start converting to {}", id, target);
        return true;
    }

    /** Lazy-init all reflection handles. Safe to call repeatedly. */
    public static void init() {
        if (initialized) return;
        initialized = true;

        // ---- Vanilla Backport ----
        try {
            Class<?> vh = Class.forName("com.blackgear.vanillabackport.common.api.modules.mob_variant.VariantDataHolder");
            vbGetHolder  = vh.getMethod("getHolder", net.minecraft.world.entity.Entity.class);
            vbGetVariant = vh.getMethod("getVariantData");

            Class<?> mat = Class.forName("com.blackgear.vanillabackport.common.api.modules.mob_variant.ModelAndTexture");
            Class<?> ca  = Class.forName("com.blackgear.vanillabackport.common.api.modules.mob_variant.ClientAsset");
            vbAsset = mat.getMethod("asset");
            vbPath  = ca.getMethod("path");

            vbReady = true;
            LOGGER.debug("Vanilla Backport variant API found — biome variants active");
        } catch (Throwable t) {
            vbReady = false;
            LOGGER.debug("Vanilla Backport not found or incompatible — skipping biome variants");
        }

        // ---- Quark ----
        try {
            Class.forName(
                    "org.violetmoon.quark.content.client.module.VariantAnimalTexturesModule$Client");
            quarkReady = true;
            LOGGER.debug("Quark variant textures detected — herd textures active (spatial hash)");
        } catch (Throwable t) {
            quarkReady = false;
            LOGGER.debug("Quark not found or incompatible — skipping herd textures");
        }
    }

    // ------------------------------------------------------------------
    //  Public API — called from the renderer mixins
    // ------------------------------------------------------------------

    /**
     * Dispatches to whichever of {@link #getCombinedCowTexture}/{@link #getCombinedPigTexture}/
     * {@link #getCombinedChickenTexture}/{@link #getCombinedWolfTexture} applies to this entity,
     * or null for anything else. Used by MixedBlessings' Masquerade to resolve a partner's true
     * texture without needing to know which of the four species it actually is.
     */
    public static ResourceLocation getCombinedTexture(LivingEntity entity) {
        if (entity instanceof Cow cow) return getCombinedCowTexture(cow);
        if (entity instanceof Pig pig) return getCombinedPigTexture(pig);
        if (entity instanceof Chicken chicken) return getCombinedChickenTexture(chicken);
        if (entity instanceof Wolf wolf) return getCombinedWolfTexture(wolf);
        return null;
    }

    /**
     * Forces a Masquerade standin dummy to render with exactly {@code texture}, overriding its
     * own (spatially/NBT-wrong, since it's an unticked copy positioned at the real entity's
     * location) computation. Pass null to clear a previously-forced entry. Render-only, called
     * once per frame the standin renders.
     */
    public static void forceMasqueradeVariant(int dummyEntityId, ResourceLocation texture) {
        if (texture == null) {
            MASQUERADE_FORCED_TEXTURES.remove(dummyEntityId);
        } else {
            MASQUERADE_FORCED_TEXTURES.put(dummyEntityId, texture);
            LAST_SEEN_AT_MS.put(dummyEntityId, System.currentTimeMillis());
        }
    }

    /** Returns the combined texture for a Cow, or null to let vanilla handle it. */
    public static ResourceLocation getCombinedCowTexture(Cow cow) {
        init();
        return getCombined(cow, VANILLA_COW, QUARK_COW_TEXTURES);
    }

    /** Returns the combined texture for a Pig, or null to let vanilla handle it. */
    public static ResourceLocation getCombinedPigTexture(Pig pig) {
        init();
        return getCombined(pig, VANILLA_PIG, QUARK_PIG_TEXTURES);
    }

    /** Returns the combined texture for a Chicken, or null to let vanilla handle it. */
    public static ResourceLocation getCombinedChickenTexture(Chicken chicken) {
        init();
        return getCombined(chicken, VANILLA_CHICKEN, QUARK_CHICKEN_TEXTURES);
    }

    /**
     * Returns the ritual-forced (or Masquerade-forced) texture for a Wolf, or null to let vanilla's
     * own {@code WolfRenderer#getTextureLocation} run.
     *
     * <p>Unlike cow/pig/chicken, wolf does NOT go through {@link #getCombined}. Quark's
     * {@code VariantAnimalTexturesModule} only registers COW/PIG/CHICKEN texture pools. VanillaBackport
     * 1.2.1+ does have wolf variants (WolfVariantRenderer), but it renders them itself, so this helper
     * deliberately does not combine them. Only the two frame-scoped overrides (ritual, Masquerade)
     * apply, and when neither does, returning null lets VB/vanilla render the wolf's own variant.
     * Just as importantly, vanilla's own
     * {@code getTextureLocation(Wolf)} isn't a single fixed texture like cow/pig/chicken's — it
     * branches on {@code isTame()}/{@code isAngry()} to pick between {@code WOLF_TAME_LOCATION},
     * {@code WOLF_ANGRY_LOCATION} and {@code WOLF_LOCATION} — so returning null here (rather than a
     * hardcoded vanilla fallback) is load-bearing: it lets {@code WolfRendererMixin} skip cancelling
     * the injection entirely when no override applies, leaving that tame/angry/wild branch intact.
     */
    public static ResourceLocation getCombinedWolfTexture(Wolf wolf) {
        init();
        ResourceLocation masqueradeForced = MASQUERADE_FORCED_TEXTURES.get(wolf.getId());
        if (masqueradeForced != null) return masqueradeForced;
        return RITUAL_FORCED_TEXTURES.get(wolf.getId());
    }

    /**
     * Returns true if the entity is currently in the shaking/converting state.
     * Called from renderer mixins to trigger the Hoglin-style wobble animation.
     */
    public static boolean isConverting(Entity entity) {
        return CONVERTING_TARGETS.containsKey(entity.getId());
    }

    // ------------------------------------------------------------------
    //  Internals
    // ------------------------------------------------------------------

    /**
     * Force a specific texture for a ritual-summoned entity.
     * Called from the SyncRitualVariant packet handler on the client side.
     * Overrides both VB biome variants and Quark herd textures.
     */
    public static void forceRitualVariant(int entityId, ResourceLocation texture) {
        RITUAL_FORCED_TEXTURES.put(entityId, texture);
        LOCKED_TEXTURES.put(entityId, texture);
        CAN_CHANGE_VARIANT.put(entityId, false); // prevent herd conversion
        LAST_SEEN_AT_MS.put(entityId, System.currentTimeMillis());
        LOGGER.debug("Ritual variant forced for entity {}: {}", entityId, texture);
    }

    private static ResourceLocation getCombined(Entity entity, ResourceLocation vanillaTex,
                                                List<ResourceLocation> quarkTextures) {
        // 0. Masquerade standin override (highest priority — render-only substitution)
        ResourceLocation masqueradeForced = MASQUERADE_FORCED_TEXTURES.get(entity.getId());
        if (masqueradeForced != null) return masqueradeForced;

        // 0.5. Check for ritual-forced variant (overrides biome/herd)
        ResourceLocation ritualForced = RITUAL_FORCED_TEXTURES.get(entity.getId());
        if (ritualForced != null) return ritualForced;

        // 1. Check Vanilla Backport's biome-based variant
        if (vbReady) {
            ResourceLocation vbTex = getVBTexture(entity);
            if (vbTex != null && !vbTex.equals(vanillaTex)) {
                // Warm or cold variant — use VB's texture (model is already swapped by VB)
                return vbTex;
            }
        }

        // 2. Temperate / no VB → use locked herd texture (assigned once, kept for life)
        if (quarkReady) {
            return getLockedHerdTexture(entity, quarkTextures);
        }

        return null; // fall through to vanilla
    }

    // ------------------------------------------------------------------
    //  Locked-for-life herd textures
    // ------------------------------------------------------------------

    /**
     * Returns a texture that is locked to this entity for its lifespan.
     * On first encounter the spatial hash determines the initial variant.
     * Subsequent calls always return the cached value.
     */
    private static ResourceLocation getLockedHerdTexture(Entity entity, List<ResourceLocation> textures) {
        int id = entity.getId();
        long nowMs = System.currentTimeMillis();

        LAST_SEEN_AT_MS.put(id, nowMs);
        maybeCleanupCaches(nowMs);

        // Check if entity is mid-conversion (shaking) — finalize when shake completes
        if (CONVERTING_TARGETS.containsKey(id)) {
            long startTick = CONVERTING_START_TICK.getOrDefault(id, 0L);
            long now = entity.level().getGameTime();
        if (now - startTick >= shakeDurationTicks) {
                // Shaking done — apply the new texture
                ResourceLocation newTex = CONVERTING_TARGETS.remove(id);
                CONVERTING_START_TICK.remove(id);
                if (newTex != null) {
                    LOCKED_TEXTURES.put(id, newTex);
                    LAST_SEEN_AT_MS.put(id, nowMs);
                    LOGGER.debug("Animal {} at [{}, {}, {}] finished converting to herd variant {}",
                            id, (int) entity.getX(), (int) entity.getY(), (int) entity.getZ(), newTex);
                    spawnConversionEffects(entity);
                }
            }
            // While shaking, keep returning the OLD texture (the wobble is the visual cue)
            ResourceLocation current = LOCKED_TEXTURES.get(id);
            if (current != null) return current;
        }

        ResourceLocation locked = LOCKED_TEXTURES.get(id);
        if (locked != null) {
            // Already locked — only run conversion scan if this entity is eligible
            if (canChangeVariant(entity, id)) {
                tryConversion(entity, textures, id);
            }
            return locked;
        }

        // First encounter: spatial hash picks the initial variant
        ResourceLocation initial = pickHerdTexture(entity, textures);
        LOCKED_TEXTURES.put(id, initial);
        LAST_SEEN_AT_MS.put(id, nowMs);
        // Decide once whether this animal can ever change variant
        boolean eligible = entity.level().random.nextFloat() < CAN_CHANGE_ROLL;
        CAN_CHANGE_VARIANT.put(id, eligible);
        return initial;
    }

    private static void maybeCleanupCaches(long nowMs) {
        if ((nowMs - lastCleanupAtMs) < CLEANUP_INTERVAL_MS && LOCKED_TEXTURES.size() < CACHE_HARD_LIMIT) {
            return;
        }
        lastCleanupAtMs = nowMs;

        // 1) Time-based stale eviction (incremental, no full-map reset)
        for (Map.Entry<Integer, Long> entry : new ArrayList<>(LAST_SEEN_AT_MS.entrySet())) {
            int id = entry.getKey();
            long ageMs = nowMs - entry.getValue();
            if (ageMs > STALE_ENTRY_TTL_MS) {
                removeEntityFromCaches(id);
            }
        }

        // 2) If still too large, prune oldest IDs down to trim target.
        if (LOCKED_TEXTURES.size() <= CACHE_HARD_LIMIT) {
            return;
        }

        ArrayList<Map.Entry<Integer, Long>> oldest = new ArrayList<>(LAST_SEEN_AT_MS.entrySet());
        oldest.sort(Comparator.comparingLong(Map.Entry::getValue));

        int maxToRemove = Math.min(MAX_PRUNE_BATCH, Math.max(0, LOCKED_TEXTURES.size() - CACHE_TRIM_TARGET));
        int removed = 0;
        for (Map.Entry<Integer, Long> entry : oldest) {
            if (removed >= maxToRemove || LOCKED_TEXTURES.size() <= CACHE_TRIM_TARGET) {
                break;
            }
            removeEntityFromCaches(entry.getKey());
            removed++;
        }
    }

    private static void removeEntityFromCaches(int entityId) {
        LOCKED_TEXTURES.remove(entityId);
        RITUAL_FORCED_TEXTURES.remove(entityId);
        MASQUERADE_FORCED_TEXTURES.remove(entityId);
        CAN_CHANGE_VARIANT.remove(entityId);
        LAST_CHECK_TICK.remove(entityId);
        CONVERSION_PRESSURE.remove(entityId);
        CONVERTING_TARGETS.remove(entityId);
        CONVERTING_START_TICK.remove(entityId);
        LAST_SEEN_AT_MS.remove(entityId);
    }

    /**
     * Picks a texture from the list using a spatial hash of the entity's position.
     * The world is divided into a grid of HERD_REGION_SIZE-block cells; all entities
     * in the same cell get the same texture index. This creates a natural "herd" look
     * where nearby animals share the same variant.
     */
    private static ResourceLocation pickHerdTexture(Entity entity, List<ResourceLocation> textures) {
        int cellX = Math.floorDiv((int) entity.getX(), HERD_REGION_SIZE);
        int cellZ = Math.floorDiv((int) entity.getZ(), HERD_REGION_SIZE);

        // Simple but effective spatial hash — mix X and Z cell coords
        long hash = ((long) cellX * 73856093L) ^ ((long) cellZ * 19349663L);
        int index = (int) (Math.abs(hash) % textures.size());

        return textures.get(index);
    }

    // ------------------------------------------------------------------
    //  canChangeVariant gate
    // ------------------------------------------------------------------

    /**
     * Returns true if this entity was chosen (once, at first encounter) as
     * eligible to potentially change its variant. Only ~20% of animals get
     * this flag. The rest never run the expensive nearby-scan.
     */
    private static boolean canChangeVariant(Entity entity, int entityId) {
        Boolean eligible = CAN_CHANGE_VARIANT.get(entityId);
        if (eligible == null) {
            // Late init (entity existed before we tracked) — roll now
            eligible = entity.level().random.nextFloat() < CAN_CHANGE_ROLL;
            CAN_CHANGE_VARIANT.put(entityId, eligible);
        }
        return eligible;
    }

    // ------------------------------------------------------------------
    //  Gradual herd conversion  (majority-rules, Piglin-zombification style)
    // ------------------------------------------------------------------

    /**
     * Majority-rules conversion: counts ALL nearby same-species animals to find
     * the most common (majority) variant. If THIS entity is NOT the majority,
     * and the majority has 5+ members, pressure accumulates. After ~22 minutes
     * of sustained minority status, a 5% roll triggers conversion to the majority.
     * The majority variant NEVER converts.
     */
    /**
     * Spawns a burst of poof particles around the entity and plays a wool-break sound.
     * Called client-side when the shaking conversion animation finishes.
     */
    private static void spawnConversionEffects(Entity entity) {
        Level level = entity.level();
        double cx = entity.getX();
        double cy = entity.getY() + entity.getBbHeight() * 0.5;
        double cz = entity.getZ();
        double halfW = entity.getBbWidth() * 0.5;
        double halfH = entity.getBbHeight() * 0.5;
        java.util.Random rng = new java.util.Random();

        // Spawn 12-16 poof particles covering the entity's bounding box
        int count = 12 + rng.nextInt(5);
        for (int i = 0; i < count; i++) {
            double px = cx + (rng.nextDouble() * 2 - 1) * halfW;
            double py = cy + (rng.nextDouble() * 2 - 1) * halfH;
            double pz = cz + (rng.nextDouble() * 2 - 1) * halfW;
            level.addParticle(ParticleTypes.POOF, px, py, pz, 0, 0.05, 0);
        }

        // Wool-break sound at the entity position
        level.playLocalSound(
                cx, cy, cz,
                SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL,
                1.0f, 1.0f, false
        );
    }

    private static void tryConversion(Entity entity, List<ResourceLocation> textures, int entityId) {
        // Don't check if already mid-conversion
        if (CONVERTING_TARGETS.containsKey(entityId)) return;

        // Throttle — only check every checkIntervalTicks (~22 minutes)
        long gameTime = entity.level().getGameTime();
        long lastCheck = LAST_CHECK_TICK.getOrDefault(entityId, 0L);
        if (gameTime - lastCheck < checkIntervalTicks) return;
        LAST_CHECK_TICK.put(entityId, gameTime);

        ResourceLocation myTexture = LOCKED_TEXTURES.get(entityId);
        if (myTexture == null) return;

        // Scan ALL nearby same-species animals and count every variant
        AABB searchBox = entity.getBoundingBox().inflate(nearbyRadius);
        List<? extends Entity> nearby = entity.level().getEntitiesOfClass(
                entity.getClass(), searchBox);

        Map<ResourceLocation, Integer> textureCounts = new HashMap<>(textures.size() + 2);
        // Count ourselves too so majority calculation includes us
        textureCounts.put(myTexture, 1);

        for (Entity other : nearby) {
            if (other.getId() == entityId) continue;
            ResourceLocation otherTex = LOCKED_TEXTURES.get(other.getId());
            if (otherTex != null) {
                textureCounts.merge(otherTex, 1, Integer::sum);
            }
        }

        // Find the majority variant (most common) without stream churn.
        ResourceLocation majorityVariant = null;
        int majorityCount = 0;
        for (Map.Entry<ResourceLocation, Integer> entry : textureCounts.entrySet()) {
            int count = entry.getValue();
            if (count > majorityCount) {
                majorityCount = count;
                majorityVariant = entry.getKey();
            }
        }
        if (majorityVariant == null) return;

        // If WE are the majority, no pressure — majority never converts
        if (myTexture.equals(majorityVariant)) {
            // We're the majority — reset any accumulated pressure
            CONVERSION_PRESSURE.remove(entityId);
            return;
        }

        // We're a minority variant. Check if the majority has enough members.
        if (majorityCount >= minMajorityNearby) {
            // Conditions met — build pressure
            int pressure = CONVERSION_PRESSURE.getOrDefault(entityId, 0) + checkIntervalTicks;
            CONVERSION_PRESSURE.put(entityId, pressure);

            if (pressure >= conversionThreshold) {
                // 5% chance to convert to the majority
                if (entity.level().random.nextFloat() < conversionChance) {
                    // Enter shaking state — texture changes after shakeDurationTicks
                    CONVERTING_TARGETS.put(entityId, majorityVariant);
                    CONVERTING_START_TICK.put(entityId, gameTime);
                    LOGGER.debug("Animal {} at [{}, {}, {}] (minority) began converting to majority variant {} (shaking)",
                            entityId, (int) entity.getX(), (int) entity.getY(), (int) entity.getZ(), majorityVariant);
                }
                // Reset pressure after the roll (pass or fail)
                CONVERSION_PRESSURE.put(entityId, 0);
            }
        } else {
            // Majority doesn't have enough members — pressure decays
            int pressure = CONVERSION_PRESSURE.getOrDefault(entityId, 0);
            if (pressure > 0) {
                CONVERSION_PRESSURE.put(entityId, Math.max(0, pressure - pressureDecay));
            }
        }
    }

    /**
     * Reads the VB variant from the entity and returns its texture ResourceLocation.
     * Returns null if VB is unavailable or the entity has no variant.
     */
    private static ResourceLocation getVBTexture(Entity entity) {
        try {
            Object holder = unwrapOptional(vbGetHolder.invoke(null, entity));
            if (holder == null) return null;

            Object variant = unwrapOptional(vbGetVariant.invoke(holder));
            if (variant == null) return null;

            // variant.modelAndTexture().asset().path()
            Method matMethod = MODEL_AND_TEXTURE_CACHE.computeIfAbsent(variant.getClass(), cls -> {
                try {
                    return cls.getMethod("modelAndTexture");
                } catch (Throwable t) {
                    return null;
                }
            });
            if (matMethod == null) return null;

            Object mat   = matMethod.invoke(variant);
            Object asset = vbAsset.invoke(mat);
            return (ResourceLocation) vbPath.invoke(asset);
        } catch (Throwable t) {
            return null;
        }
    }

    /** VB 1.2.x variant accessors return Optional; unwrap reflectively (null when empty). */
    private static Object unwrapOptional(Object value) {
        return value instanceof java.util.Optional<?> opt ? opt.orElse(null) : value;
    }
}
