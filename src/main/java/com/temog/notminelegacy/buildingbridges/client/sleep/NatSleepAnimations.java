package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Client-side sleep pose of the Naturalist mobs Building Bridges puts to sleep (wave B1): while the
 * server-synced state ({@link CacSleepClientCache}) says asleep, the mob's own GeckoLib controller plays the
 * mob's OWN Naturalist clip, which Naturalist ships but never plays:
 * <ul>
 *   <li>deer: {@code animation.sf_nba.deer.rest} in {@code naturalist:animations/deer.rp_anim.json}</li>
 *   <li>lizard: {@code animation.sf_nba.lizard.sleep} in {@code naturalist:animations/lizard.rp_anim.json}</li>
 * </ul>
 * No BB animation file. Both clips are single-frame static poses (no keyframe timeline, so no breathing motion;
 * the loop seam is invisible). Enter = a {@code lieDownTicks} controller blend; exit = hand-back to Naturalist's
 * own predicate with its own transition (deer 5 ticks, lizard 0 = instant).
 *
 * <p><b>Wave 2.</b> The duck uses the same native-clip path ({@link #DUCK}: {@code animation.sf_nba.duck.sit}). The
 * boar and the hippo have no Naturalist sleep clip, so they play BB-authored clips ({@link BbClip}: {@code bb_sleep_lie_enter
 * -> loop}, then {@code exit} on waking) from {@code buildingbridges:animations/entity/nat/<mob>_sleep.animation.json},
 * made resolvable on Naturalist's model by the model mixin's {@code getAnimationResourceFallbacks} override (same
 * mechanism as {@code CritterSleepAnimationResourceMixin}; Naturalist has no shared model base class, so one override
 * per model).
 *
 * <p>Separate from {@link CacSleepAnimations} on purpose: that class keys on the CAC namespace and on BB's own
 * {@code bb_sleep_} clip files and chains; none of that applies here, and keeping it apart leaves the CAC path
 * byte-identical. Referenced only from the {@code mixin/client/Naturalist*Sleep*Mixin} classes.
 *
 * <p>Baby rule: a fawn never plays {@code deer.rest} (the clip is authored for the adult rig; on
 * {@code fawn.geo.json} its {@code root -10} buries the fawn). The server does not put fawns to sleep anyway.
 *
 * <p>Clip guard: before a clip is ever handed to a controller, the Naturalist animation file must be baked and
 * hold that clip name (a missing clip would stop the controller and spam the log). The verdict is cached per
 * GeckoLib baked-map instance (a resource reload makes a new map) and a negative one is re-checked every few
 * seconds. One WARN per clip. Everything soft-fails to "leave Naturalist in control".
 */
public final class NatSleepAnimations {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long UNAVAILABLE_RECHECK_NANOS = 3_000_000_000L;

    private NatSleepAnimations() {}

    /** One Naturalist sleeper: its own clip, its own controller transition (for the hand-back) and baby rule. */
    public static final class Clip {
        final String mob;
        final ResourceLocation file;
        final String clipName;
        final RawAnimation raw;
        final int naturalistTransition;
        final boolean babies;

        Clip(String mob, String clipName, int naturalistTransition, boolean babies) {
            this.mob = mob;
            this.file = new ResourceLocation("naturalist", "animations/" + mob + ".rp_anim.json");
            this.clipName = clipName;
            this.raw = RawAnimation.begin().thenLoop(clipName);
            this.naturalistTransition = naturalistTransition;
            this.babies = babies;
        }
    }

    /** Deer: {@code new AnimationController<>(this, "controller", 5, this::predicate)} (javap Deer.registerControllers). */
    public static final Clip DEER = new Clip("deer", "animation.sf_nba.deer.rest", 5, false);
    /** Lizard: {@code new AnimationController<>(this, "controller", 0, this::predicate)} (javap Lizard.registerControllers). */
    public static final Clip LIZARD = new Clip("lizard", "animation.sf_nba.lizard.sleep", 0, true);
    /**
     * Duck (wave 2): {@code animation.sf_nba.duck.sit} lives in {@code duck.rp_anim.json} (static pose: root -5 px, legs
     * folded -90 X) but is not one of Duck's RawAnimations (javap Duck.&lt;clinit&gt;: idle, walk, swim, flap only).
     * {@code new AnimationController<>(this, "controller", 5, this::predicate)} (javap Duck.registerControllers). Babies
     * excluded (the server never puts a duckling to sleep; the clip is authored for the adult rig).
     */
    public static final Clip DUCK = new Clip("duck", "animation.sf_nba.duck.sit", 5, false);

    // ------------------------------------------------------------------------------------------
    // Predicate hook API
    // ------------------------------------------------------------------------------------------

    /**
     * Cheap pre-check (runs every frame for every awake deer/lizard): true when the mob is asleep or its
     * controller still holds the sleep clip (so it must be handed back).
     */
    public static boolean relevant(Clip clip, Entity e, @Nullable AnimationController<?> controller) {
        try {
            if (CacSleepClientCache.isAsleep(e)) return true;
            return controller != null && isClip(clip, controller.getCurrentRawAnimation());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The clip to play now (with the controller tuned for it), or null after handing the controller back to
     * Naturalist. The caller sets the returned animation and returns {@code PlayState.CONTINUE}.
     */
    @Nullable
    public static RawAnimation pickAndTune(Clip clip, Entity e, @Nullable AnimationController<?> controller) {
        boolean play;
        try {
            play = wantsClip(clip, e);
        } catch (Throwable t) {
            play = false;
        }
        if (controller == null) return play ? clip.raw : null;
        try {
            if (play) {
                controller.transitionLength(AmNatSleepClientConfig.lieDownTicks());
                if (controller.getAnimationSpeed() != 1.0D) controller.setAnimationSpeed(1.0D);
                return clip.raw;
            }
            handBack(clip, controller);
        } catch (Throwable ignored) {
            // cosmetic
        }
        return null;
    }

    /** Restores Naturalist's own controller transition when the sleep clip was the controller's last clip. */
    public static void handBack(Clip clip, @Nullable AnimationController<?> controller) {
        try {
            if (controller != null && isClip(clip, controller.getCurrentRawAnimation())) {
                controller.transitionLength(clip.naturalistTransition);
            }
        } catch (Throwable ignored) {
            // cosmetic
        }
    }

    private static boolean wantsClip(Clip clip, Entity e) {
        if (!CacSleepClientCache.isAsleep(e)) return false;
        if (!AmNatSleepClientConfig.animEnabled() || !AmNatSleepClientConfig.useNativeClipsForNatSleepers()) return false;
        if (!clip.babies && e instanceof LivingEntity l && l.isBaby()) return false;
        return clipAvailable(clip);
    }

    // ------------------------------------------------------------------------------------------
    // Model pass (keeps Naturalist's head-look writes off the sleep pose)
    // ------------------------------------------------------------------------------------------

    /**
     * HEAD of the Naturalist model's {@code setCustomAnimations} bridge: when the sleep clip is active on any
     * controller of the animatable, copies the XYZ rotations of {@code bones} (which hold the controller output
     * at that point) into {@code buf}. Returns whether {@link #endModelPass} must run.
     */
    public static boolean beginModelPass(Clip clip, GeoModel<?> model, GeoAnimatable animatable, long instanceId,
                                         String[] bones, float[] buf) {
        try {
            if (!(animatable instanceof Entity) || !clipActive(clip, animatable, instanceId)) return false;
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

    /** TAIL of the bridge: puts back the rotations Naturalist's head-look code overwrote. No breathing bone. */
    public static void endModelPass(GeoModel<?> model, String[] bones, float[] buf) {
        CacSleepAnimations.endModelPass(model, bones, buf, null);
    }

    /** True while a controller of the animatable plays the sleep clip (clip set and controller not stopped). */
    public static boolean clipActive(Clip clip, GeoAnimatable animatable, long instanceId) {
        try {
            AnimatableManager<GeoAnimatable> manager = animatable.getAnimatableInstanceCache().getManagerForId(instanceId);
            if (manager == null) return false;
            for (AnimationController<GeoAnimatable> c : manager.getAnimationControllers().values()) {
                if (c.getAnimationState() != AnimationController.State.STOPPED && isClip(clip, c.getCurrentRawAnimation())) {
                    return true;
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------
    // Wave 2: Building Bridges' OWN clip file on a Naturalist model (boar, hippo: Naturalist ships no sleep clip)
    // ------------------------------------------------------------------------------------------

    /** Prefix of every clip name in the BB Naturalist sleep files (no collision with any {@code animation.sf_nba.*} clip). */
    public static final String BB_CLIP_PREFIX = "bb_sleep_";
    /** Transition into the exit clip (CAC value). */
    private static final int BB_EXIT_TRANSITION = 3;
    /** Extra ticks the post-wake window stays open beyond the exit clip (plus transition). */
    private static final int BB_EXIT_WINDOW_SLACK = 2;
    /** Longest exit clip honoured (ticks); a longer one is cut at this length. */
    private static final int MAX_BB_EXIT_TICKS = 40;
    /** Upper bound of the post-wake window used by {@link #relevant(BbClip, Entity, AnimationController)}. */
    private static final int MAX_BB_EXIT_WINDOW_TICKS = MAX_BB_EXIT_TICKS + BB_EXIT_TRANSITION + BB_EXIT_WINDOW_SLACK;
    /** Squared horizontal speed above which a woken mob is treated as already walking (no exit clip; CAC value). */
    private static final double MOVING_SPEED_SQR = 0.0004D;

    /**
     * One Naturalist sleeper that plays BB-authored clips: file
     * {@code buildingbridges:animations/entity/nat/<mob>_sleep.animation.json} with {@code bb_sleep_<variant>_enter},
     * {@code _loop} and {@code _exit}. The file is made resolvable on the Naturalist model by the model mixin's
     * {@code getAnimationResourceFallbacks} override ({@link #bbFallbacksFor}); Naturalist's own file stays primary, so
     * nothing Naturalist plays can change.
     */
    public static final class BbClip {
        final String mob;
        final ResourceLocation file;
        final String enterName;
        final String loopName;
        final String exitName;
        final RawAnimation enterLoop;
        final RawAnimation loopOnly;
        final RawAnimation exitOnce;
        final int naturalistTransition;
        final ResourceLocation[] fallbacks;
        /** Per-mob client pose toggle (wave 3b/3c); boar and hippo have none (always true). */
        final BooleanSupplier poseToggle;

        BbClip(String mob, String variant, int naturalistTransition) {
            this(mob, variant, naturalistTransition, () -> true);
        }

        BbClip(String mob, String variant, int naturalistTransition, BooleanSupplier poseToggle) {
            this.poseToggle = poseToggle;
            this.mob = mob;
            this.file = new ResourceLocation("buildingbridges", "animations/entity/nat/" + mob + "_sleep.animation.json");
            String p = BB_CLIP_PREFIX + variant + "_";
            this.enterName = p + "enter";
            this.loopName = p + "loop";
            this.exitName = p + "exit";
            this.enterLoop = RawAnimation.begin().then(enterName, Animation.LoopType.PLAY_ONCE).thenLoop(loopName);
            this.loopOnly = RawAnimation.begin().thenLoop(loopName);
            this.exitOnce = RawAnimation.begin().then(exitName, Animation.LoopType.PLAY_ONCE);
            this.naturalistTransition = naturalistTransition;
            this.fallbacks = new ResourceLocation[] {file};
        }
    }

    /** Boar: {@code new AnimationController<>(this, "controller", 10, this::predicate)} (javap Boar.registerControllers). */
    public static final BbClip BOAR_BB = new BbClip("boar", "lie", 10);
    /** Hippo: {@code new AnimationController<>(this, "controller", 5, this::predicate)}; {@code attackController} untouched. */
    public static final BbClip HIPPO_BB = new BbClip("hippo", "lie", 5);
    /**
     * Alligator (wave 3b/3c): {@code new AnimationController<>(this, "controller", 5, this::predicate)} (javap
     * Alligator.registerControllers, 5.0pre4); {@code attackController} (bite, transition 2) untouched. Gated by the
     * client key {@code alligatorPose}.
     */
    public static final BbClip ALLIGATOR_BB = new BbClip("alligator", "lie", 5, AmNatSleepClientConfig::alligatorPose);
    /**
     * Giraffe (wave 3d): {@code new AnimationController<>(this, "controller", 4, this::predicate)} (javap
     * Giraffe.registerControllers, 5.0pre4; its only controller). Unlike the other BB clips these key {@code head} (the
     * whole upper neck), which the model mixin saves and restores around Naturalist's look-at. Gated by the client key
     * {@code giraffePose}.
     */
    public static final BbClip GIRAFFE_BB = new BbClip("giraffe", "lie", 4, AmNatSleepClientConfig::giraffePose);

    private static final ResourceLocation[] NO_FALLBACKS = new ResourceLocation[0];

    /**
     * Fallbacks for the model mixin's {@code getAnimationResourceFallbacks}: the BB file for an ADULT, but only while
     * GeckoLib has it baked (LIVE check, never cached). Crash guard: {@code GeoModel.getAnimation} (GeckoLib 4.8.2,
     * javap offsets 122-160) throws "Unable to find animation file" when a clip misses the primary file and the LAST
     * fallback is not baked; with this guard a missing BB file is exactly GeckoLib's default (empty array). Babies always
     * get the empty array (the clips are authored for the adult rig).
     */
    public static ResourceLocation[] bbFallbacksFor(BbClip clip, Object animatable) {
        try {
            if (!(animatable instanceof Entity)) return NO_FALLBACKS;
            if (animatable instanceof LivingEntity l && l.isBaby()) return NO_FALLBACKS;
            return GeckoLibCache.getBakedAnimations().get(clip.file) != null ? clip.fallbacks : NO_FALLBACKS;
        } catch (Throwable t) {
            return NO_FALLBACKS;
        }
    }

    /** Cheap pre-check: asleep, recently woke (exit window), or the controller still holds one of this mob's BB clips. */
    public static boolean relevant(BbClip clip, Entity e, @Nullable AnimationController<?> controller) {
        try {
            if (CacSleepClientCache.isAsleep(e)) return true;
            long wake = CacSleepClientCache.wakeTick(e);
            if (wake > 0L && e.level().getGameTime() - wake <= MAX_BB_EXIT_WINDOW_TICKS) return true;
            return controller != null && isBbClip(clip, controller.getCurrentRawAnimation());
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The BB clip to play now (controller tuned for it), or null after handing the controller back to Naturalist.
     * Asleep: {@code enter (once) -> loop} with transition 0 (GeckoLib 4.8.2 keeps stale bone snapshots across a queued
     * hand-over, so a blend into a chain pops; CAC lesson), or the loop alone with a {@code lieDownTicks} blend when the
     * file has no enter clip. Woke: the exit clip once (transition {@value #BB_EXIT_TRANSITION}) for its baked length,
     * unless the mob already walks away or the file has no exit clip; then Naturalist's own transition is restored.
     */
    @Nullable
    public static RawAnimation pickAndTune(BbClip clip, Entity e, @Nullable AnimationController<?> controller) {
        BbChoice c;
        try {
            c = resolveBb(clip, e, controller);
            if (c != null && c.exit && controller != null
                    && controller.hasAnimationFinished() && c.raw.equals(controller.getCurrentRawAnimation())) {
                c = null; // exit played to the end: give control back
            }
        } catch (Throwable t) {
            c = null;
        }
        if (controller == null) return c == null ? null : c.raw;
        try {
            if (c != null) {
                controller.transitionLength(c.transition);
                if (controller.getAnimationSpeed() != 1.0D) controller.setAnimationSpeed(1.0D);
                return c.raw;
            }
            handBack(clip, controller);
        } catch (Throwable ignored) {
            // cosmetic
        }
        return null;
    }

    /** Restores Naturalist's controller transition when one of this mob's BB clips was the controller's last clip. */
    public static void handBack(BbClip clip, @Nullable AnimationController<?> controller) {
        try {
            if (controller != null && isBbClip(clip, controller.getCurrentRawAnimation())) {
                controller.transitionLength(clip.naturalistTransition);
            }
        } catch (Throwable ignored) {
            // cosmetic
        }
    }

    /** HEAD of the model bridge (see {@link #beginModelPass(Clip, GeoModel, GeoAnimatable, long, String[], float[])}). */
    public static boolean beginModelPass(BbClip clip, GeoModel<?> model, GeoAnimatable animatable, long instanceId,
                                         String[] bones, float[] buf) {
        try {
            if (!(animatable instanceof Entity) || !bbClipActive(clip, animatable, instanceId)) return false;
            auditRigOnce(clip, model);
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
     * TAIL of a model bridge for a clip that does NOT key {@code bones} (hippo BB clips, duck {@code sit}): puts each
     * bone's rotation back to its bind pose ({@code getInitialSnapshot}). It does not restore the HEAD value: GeckoLib
     * 4.8.2 {@code GeoBone.setRotX/Y/Z} call {@code markRotationAsChanged} (javap), so after Naturalist's look-at write
     * the untouched-bone reset may skip that bone, and the HEAD value could then be the look angle from when the mob fell
     * asleep. Rotation only; scale is never touched.
     */
    public static void endModelPassToRest(GeoModel<?> model, String[] bones) {
        try {
            for (String name : bones) {
                CoreGeoBone b = model.getAnimationProcessor().getBone(name);
                if (b == null) continue;
                software.bernie.geckolib.core.state.BoneSnapshot rest = b.getInitialSnapshot();
                if (rest == null) continue;
                b.setRotX(rest.getRotX());
                b.setRotY(rest.getRotY());
                b.setRotZ(rest.getRotZ());
            }
        } catch (Throwable t) {
            // cosmetic
        }
    }

    /** True while a controller of the animatable plays one of this mob's BB clips (set and not stopped). */
    public static boolean bbClipActive(BbClip clip, GeoAnimatable animatable, long instanceId) {
        try {
            AnimatableManager<GeoAnimatable> manager = animatable.getAnimatableInstanceCache().getManagerForId(instanceId);
            if (manager == null) return false;
            for (AnimationController<GeoAnimatable> c : manager.getAnimationControllers().values()) {
                if (c.getAnimationState() != AnimationController.State.STOPPED && isBbClip(clip, c.getCurrentRawAnimation())) {
                    return true;
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
        return false;
    }

    private record BbChoice(RawAnimation raw, int transition, boolean exit) {}

    @Nullable
    private static BbChoice resolveBb(BbClip clip, Entity e, @Nullable AnimationController<?> controller) {
        boolean asleep = CacSleepClientCache.isAsleep(e);
        long wake = asleep ? 0L : CacSleepClientCache.wakeTick(e);
        if (!asleep && wake <= 0L) return null;
        if (!AmNatSleepClientConfig.animEnabled() || !AmNatSleepClientConfig.useBbClipsForNatSleepers()) return null;
        if (!clip.poseToggle.getAsBoolean()) return null;
        if (e instanceof LivingEntity l && l.isBaby()) return null;
        BbFile f = bbFile(clip, e);
        if (f == null) return null;
        if (asleep) {
            return f.enter
                    ? new BbChoice(clip.enterLoop, 0, false)
                    : new BbChoice(clip.loopOnly, AmNatSleepClientConfig.lieDownTicks(), false);
        }
        // Recently woke: the exit clip only while the controller still holds a BB clip (the loop, or the exit itself).
        if (!f.exit) return null;
        if (controller != null && !isBbClip(clip, controller.getCurrentRawAnimation())) return null;
        long now = e.level().getGameTime();
        int window = f.exitTicks + BB_EXIT_TRANSITION + BB_EXIT_WINDOW_SLACK;
        if (now < wake || now - wake > window) return null;
        if (e.getDeltaMovement().horizontalDistanceSqr() > MOVING_SPEED_SQR) return null;
        return new BbChoice(clip.exitOnce, BB_EXIT_TRANSITION, true);
    }

    private static boolean isBbClip(BbClip clip, @Nullable RawAnimation raw) {
        if (raw == null) return false;
        List<RawAnimation.Stage> stages = raw.getAnimationStages();
        if (stages.isEmpty()) return false;
        String name = stages.get(0).animationName();
        return clip.enterName.equals(name) || clip.loopName.equals(name) || clip.exitName.equals(name);
    }

    /** Verdict on the BB file of a mob for one GeckoLib baked map: loop present (required), enter/exit optional. */
    private record BbFile(boolean enter, boolean exit, int exitTicks) {}

    private static final class BbAvailability {
        @Nullable final BbFile file;
        final WeakReference<Object> bakedMap;
        final long checkedAt;

        BbAvailability(@Nullable BbFile file, Object bakedMap, long checkedAt) {
            this.file = file;
            this.bakedMap = new WeakReference<>(bakedMap);
            this.checkedAt = checkedAt;
        }
    }

    private static final Map<String, BbAvailability> BB_AVAILABILITY = new ConcurrentHashMap<>();
    private static final Set<String> BB_WARNED = ConcurrentHashMap.newKeySet();
    private static final Set<String> BB_AUDITED = ConcurrentHashMap.newKeySet();

    /**
     * The verdict for {@code clip} (null = do not play): the BB file is baked, the entity's renderer model really returns
     * it from {@code getAnimationResourceFallbacks} (the model mixin applied) and it holds the loop clip. Cached per mob
     * and baked-map instance (a resource reload makes a new map); a negative verdict is re-checked every few seconds.
     * One WARN per mob. The only BB RawAnimations this class hands out come from {@link #resolveBb}, which calls this.
     */
    @Nullable
    private static BbFile bbFile(BbClip clip, Entity e) {
        try {
            Map<ResourceLocation, BakedAnimations> baked = GeckoLibCache.getBakedAnimations();
            long now = System.nanoTime();
            BbAvailability a = BB_AVAILABILITY.get(clip.mob);
            if (a != null && a.bakedMap.get() == baked && (a.file != null || now - a.checkedAt < UNAVAILABLE_RECHECK_NANOS)) {
                return a.file;
            }
            String problem = null;
            BbFile verdict = null;
            BakedAnimations file = baked.get(clip.file);
            if (file == null) {
                problem = "animation file " + clip.file + " is not baked by GeckoLib (not installed, failed to load, or a resource reload is running)";
            } else if (!modelReturnsFallback(e, clip.file)) {
                problem = "the model does not return " + clip.file + " from getAnimationResourceFallbacks (Naturalist "
                        + clip.mob + " model sleep mixin not applied)";
            } else if (file.getAnimation(clip.loopName) == null) {
                problem = "clip " + clip.loopName + " is missing from " + clip.file;
            } else {
                Animation exit = file.getAnimation(clip.exitName);
                int exitTicks = exit == null || exit.length() <= 0.0D
                        ? 0 : Math.max(1, Math.min(MAX_BB_EXIT_TICKS, (int) Math.ceil(exit.length())));
                verdict = new BbFile(file.getAnimation(clip.enterName) != null, exit != null && exitTicks > 0, exitTicks);
            }
            BB_AVAILABILITY.put(clip.mob, new BbAvailability(verdict, baked, now));
            if (problem != null && BB_WARNED.add(clip.mob)) {
                LOGGER.warn("[BuildingBridges] Naturalist {} sleep pose disabled (re-checked periodically): {}", clip.mob, problem);
            }
            return verdict;
        } catch (Throwable t) {
            return null;
        }
    }

    /** What the entity's own renderer model returns from GeckoLib's fallback hook contains {@code file}. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean modelReturnsFallback(Entity e, ResourceLocation file) {
        if (!(e instanceof GeoAnimatable animatable)) return false;
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e);
        if (!(renderer instanceof GeoRenderer<?> geo)) return false;
        GeoModel model = geo.getGeoModel();
        ResourceLocation[] fallbacks = model == null ? null : model.getAnimationResourceFallbacks(animatable);
        if (fallbacks == null) return false;
        for (ResourceLocation rl : fallbacks) {
            if (file.equals(rl)) return true;
        }
        return false;
    }

    /**
     * One-shot rig audit (vulture/CAC idea): every bone the baked BB clips key must resolve in the runtime rig, else
     * GeckoLib silently ignores that channel (pre4 reference vs a possible pre5 runtime). Runs at the first model pass
     * with a BB clip active, i.e. while the model's processor holds the baked rig. One WARN per missing bone.
     */
    private static void auditRigOnce(BbClip clip, GeoModel<?> model) {
        try {
            if (BB_AUDITED.contains(clip.mob)) return;
            BakedAnimations file = GeckoLibCache.getBakedAnimations().get(clip.file);
            if (file == null) return;
            BB_AUDITED.add(clip.mob);
            for (String name : new String[] {clip.enterName, clip.loopName, clip.exitName}) {
                Animation anim = file.getAnimation(name);
                if (anim == null || anim.boneAnimations() == null) continue;
                for (BoneAnimation bone : anim.boneAnimations()) {
                    String b = bone.boneName();
                    if (model.getAnimationProcessor().getBone(b) == null && BB_WARNED.add(clip.mob + "/" + b)) {
                        LOGGER.warn("[BuildingBridges] Naturalist {} sleep clip '{}' keys bone '{}', which is not in the runtime rig; "
                                + "that channel is ignored (rig reference naturalist-5.0pre4)", clip.mob, name, b);
                    }
                }
            }
        } catch (Throwable t) {
            // cosmetic
        }
    }

    // ------------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------------

    private static boolean isClip(Clip clip, @Nullable RawAnimation raw) {
        if (raw == null) return false;
        List<RawAnimation.Stage> stages = raw.getAnimationStages();
        return !stages.isEmpty() && clip.clipName.equals(stages.get(0).animationName());
    }

    private static final class Availability {
        final boolean ok;
        final WeakReference<Object> bakedMap;
        final long checkedAt;

        Availability(boolean ok, Object bakedMap, long checkedAt) {
            this.ok = ok;
            this.bakedMap = new WeakReference<>(bakedMap);
            this.checkedAt = checkedAt;
        }
    }

    private static final Map<String, Availability> AVAILABILITY = new ConcurrentHashMap<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    /** The Naturalist animation file is baked and holds the clip (cached per baked map, see class comment). */
    private static boolean clipAvailable(Clip clip) {
        try {
            Map<ResourceLocation, BakedAnimations> baked = GeckoLibCache.getBakedAnimations();
            long now = System.nanoTime();
            Availability a = AVAILABILITY.get(clip.mob);
            if (a != null && a.bakedMap.get() == baked && (a.ok || now - a.checkedAt < UNAVAILABLE_RECHECK_NANOS)) {
                return a.ok;
            }
            BakedAnimations file = baked.get(clip.file);
            boolean ok = file != null && file.getAnimation(clip.clipName) != null;
            AVAILABILITY.put(clip.mob, new Availability(ok, baked, now));
            if (!ok && WARNED.add(clip.mob)) {
                LOGGER.warn("[BuildingBridges] Naturalist {} sleep pose disabled (re-checked periodically): clip '{}' not found in {}{}",
                        clip.mob, clip.clipName, clip.file, file == null ? " (file not baked)" : "");
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }
}
