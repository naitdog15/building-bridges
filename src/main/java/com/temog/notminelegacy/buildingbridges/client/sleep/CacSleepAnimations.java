package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.SleepAnimationClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side brain of the Critters and Companions sleep animations (ferret, red panda, otter,
 * shima enaga, snail). Referenced ONLY from the client mixins {@code Critter*SleepAnimMixin},
 * {@code Critter*ModelSleepMixin} and {@code CritterSleepAnimationResourceMixin}; never from
 * common or server code.
 *
 * <p><b>What it decides.</b> {@link #pick} returns the {@code RawAnimation} a CAC predicate should
 * play instead of its own, or null (CAC keeps control). It returns non-null only when the client
 * config enables the animations, the clips for this age exist (see below), and the server-synced
 * state ({@link CacSleepClientCache}) says asleep, or says the mob woke up within the length of the
 * exit clip. The adult clips live in
 * {@code assets/buildingbridges/animations/entity/cac/<mob>_sleep.animation.json} and are found through
 * GeckoLib's animation-resource fallback (see {@code CritterSleepAnimationResourceMixin}).
 *
 * <p><b>Babies.</b> A baby plays BB clips only when the client config {@code babyClips} is on AND its own
 * file {@code buildingbridges:animations/entity/cac/baby_<mob>_sleep.animation.json} is baked AND the Tiny Takeover
 * baby pack ({@code noaddedsugar/cac_tiny_takeover}, from Added Sugar) is registered, because the clips are authored for its baby rigs
 * (otherwise babies keep CAC's own clip, exactly as before).
 * The clip names are the same as the adult ones ({@code bb_sleep_<variant>_enter|loop|exit}); the variant is
 * the configured/auto one if the baby file holds all three of its clips, else the first variant of the mob's
 * table (curl, tuck, retract, ...) that does. The exit window uses the baked length of the baby exit clip
 * (clamped to 1.0 s), not the adult table.
 *
 * <p><b>Chaining (HANDOVER-animation.md section 4).</b> With {@code enterExitTransitions} the asleep
 * result is {@code enter (once) -> loop} with controller transition length 0 (GeckoLib 4.8.2 keeps
 * stale bone snapshots across a queued hand-over, so a blend would pop). Waking returns the
 * {@code exit} clip for its length with a short transition. Without it the loop plays directly with
 * a 6 tick transition and waking hands straight back to CAC.
 *
 * <p>Everything here soft-fails: a reflection miss, a missing bone or an unexpected state means
 * "do not override" and never throws into the render thread.
 */
public final class CacSleepAnimations {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Prefix of every clip name in the BB sleep files (no collision with any CAC clip). */
    public static final String CLIP_PREFIX = "bb_sleep_";

    private static final String CAC_NAMESPACE = "crittersandcompanions";

    /** Controller transition length CAC's own controllers are built with (ticks). */
    private static final int CAC_DEFAULT_TRANSITION = 4;
    /** Transition into the exit clip (handover: 2 to 4). */
    private static final int EXIT_TRANSITION = 3;
    /** Transition into a direct loop when enter/exit clips are switched off (handover: 6 to 8). */
    private static final int DIRECT_LOOP_TRANSITION = 6;
    /** Extra ticks the exit window stays open beyond the clip length (plus transition). */
    private static final int EXIT_WINDOW_SLACK = 2;
    /**
     * Upper bound of the post-wake window: longest exit clip (1.0 s = 20 ticks) plus the 3 transition ticks at
     * the slowest speed 0.25 is 92 ticks, plus the slack = 94.
     */
    private static final int MAX_EXIT_WINDOW_TICKS = 100;
    /** How long a negative availability verdict (BB clips not resolvable) is trusted before it is re-checked. */
    private static final long UNAVAILABLE_RECHECK_NANOS = 3_000_000_000L;
    /** Squared horizontal speed above which a woken mob is treated as already walking (no exit clip). */
    private static final double MOVING_SPEED_SQR = 0.0004D;

    /** Longest baby exit clip the post-wake window honours (ticks); keeps {@link #relevant} (100 ticks) valid. */
    private static final int MAX_BABY_EXIT_TICKS = 20;

    private CacSleepAnimations() {}

    // ------------------------------------------------------------------------------------------
    // Clip table. Source: HANDOVER-animation.md section 2 and animations/clip-index.json
    // (sleep-assets-2026-11-04). Seconds {enter, loop, exit}; the FIRST variant of a mob is its default.
    // The enter and loop lengths are documentation (GeckoLib chains them by itself); only the exit length
    // drives code (the length of the post-wake window).
    // ------------------------------------------------------------------------------------------

    private static final Map<String, Map<String, double[]>> CLIPS = new LinkedHashMap<>();

    static {
        clip("ferret", "curl", 1.2, 6.0, 0.8);
        clip("ferret", "sprawl", 1.0, 5.6, 0.8);
        clip("red_panda", "curl", 1.2, 6.0, 0.8);
        clip("red_panda", "loaf", 1.0, 4.8, 0.8);
        clip("otter", "float", 1.2, 6.0, 1.0);
        clip("otter", "curl", 1.2, 6.0, 0.8);
        clip("otter", "belly_up", 1.0, 4.8, 0.8);
        clip("shima_enaga", "tuck", 1.0, 5.6, 0.8);
        clip("shima_enaga", "puff", 1.2, 5.6, 0.8);
        clip("snail", "retract", 1.0, 6.0, 0.75);
    }

    private static void clip(String mob, String variant, double enter, double loop, double exit) {
        CLIPS.computeIfAbsent(mob, k -> new LinkedHashMap<>()).put(variant, new double[] {enter, loop, exit});
    }

    /** Mobs that have their own sleeping/hiding clip in CAC (ferret sleep, red panda sleep, snail hide/sit). */
    private static final Set<String> NATIVE_CLIP_MOBS = Set.of("ferret", "red_panda", "snail");

    /**
     * Bones each sleep file animates (union over variants, from clip-index.json); used by the one-shot
     * rig audit. Includes the bones CAC's model code writes.
     */
    private static final Map<String, String[]> AUDIT_BONES = Map.of(
            "ferret", new String[] {"main", "body", "body_2", "neck", "head", "head_rotation", "tail", "left_arm", "right_arm", "left_leg", "right_leg"},
            "red_panda", new String[] {"main", "body", "body_2", "head", "head_rotation", "head_axis_align", "right_ear", "left_ear", "tail", "left_arm", "right_arm", "left_leg", "right_leg"},
            "otter", new String[] {"main", "body", "body_2", "head", "head_rotation", "head_left", "head_right", "tail", "left_arm", "right_arm", "left_leg", "right_leg"},
            "shima_enaga", new String[] {"main", "body", "head_animation", "head_rotation", "left_wing", "right_wing", "left_wing_2", "right_wing_2"},
            "snail", new String[] {"main", "body", "body_2", "right_eye", "left_eye", "right_mandible", "left_mandible"});

    private static final Set<String> AUDITED = ConcurrentHashMap.newKeySet();
    private static final Set<String> WARNED_BONES = ConcurrentHashMap.newKeySet();

    // ------------------------------------------------------------------------------------------
    // Cached RawAnimations (per mob and variant) so no allocation happens per frame.
    // ------------------------------------------------------------------------------------------

    private static final class Anims {
        final String variant;
        final RawAnimation enterLoop;
        final RawAnimation loopOnly;
        final RawAnimation exit;
        final int exitTicksBase;

        Anims(String variant, double exitSeconds) {
            this.variant = variant;
            String p = CLIP_PREFIX + variant + "_";
            this.enterLoop = RawAnimation.begin()
                    .then(p + "enter", Animation.LoopType.PLAY_ONCE)
                    .thenLoop(p + "loop");
            this.loopOnly = RawAnimation.begin().thenLoop(p + "loop");
            this.exit = RawAnimation.begin().then(p + "exit", Animation.LoopType.PLAY_ONCE);
            this.exitTicksBase = (int) Math.ceil(exitSeconds * 20.0D);
        }
    }

    private static final Map<String, Anims> ANIMS = new ConcurrentHashMap<>();

    @Nullable
    private static Anims anims(String mob, String variant) {
        Map<String, double[]> variants = CLIPS.get(mob);
        if (variants == null) return null;
        double[] lens = variants.get(variant);
        if (lens == null) return null;
        return ANIMS.computeIfAbsent(mob + ":" + variant, k -> new Anims(variant, lens[2]));
    }

    private static String defaultVariant(String mob) {
        return CLIPS.get(mob).keySet().iterator().next();
    }

    private static final class Choice {
        final RawAnimation raw;
        final int transition;
        final boolean exit;

        Choice(RawAnimation raw, int transition, boolean exit) {
            this.raw = raw;
            this.transition = transition;
            this.exit = exit;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------------------------------

    /** Mob key ({@code ferret, red_panda, otter, shima_enaga, snail}) of a CAC entity, or null for anything else. */
    @Nullable
    public static String mobKey(@Nullable Entity e) {
        if (e == null) return null;
        try {
            ResourceLocation id = EntityType.getKey(e.getType());
            if (id == null || !CAC_NAMESPACE.equals(id.getNamespace())) return null;
            String path = id.getPath();
            return CLIPS.containsKey(path) ? path : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The animation a CAC predicate should play for this sleeping mob, or null to leave CAC in control.
     * Pure: no controller side effects (see {@link #pickAndTune}).
     */
    @Nullable
    public static RawAnimation pick(String mob, Entity e, boolean isBaby, boolean inWater) {
        Choice c = resolve(mob, e, isBaby, inWater, null);
        return c == null ? null : c.raw;
    }

    /**
     * {@link #pick} plus the controller housekeeping the hooks need, applied to {@code controller}
     * (may be null): transition length for the chosen clip, playback speed while a BB clip plays, and
     * the hand-back (CAC's default transition and speed 1) the first time a BB clip stops being chosen.
     * The caller still calls {@code controller.setAnimation(result)} (or returns it to CAC's caller).
     */
    @Nullable
    public static RawAnimation pickAndTune(String mob, Entity e, boolean isBaby, boolean inWater,
                                           @Nullable AnimationController<?> controller) {
        Choice c;
        try {
            c = resolve(mob, e, isBaby, inWater, controller);
            // The exit clip plays once; when it has finished, give control back to CAC.
            if (c != null && c.exit && controller != null
                    && controller.hasAnimationFinished() && c.raw.equals(controller.getCurrentRawAnimation())) {
                c = null;
            }
        } catch (Throwable t) {
            c = null;
        }
        if (controller != null) {
            try {
                if (c != null) {
                    controller.transitionLength(c.transition);
                    double s = speed();
                    if (controller.getAnimationSpeed() != s) controller.setAnimationSpeed(s);
                } else {
                    handBack(controller);
                }
            } catch (Throwable ignored) {
                // cosmetic
            }
        }
        return c == null ? null : c.raw;
    }

    /**
     * Gives a controller back to CAC when a BB sleep clip was its last clip: CAC's default transition
     * (CAC's otter and snail controllers never set one themselves) and speed 1. No-op otherwise. The
     * hooks call it directly when one of their own guards (digging, sitting, eating, ...) keeps them
     * from asking {@link #pickAndTune}.
     */
    public static void handBack(@Nullable AnimationController<?> controller) {
        try {
            if (controller != null && isBbClip(controller.getCurrentRawAnimation())) {
                controller.transitionLength(CAC_DEFAULT_TRANSITION);
                if (controller.getAnimationSpeed() != 1.0D) controller.setAnimationSpeed(1.0D);
            }
        } catch (Throwable ignored) {
            // cosmetic
        }
    }

    /**
     * Cheap pre-check for the hooks (runs every frame for every awake mob): true only when the mob is
     * asleep, recently woke, or its controller still holds a BB clip that must be handed back.
     */
    public static boolean relevant(Entity e, @Nullable AnimationController<?> controller) {
        try {
            if (CacSleepClientCache.isAsleep(e)) return true;
            long wake = CacSleepClientCache.wakeTick(e);
            // longest possible exit window: (1.0 s clip + 3 transition ticks) at speed 0.25 = 92 ticks (+ slack)
            if (wake > 0L && e.level().getGameTime() - wake <= MAX_EXIT_WINDOW_TICKS) return true;
            return controller != null && isBbClip(controller.getCurrentRawAnimation());
        } catch (Throwable t) {
            return false;
        }
    }

    /** True for a baby living entity (babies use their own baby sleep file, see the class comment). */
    public static boolean isBaby(@Nullable Entity e) {
        return e instanceof LivingEntity l && l.isBaby();
    }

    /** Playback speed multiplier from the client config (clamped 0.25..3). */
    public static double speed() {
        double s = SleepAnimationClientConfig.speedMultiplier();
        return Math.max(0.25D, Math.min(3.0D, s));
    }

    /**
     * Breathing strength from the client config (clamped 0..2). Applied after the controllers by
     * {@link #endModelPass}: the breath bone's scale s becomes {@code 1 + k * (s - 1)} while a BB
     * sleep clip is the controller's clip. Only the breath-scale channel is scaled (the follow and
     * twitch channels of clip-index.json are not: they move while the pose itself changes during
     * enter/exit, so scaling them about a fixed base would distort the transitions).
     */
    public static double breathingIntensity() {
        double k = SleepAnimationClientConfig.breathingIntensity();
        return Math.max(0.0D, Math.min(2.0D, k));
    }

    // ------------------------------------------------------------------------------------------
    // Resolution
    // ------------------------------------------------------------------------------------------

    @Nullable
    private static Choice resolve(String mob, Entity e, boolean baby, boolean inWater, @Nullable AnimationController<?> controller) {
        if (e == null || mob == null) return null;
        boolean asleep = CacSleepClientCache.isAsleep(e);
        long wake = asleep ? 0L : CacSleepClientCache.wakeTick(e);
        if (!asleep && wake <= 0L) return null;
        if (!SleepAnimationClientConfig.animEnabled()) return null;
        if (baby && !SleepAnimationClientConfig.babyClips()) return null;
        Map<String, double[]> variants = CLIPS.get(mob);
        if (variants == null) return null;

        boolean transitions = SleepAnimationClientConfig.enterExitTransitions();
        if (!asleep && !transitions) return null;

        String cfg = SleepAnimationClientConfig.variant(mob);
        if ("native".equals(cfg)) {
            // Only ferret, red panda and snail have a native sleep/hide clip; for the others "native" means the BB default.
            if (NATIVE_CLIP_MOBS.contains(mob)) return null;
            cfg = "auto";
        }
        String v;
        if ("auto".equals(cfg)) {
            if (SleepAnimationClientConfig.useNativeClips() && NATIVE_CLIP_MOBS.contains(mob)) return null;
            String playing = controller == null ? null : playingVariant(mob, controller.getCurrentRawAnimation());
            if (playing != null) {
                v = playing; // sticky: do not restart the chain when the otter bobs in and out of the water
            } else if ("otter".equals(mob)) {
                v = inWater ? "float" : "curl";
            } else {
                v = defaultVariant(mob);
            }
        } else {
            v = cfg;
            if ("otter".equals(mob) && "float".equals(v) && !inWater) v = "belly_up";
        }
        Anims a;
        int exitTicks;
        if (baby) {
            // The baby file is optional (it ships with the baby model wave): absent = CAC keeps its own clip, silently.
            BakedAnimations bakedBaby = bakedSleepFile(mob, true);
            if (bakedBaby == null) return null;
            String bv = pickBabyVariant(mob, v, bakedBaby);
            if (bv == null) return null;
            a = anims(mob, bv);
            if (a == null) return null;
            exitTicks = babyExitTicks(bakedBaby, bv, a.exitTicksBase);
        } else {
            a = anims(mob, v);
            if (a == null) a = anims(mob, defaultVariant(mob));
            if (a == null) return null;
            exitTicks = a.exitTicksBase;
        }
        // Never hand CAC a BB clip that GeckoLib cannot resolve (a missing clip leaves the controller stopped and
        // spams stdout; a missing animation FILE makes GeckoLib throw into the render).
        if (!clipsAvailable(mob, a.variant, e, baby)) return null;

        if (asleep) {
            return transitions
                    ? new Choice(a.enterLoop, 0, false)
                    : new Choice(a.loopOnly, DIRECT_LOOP_TRANSITION, false);
        }

        // Recently woke: play the exit clip for its (speed scaled) length, unless the mob is already walking away.
        // Only while the controller still holds a BB clip (the sleep loop, or the exit itself): once the exit has
        // finished and been handed back, CAC's own clip is current and the exit must not be picked again.
        if (controller != null && !isBbClip(controller.getCurrentRawAnimation())) return null;
        long now = e.level().getGameTime();
        // The controller spends EXIT_TRANSITION speed-scaled ticks in TRANSITIONING before the clip itself runs.
        int window = (int) Math.ceil((exitTicks + EXIT_TRANSITION) / speed()) + EXIT_WINDOW_SLACK;
        if (now < wake || now - wake > window) return null;
        if (e.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQR) return null;
        return new Choice(a.exit, EXIT_TRANSITION, true);
    }

    // ------------------------------------------------------------------------------------------
    // Baby clip helpers
    // ------------------------------------------------------------------------------------------

    /** The baked sleep file of a mob for the given age, or null when it is not baked (or GeckoLib is not ready). */
    @Nullable
    private static BakedAnimations bakedSleepFile(String mob, boolean baby) {
        try {
            return GeckoLibCache.getBakedAnimations().get(sleepFile(mob, baby));
        } catch (Throwable t) {
            return null;
        }
    }

    /** True when the baked file holds the enter, loop and exit clips of {@code variant}. */
    private static boolean hasClips(BakedAnimations baked, String variant) {
        String prefix = CLIP_PREFIX + variant + "_";
        return baked.getAnimation(prefix + "enter") != null
                && baked.getAnimation(prefix + "loop") != null
                && baked.getAnimation(prefix + "exit") != null;
    }

    /**
     * Variant a baby plays: {@code wanted} (configured or auto choice) when the baby file has all three of its
     * clips, else the first variant in the mob's table order that does, else null. Only the mob's known variant
     * names are considered (the config validation and {@link #playingVariant} assume them).
     */
    @Nullable
    private static String pickBabyVariant(String mob, @Nullable String wanted, BakedAnimations baked) {
        Map<String, double[]> variants = CLIPS.get(mob);
        if (variants == null) return null;
        if (wanted != null && variants.containsKey(wanted) && hasClips(baked, wanted)) return wanted;
        for (String candidate : variants.keySet()) {
            if (hasClips(baked, candidate)) return candidate;
        }
        return null;
    }

    /** Baked length of the baby exit clip in ticks (GeckoLib stores seconds * 20), clamped to {@link #MAX_BABY_EXIT_TICKS}. */
    private static int babyExitTicks(BakedAnimations baked, String variant, int fallbackTicks) {
        try {
            Animation exit = baked.getAnimation(CLIP_PREFIX + variant + "_exit");
            if (exit != null && exit.length() > 0.0D) {
                return Math.max(1, Math.min(MAX_BABY_EXIT_TICKS, (int) Math.ceil(exit.length())));
            }
        } catch (Throwable ignored) {
            // fall back to the adult table length
        }
        return fallbackTicks;
    }

    // ------------------------------------------------------------------------------------------
    // Availability of the BB clips (checked before any BB clip is handed to a CAC controller)
    // ------------------------------------------------------------------------------------------

    private static final class Availability {
        final boolean ok;
        /** The GeckoLibCache animation map this verdict was made against (a new map is created by every resource reload). */
        final WeakReference<Object> bakedMap;
        final long checkedAt;

        Availability(boolean ok, Object bakedMap, long checkedAt) {
            this.ok = ok;
            this.bakedMap = new WeakReference<>(bakedMap);
            this.checkedAt = checkedAt;
        }
    }

    private static final Map<String, Availability> AVAILABILITY = new ConcurrentHashMap<>();
    private static final Set<String> WARNED_UNAVAILABLE = ConcurrentHashMap.newKeySet();

    /**
     * True when the enter/loop/exit clips of {@code mob}/{@code variant} will resolve in GeckoLib: the model of
     * {@code e} really returns the BB sleep file (the adult one, or the baby one when {@code baby}) from
     * {@code getAnimationResourceFallbacks} (the resource mixin applied), that file is baked in
     * {@link GeckoLibCache}, and it holds the three clips. Adult and baby verdicts are cached separately.
     *
     * <p>The verdict is cached per mob and variant (no entity is retained) and re-made when the GeckoLib animation
     * map instance changes, i.e. after every resource reload (GeckoLibCache.reload swaps in a new map), so a late
     * bake or a removed file is noticed without an event hook. A negative verdict is also re-checked every
     * {@link #UNAVAILABLE_RECHECK_NANOS}; a positive one stays valid for the same map. One WARN per mob and variant.
     * The only RawAnimations this class ever hands out come from {@link #resolve}, which calls this first.
     */
    private static boolean clipsAvailable(String mob, String variant, Entity e, boolean baby) {
        try {
            Object baked = GeckoLibCache.getBakedAnimations();
            String key = (baby ? "baby:" : "") + mob + ":" + variant;
            long now = System.nanoTime();
            Availability a = AVAILABILITY.get(key);
            if (a != null && a.bakedMap.get() == baked && (a.ok || now - a.checkedAt < UNAVAILABLE_RECHECK_NANOS)) {
                return a.ok;
            }
            String problem = availabilityProblem(mob, variant, e, baby);
            AVAILABILITY.put(key, new Availability(problem == null, baked, now));
            if (problem != null && WARNED_UNAVAILABLE.add(key)) {
                LOGGER.warn("[BuildingBridges] CAC {}{} sleep animation '{}' disabled (CAC keeps its own animation, re-checked periodically): {}",
                        baby ? "baby " : "", mob, variant, problem);
            }
            return problem == null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Null when everything resolves, else a short reason. */
    @Nullable
    private static String availabilityProblem(String mob, String variant, Entity e, boolean baby) {
        ResourceLocation file = sleepFile(mob, baby);
        BakedAnimations baked = GeckoLibCache.getBakedAnimations().get(file);
        if (baked == null) return "animation file " + file + " is not baked by GeckoLib (missing, failed to load, or a resource reload is running)";
        boolean hooked = false;
        for (ResourceLocation rl : modelFallbacks(e)) {
            if (file.equals(rl)) {
                hooked = true;
                break;
            }
        }
        if (!hooked) return "the model does not return " + file + " from getAnimationResourceFallbacks (CritterSleepAnimationResourceMixin not applied)";
        String prefix = CLIP_PREFIX + variant + "_";
        for (String kind : new String[] {"enter", "loop", "exit"}) {
            if (baked.getAnimation(prefix + kind) == null) return "clip " + prefix + kind + " is missing from " + file;
        }
        return null;
    }

    /** What the entity's own renderer model returns from GeckoLib's fallback hook (empty when it is not a Geo renderer). */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static ResourceLocation[] modelFallbacks(Entity e) {
        if (!(e instanceof GeoAnimatable animatable)) return NO_FALLBACKS;
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e);
        if (!(renderer instanceof GeoRenderer<?> geo)) return NO_FALLBACKS;
        GeoModel model = geo.getGeoModel();
        ResourceLocation[] fallbacks = model == null ? null : model.getAnimationResourceFallbacks(animatable);
        return fallbacks == null ? NO_FALLBACKS : fallbacks;
    }

    private static ResourceLocation sleepFile(String mob, boolean baby) {
        return new ResourceLocation("buildingbridges",
                "animations/entity/cac/" + (baby ? "baby_" : "") + mob + "_sleep.animation.json");
    }

    private static boolean isBbClip(@Nullable RawAnimation raw) {
        String name = firstStageName(raw);
        return name != null && name.startsWith(CLIP_PREFIX);
    }

    @Nullable
    private static String firstStageName(@Nullable RawAnimation raw) {
        if (raw == null) return null;
        List<RawAnimation.Stage> stages = raw.getAnimationStages();
        if (stages.isEmpty()) return null;
        return stages.get(0).animationName();
    }

    /** Variant of the BB clip currently set on a controller ({@code bb_sleep_<v>_<kind>}), if valid for {@code mob}. */
    @Nullable
    private static String playingVariant(String mob, @Nullable RawAnimation raw) {
        String name = firstStageName(raw);
        if (name == null || !name.startsWith(CLIP_PREFIX)) return null;
        int end = name.lastIndexOf('_');
        if (end <= CLIP_PREFIX.length()) return null;
        String v = name.substring(CLIP_PREFIX.length(), end);
        Map<String, double[]> variants = CLIPS.get(mob);
        return variants != null && variants.containsKey(v) ? v : null;
    }

    // ------------------------------------------------------------------------------------------
    // Model pass (head-look suppression + breathing intensity), used by Critter*ModelSleepMixin
    // ------------------------------------------------------------------------------------------

    /**
     * True while any controller of the animatable is playing one of the BB sleep clips (clip set and
     * controller not stopped). This is the exact condition under which CAC's head-look/overwrite code
     * must be neutralised and the breathing intensity applied; in {@code native} mode it is false and
     * CAC stays pure.
     */
    public static boolean bbClipActive(GeoAnimatable animatable, long instanceId) {
        try {
            AnimatableManager<GeoAnimatable> manager = animatable.getAnimatableInstanceCache().getManagerForId(instanceId);
            if (manager == null) return false;
            for (AnimationController<GeoAnimatable> c : manager.getAnimationControllers().values()) {
                if (c.getAnimationState() != AnimationController.State.STOPPED && isBbClip(c.getCurrentRawAnimation())) {
                    return true;
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
        return false;
    }

    /**
     * HEAD of a CAC model's {@code setCustomAnimations}: runs the one-shot rig audit for adults and, if a
     * BB clip is active, copies the XYZ rotations of {@code bones} (which at this point hold the
     * controller output) into {@code buf} (3 floats per bone). Returns whether the pass is active, i.e.
     * whether {@link #endModelPass} must run.
     */
    public static boolean beginModelPass(GeoModel<?> model, GeoAnimatable animatable, long instanceId,
                                         String[] bones, float[] buf) {
        try {
            if (!(animatable instanceof Entity e) || !relevant(e, null) || !bbClipActive(animatable, instanceId)) return false;
            for (int i = 0; i < bones.length; i++) {
                CoreGeoBone b = model.getAnimationProcessor().getBone(bones[i]);
                if (b == null) {
                    buf[i * 3] = Float.NaN;
                    continue;
                }
                buf[i * 3] = b.getRotX();
                buf[i * 3 + 1] = b.getRotY();
                buf[i * 3 + 2] = b.getRotZ();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * TAIL of {@code setCustomAnimations}: puts back the rotations CAC's model code overwrote
     * (head look, pitch overrides) and applies {@link #breathingIntensity} to {@code breathBone}.
     * Safe because the controller already stored its bone snapshots before CAC's overwrite, so
     * nothing here feeds back into the next frame's blending.
     */
    public static void endModelPass(GeoModel<?> model, String[] bones, float[] buf, String breathBone) {
        try {
            for (int i = 0; i < bones.length; i++) {
                if (Float.isNaN(buf[i * 3])) continue;
                CoreGeoBone b = model.getAnimationProcessor().getBone(bones[i]);
                if (b == null) continue;
                b.setRotX(buf[i * 3]);
                b.setRotY(buf[i * 3 + 1]);
                b.setRotZ(buf[i * 3 + 2]);
            }
            double k = breathingIntensity();
            if (k != 1.0D && breathBone != null) {
                CoreGeoBone b = model.getAnimationProcessor().getBone(breathBone);
                if (b != null) {
                    b.setScaleX((float) (1.0D + k * (b.getScaleX() - 1.0D)));
                    b.setScaleY((float) (1.0D + k * (b.getScaleY() - 1.0D)));
                    b.setScaleZ((float) (1.0D + k * (b.getScaleZ() - 1.0D)));
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
    }

    /**
     * One-shot rig audit (idea of the Naturalist vulture mixin): GeckoLib silently ignores a keyed bone that
     * does not exist, so a bone renamed between the CAC dev tree and the deployed jar would turn the
     * animation into an invisible no-op. Logs one WARN per missing bone. Called from the resource
     * fallback lookup, i.e. while the adult model's processor is active.
     */
    public static void auditRigOnce(String mob, GeoModel<?> model) {
        try {
            if (!AUDITED.add(mob)) return;
            String[] bones = AUDIT_BONES.get(mob);
            if (bones == null) return;
            for (String bone : bones) {
                if (model.getAnimationProcessor().getBone(bone) == null && WARNED_BONES.add(mob + "/" + bone)) {
                    LOGGER.warn("[BuildingBridges] CAC {} sleep animation bone '{}' did not resolve in the runtime rig; "
                            + "channels targeting it will be ignored (reference CAC dev tree, check the deployed jar)", mob, bone);
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
    }

    // ------------------------------------------------------------------------------------------
    // Reflection reads of CAC state (no compile dependency, soft-fail)
    // ------------------------------------------------------------------------------------------

    private static final Map<String, Optional<Method>> METHODS = new ConcurrentHashMap<>();
    private static final Set<String> WARNED_METHODS = ConcurrentHashMap.newKeySet();

    @Nullable
    private static Method method(Object target, String name) {
        String key = target.getClass().getName() + "#" + name;
        Optional<Method> m = METHODS.computeIfAbsent(key, k -> {
            try {
                return Optional.of(target.getClass().getMethod(name));
            } catch (Throwable t) {
                if (WARNED_METHODS.add(k)) {
                    LOGGER.warn("[BuildingBridges] CAC sleep animation: method {} not found; the related guard is skipped", k);
                }
                return Optional.empty();
            }
        });
        return m.orElse(null);
    }

    /** Calls a public no-arg boolean getter of a CAC entity; false when absent or failing. */
    public static boolean flag(Object target, String name) {
        try {
            Method m = method(target, name);
            if (m == null) return false;
            Object r = m.invoke(target);
            return r instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Calls a public no-arg int getter of a CAC entity; {@code fallback} when absent or failing. */
    public static int intValue(Object target, String name, int fallback) {
        try {
            Method m = method(target, name);
            if (m == null) return fallback;
            Object r = m.invoke(target);
            return r instanceof Number n ? n.intValue() : fallback;
        } catch (Throwable t) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Resource fallback support (CritterSleepAnimationResourceMixin)
    // ------------------------------------------------------------------------------------------

    private static final ResourceLocation[] NO_FALLBACKS = new ResourceLocation[0];
    private static final Map<String, ResourceLocation[]> FALLBACKS = new ConcurrentHashMap<>();
    /** Immutable one-element arrays only; the baked-file check that gates their use is live, not cached. */
    private static final Map<String, ResourceLocation[]> BABY_FALLBACKS = new ConcurrentHashMap<>();

    /**
     * The animation-resource fallbacks for a CAC entity: the BB sleep file for ADULTS of the five mobs; for
     * BABIES of the five mobs the baby sleep file, but ONLY while it is baked (live check, never cached) and the
     * client config {@code babyClips} is on; an empty array for everything else (what GeckoLib's default returns).
     *
     * <p>The baked check is a crash guard, not just a nicety: GeoModel.getAnimation (GeoModel.java:141-160)
     * throws "Unable to find animation file" when the LAST fallback is not baked and a clip name misses the
     * primary file, so an unconditional baby fallback would turn any CAC clip missing from a baby animation
     * file into a render exception.
     */
    public static ResourceLocation[] fallbacksFor(Object animatable, GeoModel<?> model) {
        try {
            if (!(animatable instanceof Entity e)) return NO_FALLBACKS;
            String mob = mobKey(e);
            if (mob == null) return NO_FALLBACKS;
            if (e instanceof AgeableMob am && am.isBaby()) {
                // The baby sleep clips are authored for Added Sugar's Tiny Takeover baby rigs; without that pack the old
                // CAC baby rigs (different pivots, no body_2 on some) would show them wrongly posed.
                if (!SleepAnimationClientConfig.babyClips()
                        || !com.temog.notminelegacy.buildingbridges.compat.AddedSugarBabyPacks.isRegistered("cac_tiny_takeover")
                        || bakedSleepFile(mob, true) == null) return NO_FALLBACKS;
                return BABY_FALLBACKS.computeIfAbsent(mob, k -> new ResourceLocation[] {sleepFile(k, true)});
            }
            auditRigOnce(mob, model);
            return FALLBACKS.computeIfAbsent(mob, k -> new ResourceLocation[] {sleepFile(k, false)});
        } catch (Throwable t) {
            return NO_FALLBACKS;
        }
    }
}
