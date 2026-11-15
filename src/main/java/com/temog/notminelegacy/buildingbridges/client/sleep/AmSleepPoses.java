package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hand-authored sleep poses of the Citadel-animated Alex's Mobs sleepers (wave B2: raccoon, tasmanian devil; wave 2:
 * gorilla, capuchin monkey, kangaroo, sugar glider, skunk, maned wolf, seal, warped toad; wave 3a: bison, gazelle,
 * tusklin, anteater, gelada monkey, platypus; wave 3b/3c: komodo dragon, emu, shoebill, anaconda head, crocodile,
 * caiman, FK-checked by wave-3bc/java-am/tools/am_sleep_fk_w3bc.py) plus the
 * eased progress that blends them in and out. AM's Citadel models have no animation clips and AM ships no geo JSON,
 * so the pose is a small table of bone deltas applied at the TAIL of the model's {@code setupAnim}
 * ({@code mixin/client/AM*ModelSleepMixin}; precedent {@code ModelRhinocerosSleepMixin}).
 *
 * <p><b>The rule.</b> At progress {@code p} (0..1, smoothstepped) every listed bone becomes
 * <pre>
 *   value = lerp(valueAfterAmSetupAnim, constructorDefault + delta, p)
 * </pre>
 * for its rotation point (px, against {@code defaultPositionX/Y/Z}) and rotation (degrees in the table, against
 * {@code defaultRotationX/Y/Z}). The defaults are read from the box itself: the devil's tail and ears have non-zero
 * rest rotations. So at {@code p = 1} the pose replaces everything AM wrote this frame: the raccoon's always-on
 * {@code normalProgress} terms, tail idle swing, walk cycle and {@code faceTarget} head look; the devil's bob/swing,
 * sit/bask terms and {@code faceTarget}. That is the head-look suppression. At {@code p = 0} nothing is touched, so
 * the awake model is restored exactly: AM's {@code animate()} calls {@code resetToDefaultPose()} at the start of
 * every {@code setupAnim}. Bones not in a table keep AM's values (the raccoon snout follows its head).
 *
 * <p><b>Conventions</b> (Citadel 2.6.3 {@code AdvancedModelBox.translateAndRotate}, javap): translate(pivot / 16), then
 * rotate Z, Y, X (so X is applied first, in the bone's own frame). Model space is px with +Y DOWN, the ground at
 * y = 24 and the head towards -Z. +rotX pitches a forward-pointing part nose-down and swings a hanging leg backward;
 * -rotX swings a leg forward. +rotY turns a backward-pointing part (tail) towards +X; -rotY turns a forward-pointing
 * part (head) towards +X.
 *
 * <p><b>FK check.</b> Both tables are mirrored in
 * {@code _reference/building-bridges/docs/am-nat-sleep-2026-11-07/wave-b2/tools/am_sleep_fk.py}. At {@code p = 1}
 * nothing ends more than 1 px under the ground and no limb, tail or snout end is buried inside another box. Keep
 * the two in sync when tuning. The poses are UNSEEN in game: tune here after the first look. Only the numbers
 * change; no other code does.
 *
 * <p><b>Easing.</b> A per-entity float moves towards "asleep" ({@link CacSleepClientCache}) by
 * {@code elapsedTicks / amPoseTicks} per frame, with {@code elapsed} from the model's {@code ageInTicks} (tickCount +
 * partial tick: frame-rate independent, and multi-pass safe because a second pass in the same frame sees 0
 * elapsed). A wake mid-ease-in reverses smoothly from where it is. Entries live in a {@link WeakHashMap} keyed by
 * the entity and are dropped at 0. Render thread only. Client only.
 */
@OnlyIn(Dist.CLIENT)
public final class AmSleepPoses {

    private AmSleepPoses() {}

    /** Per-mob config switch selectors. */
    public enum Sleeper {
        RACCOON, TASMANIAN_DEVIL,
        // wave 2
        GORILLA, CAPUCHIN_MONKEY, KANGAROO, SUGAR_GLIDER, SKUNK, MANED_WOLF, SEAL, WARPED_TOAD,
        // wave 3a
        BISON, GAZELLE, TUSKLIN, ANTEATER, GELADA_MONKEY, PLATYPUS,
        // wave 3b/3c (the orca has no pose: it floats level and still, AMOrcaSleepFloatMixin)
        KOMODO_DRAGON, EMU, SHOEBILL, ANACONDA, CROCODILE, CAIMAN
    }

    // ------------------------------------------------------------------ pose tables (TUNE HERE)
    // bone -> {dx, dy, dz (px), rx, ry, rz (degrees)} at full progress, relative to the model's constructor defaults.

    /**
     * Raccoon (ModelRaccoon). The body lies flat with its belly on the ground (+7: the box bottom 17 -> 24). The
     * forelegs fold flat forward and splay out, and the hind legs fold forward under the belly with their paws out at
     * the sides. The tail is moved to the +X rear corner and laid on the ground, sweeping forward along the +X flank
     * to the front of the face. The head turns to +X (-65 yaw), dips 10 degrees and sits 0.5 px up, so it lies low,
     * level with the back (head top 15.9 vs back 16.0), with the nose tucked into the tail fur. The ears lie back.
     * (B2 play-test fix B2-2: was dy -3.5 / rx 8, which propped the head ~4 px above the back.)
     */
    public static final Map<String, float[]> RACCOON = table(
            row("body",       0.0F,  7.0F,  0.0F,    0.0F,   0.0F, 0.0F),
            row("tail",       4.0F,  1.5F, -1.0F,    0.0F, 170.0F, 0.0F),
            row("arm_left",   0.0F, -1.0F,  0.0F,  -90.0F, -25.0F, 0.0F),
            row("arm_right",  0.0F, -1.0F,  0.0F,  -90.0F,  25.0F, 0.0F),
            row("leg_left",   0.5F, -1.0F,  0.0F,  -90.0F, -30.0F, 0.0F),
            row("leg_right", -0.5F, -1.0F,  0.0F,  -90.0F,  30.0F, 0.0F),
            row("head",       2.0F, -0.5F,  0.5F,   10.0F, -65.0F, 0.0F),
            row("ear_left",   0.0F,  0.0F,  0.0F,  -25.0F,   0.0F, 0.0F),
            row("ear_right",  0.0F,  0.0F,  0.0F,  -25.0F,   0.0F, 0.0F));

    /**
     * Tasmanian devil (ModelTasmanianDevil). A loaf with the bask pose's body drop (+3: belly on the ground). All four
     * legs fold forward under the body: the forepaws splay a little beside the chin, the hind knees splay out. The
     * head turns to +X (-50 yaw) and dips 15 degrees, so the snout rests near the forepaw. The tail is levelled (its
     * -30 degree rest tilt cancelled), laid on the ground and swung forward along the +X flank to the hind paw. The
     * ears fold back.
     */
    public static final Map<String, float[]> TASMANIAN_DEVIL = table(
            row("body",      0.0F,  3.0F,  0.0F,    0.0F,   0.0F, 0.0F),
            row("armLeft",   0.0F, -1.0F, -0.5F,  -80.0F, -20.0F, 0.0F),
            row("armRight",  0.0F, -1.0F, -0.5F,  -80.0F,  20.0F, 0.0F),
            row("legLeft",   0.5F, -1.0F, -1.0F,  -80.0F, -35.0F, 0.0F),
            row("legRight", -0.5F, -1.0F, -1.0F,  -80.0F,  35.0F, 0.0F),
            row("head",      0.5F,  2.0F,  0.5F,   15.0F, -50.0F, 0.0F),
            row("earLeft",   0.0F,  0.0F,  0.0F,  -20.0F,   0.0F, 0.0F),
            row("earRight",  0.0F,  0.0F,  0.0F,  -20.0F,   0.0F, 0.0F),
            row("tail",      4.0F,  3.0F,  0.0F,   30.0F, 160.0F, 0.0F));

    // ------------------------------------------------------------------ wave 2 (AM gorilla, capuchin, kangaroo, sugar glider,
    // skunk, maned wolf, seal, warped toad). Mirrored in wave-2/tools/am_sleep_fk_w2.py (ALL PASS); keep in sync.
    // Zero rows pin a bone to its rest value at full progress (they cancel AM's own sit / idle / look terms).

    /**
     * Gorilla (ModelGorilla). Prone: the body and chest drop 7 so the chest lies on the ground, the legs lie straight back
     * (80 degrees) with a slight splay, the long arms lie flat forward along the ground, nearly parallel, and the head
     * sinks between the forearms with the chin on the ground (pitched 25, turned 20 to +X, rolled 8). Distinct from
     * AM's own random sit, so a sleeping gorilla does not read as an idle sitting one. The chest row (zero) cancels
     * AM's sit / eat / client-side chest-pound motion at full progress.
     */
    public static final Map<String, float[]> GORILLA = table(
            row("body",                0.0F,     7.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("leftLeg",             0.5F,    -1.5F,     0.0F,    80.0F,    10.0F,     0.0F),
            row("rightLeg",           -0.5F,    -1.5F,     0.0F,    80.0F,   -10.0F,     0.0F),
            row("leftArm",             1.0F,     7.0F,     0.0F,   -90.0F,     8.0F,     0.0F),
            row("rightArm",           -1.0F,     7.0F,     0.0F,   -90.0F,    -8.0F,     0.0F),
            row("head",                0.0F,     5.8F,    -3.0F,    25.0F,   -20.0F,    -8.0F),
            row("chest",               0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F));

    /**
     * Capuchin monkey (ModelCapuchinMonkey, all four skins). A curled ball: belly on the ground (+7), forearms flat
     * forward, legs folded forward with the feet out at the sides, the two-part tail laid flat (its 40 + 40 degree rest
     * lift cancelled) from the +X rear corner forward along the flank to the front of the face, and the head turned
     * to +X (-55) and dipped, nose tucked into the tail (B2 raccoon pattern; 44 % of the snout inside the tail).
     */
    public static final Map<String, float[]> CAPUCHIN_MONKEY = table(
            row("body",                0.0F,     7.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("arm_left",            0.0F,    -1.0F,     0.0F,   -90.0F,   -20.0F,     0.0F),
            row("arm_right",           0.0F,    -1.0F,     0.0F,   -90.0F,    20.0F,     0.0F),
            row("leg_left",            0.5F,    -1.0F,     0.0F,   -90.0F,   -35.0F,     0.0F),
            row("leg_right",          -0.5F,    -1.0F,     0.0F,   -90.0F,    35.0F,     0.0F),
            row("tail1",               3.5F,     2.5F,    -0.5F,   -40.0F,   168.0F,     0.0F),
            row("tail2",               0.0F,    -0.5F,     0.0F,    42.5F,    28.0F,     0.0F),
            row("head",                1.5F,     1.0F,     0.5F,    15.0F,   -55.0F,     0.0F),
            row("tail2_r1",            0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F));

    /**
     * Kangaroo (ModelKangaroo). Lying on its left side: the body rolls 90 degrees about Z and drops 10. The hind legs
     * and arms stretch out on the belly side; the upper (right) leg and arm are tilted down to rest on the lower ones;
     * the tail is lowered onto the ground; the neck pitches forward (+55) so the head lies on its side on the ground in
     * front, ears laid back. Zero rows (chest, knees, feet) cancel AM's sit / stand / idle terms at full progress.
     */
    public static final Map<String, float[]> KANGAROO = table(
            row("body",                0.0F,    10.0F,     0.0F,     0.0F,     0.0F,    90.0F),
            row("leg_left",           -1.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("leg_right",           0.0F,     0.0F,     0.0F,     0.0F,     0.0F,   -30.0F),
            row("arm_left",           -1.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("arm_right",           0.0F,     0.0F,     0.0F,     0.0F,     0.0F,   -25.0F),
            row("neck",                2.5F,     0.0F,     0.0F,    55.0F,     0.0F,     0.0F),
            row("head",                0.0F,     0.0F,     0.0F,   -40.0F,     0.0F,     0.0F),
            row("ear_left",           -1.0F,     0.0F,     0.0F,   -70.0F,    20.0F,   -25.0F),
            row("ear_right",           1.0F,     0.0F,     0.0F,   -70.0F,   -20.0F,    25.0F),
            row("tail1",               2.5F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("tail2",               0.5F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("chest",               0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("knee_left",           0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("knee_right",          0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("foot_left",           0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("foot_right",          0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F));

    /**
     * Sugar glider (ModelSugarGlider). Tiny deltas: the four membrane planes are lowered flat onto the ground and
     * pulled in towards the body (their flare cancelled), the tail is laid from the +X rear corner forward along the
     * flank to the face, the head turns to +X (-45) and sits low, ears folded back. Body row (zero) cancels AM's sit /
     * glide terms.
     */
    public static final Map<String, float[]> SUGAR_GLIDER = table(
            row("body",                0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("leftArm",             0.0F,     0.8F,     0.5F,     0.0F,   -25.0F,   -12.0F),
            row("rightArm",            0.0F,     0.8F,     0.5F,     0.0F,    25.0F,    12.0F),
            row("leftLeg",             0.0F,     0.8F,    -0.5F,     0.0F,    30.0F,   -12.0F),
            row("rightLeg",            0.0F,     0.8F,    -0.5F,     0.0F,   -30.0F,    12.0F),
            row("tail",                1.8F,     1.0F,     0.0F,     0.0F,   160.0F,     0.0F),
            row("head",                1.0F,    -0.6F,     0.5F,     8.0F,   -45.0F,     0.0F),
            row("leftEar",             0.0F,     0.0F,     0.0F,   -35.0F,     0.0F,     0.0F),
            row("rightEar",            0.0F,     0.0F,     0.0F,   -35.0F,     0.0F,     0.0F));

    /**
     * Skunk (ModelSkunk). Belly on the ground (+1, short legs splayed flat), the upright plume tipped forward
     * (+102) over the back and draped down over the head on the +X side (tail over the nose), the head turned to +X
     * (-40) and low, the snout peeking out under the front of the tail.
     */
    public static final Map<String, float[]> SKUNK = table(
            row("body",                0.0F,     1.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("leftArm",             0.0F,    -1.0F,     0.0F,     0.0F,    10.0F,     0.0F),
            row("rightArm",            0.0F,    -1.0F,     0.0F,     0.0F,   -10.0F,     0.0F),
            row("leftLeg",             0.0F,    -1.0F,     0.0F,     0.0F,   -15.0F,     0.0F),
            row("rightLeg",            0.0F,    -1.0F,     0.0F,     0.0F,    15.0F,     0.0F),
            row("tail",                0.5F,     0.0F,    -1.0F,   102.0F,   -15.0F,     0.0F),
            row("head",                1.0F,    -0.5F,     0.5F,     8.0F,   -40.0F,     0.0F));

    /**
     * Maned wolf (ModelManedWolf, normal and ender). AM has no sit pose, so all of it is hand-made: a canid curl with the
     * belly on the ground (+13: the long-legged body drops a whole leg length), forelegs folded flat forward, hind legs
     * folded forward along the flanks, the tail laid from the +X rear corner forward along the flank, the neck lowered
     * and turned to +X so the head lies on the ground on the left forepaw, ears folded back. The head row (zero)
     * cancels AM's half-yaw head look.
     */
    public static final Map<String, float[]> MANED_WOLF = table(
            row("body",                0.0F,    13.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("left_arm",            0.5F,    -2.0F,     0.0F,   -90.0F,   -12.0F,     0.0F),
            row("right_arm",          -0.5F,    -2.0F,     0.0F,   -90.0F,    12.0F,     0.0F),
            row("left_leg",            0.8F,    -1.0F,     0.0F,   -90.0F,   -25.0F,     0.0F),
            row("right_leg",          -0.8F,    -1.0F,     0.0F,   -90.0F,    25.0F,     0.0F),
            row("tail",                5.0F,     4.0F,     0.5F,    90.0F,   172.0F,     0.0F),
            row("neck",                1.0F,     2.0F,     0.0F,    31.0F,   -35.0F,     0.0F),
            row("head_pivot",          0.0F,     0.0F,     0.0F,   -12.0F,     0.0F,     0.0F),
            row("left_ear_pivot",      0.0F,     0.0F,     0.0F,   -50.0F,     0.0F,     0.0F),
            row("right_ear_pivot",     0.0F,     0.0F,     0.0F,   -50.0F,     0.0F,     0.0F),
            row("head",                0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F));

    /**
     * Seal (ModelSeal, brown and arctic). It already lies flat: the head drops onto the ground, turned (-18) and rolled
     * (8) as if resting on its cheek, the fore flippers sweep back along the flanks, the hind flippers spread a little
     * and the tail swings 6 degrees. Body row (zero) cancels AM's bask roll at full progress.
     */
    public static final Map<String, float[]> SEAL = table(
            row("body",                0.0F,     0.0F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("head",                0.5F,     0.4F,     0.5F,     3.0F,   -18.0F,     8.0F),
            row("leftArm",            -1.5F,     0.0F,     1.0F,     0.0F,   -50.0F,     0.0F),
            row("rightArm",            1.5F,     0.0F,     1.0F,     0.0F,    50.0F,     0.0F),
            row("tail",                0.0F,     0.0F,     0.0F,     0.0F,     6.0F,     0.0F),
            row("leftLeg",            -0.5F,     0.0F,     0.0F,     0.0F,   -20.0F,     0.0F),
            row("rightLeg",            0.5F,     0.0F,     0.0F,     0.0F,    20.0F,     0.0F));

    /**
     * Warped toad (ModelWarpedToad). Squatting flat: the body sinks 2.5 with the feet and hands kept on the ground,
     * the head dips (+6) so the chin rests on the throat sac, and both eyes sink 1.5 px (AM's own blink offset). The
     * throat sac and glands keep AM's pulse (not listed); the closed lids are AM's own _blink textures (see
     * AMWarpedToadBlinkSleepMixin).
     */
    public static final Map<String, float[]> WARPED_TOAD = table(
            row("body",                0.0F,     2.5F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("left_arm",            0.5F,    -2.5F,     0.0F,     0.0F,   -10.0F,     0.0F),
            row("right_arm",          -0.5F,    -2.5F,     0.0F,     0.0F,    10.0F,     0.0F),
            row("left_leg",            0.5F,    -2.5F,     0.5F,     0.0F,     0.0F,     0.0F),
            row("right_leg",          -0.5F,    -2.5F,     0.5F,     0.0F,     0.0F,     0.0F),
            row("head",                0.0F,     1.0F,     0.0F,     6.0F,     0.0F,     0.0F),
            row("left_eye",           -0.1F,     1.5F,     0.0F,     0.0F,     0.0F,     0.0F),
            row("right_eye",           0.1F,     1.5F,     0.0F,     0.0F,     0.0F,     0.0F));

    // ------------------------------------------------------------------ wave 3a (AM bison, gazelle, tusklin, anteater, gelada
    // monkey, platypus). Mirrored in wave-3/tools/am_sleep_fk_w3a.py (ALL PASS, incl. the head-rest check); keep in sync.

    /**
     * Bison (ModelBison; adults only, the baby model is a separate class). Lying on its belly: the body drops 13 so the torso
     * rests on the ground, the forelegs fold forward flat and the hind legs fold forward under the flanks (both splayed
     * a little), the head drops with the muzzle on the ground between the forelegs (pitched 12, turned 10 to +X, rolled 6),
     * the beard folds back under the chin, the ears lie back. Zero rows (torso, tail) cancel AM's eat / charge-prepare
     * and idle terms at full progress. Unlike anything AM draws for an idle bison.
     */
    public static final Map<String, float[]> BISON = table(
            row("body",                   0.0F,     13.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("torso",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_arm",               1.5F,      1.0F,      0.0F,    -90.0F,     -8.0F,      0.0F),
            row("right_arm",             -1.5F,      1.0F,      0.0F,    -90.0F,      8.0F,      0.0F),
            row("left_leg",               0.5F,      1.0F,      0.0F,    -90.0F,    -22.0F,      0.0F),
            row("right_leg",             -0.5F,      1.0F,      0.0F,    -90.0F,     22.0F,      0.0F),
            row("head",                   0.0F,     -2.0F,     -2.0F,     12.0F,    -10.0F,     -6.0F),
            row("beard",                  0.0F,     -5.0F,      0.0F,     75.0F,      0.0F,      0.0F),
            row("left_ear",               0.0F,      0.0F,      0.0F,      0.0F,     20.0F,     20.0F),
            row("right_ear",              0.0F,      0.0F,      0.0F,      0.0F,    -20.0F,    -20.0F),
            row("tail",                   0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Gazelle (ModelGazelle). Legs folded under (body down 12; forelegs folded forward, hind legs folded forward along
     * the flanks) and the head laid forward flat on the ground: the neck tips forward (+90, turned 12) and the head
     * levels out (-90, rolled 8), muzzle and jaw on the ground, horns pointing back over the neck. Lead ruling: the
     * curled-back neck could not rest within 1 px (FK), so this is the fallback pose. Ears laid back, tail tucked.
     */
    public static final Map<String, float[]> GAZELLE = table(
            row("body",                   0.0F,     12.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("frontlegL",              0.0F,     -3.5F,      0.0F,    -90.0F,    -10.0F,      0.0F),
            row("frontlegR",              0.0F,     -3.5F,      0.0F,    -90.0F,     10.0F,      0.0F),
            row("backlegL",               0.0F,     -3.0F,      0.0F,    -90.0F,    -30.0F,      0.0F),
            row("backlegR",               0.0F,     -3.0F,      0.0F,    -90.0F,     30.0F,      0.0F),
            row("neck",                   0.0F,      3.0F,     -1.0F,     90.0F,     12.0F,      0.0F),
            row("head",                   0.0F,      0.0F,      0.0F,    -90.0F,      0.0F,     -8.0F),
            row("tail",                   0.0F,      0.0F,      0.0F,    -20.0F,      0.0F,      0.0F),
            row("earL",                   0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,      0.0F),
            row("earR",                   0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,      0.0F));

    /**
     * Tusklin (ModelTusklin). Lying on its belly: the body drops 9, the legs fold forward under the body (splayed), the
     * head stays level with the snout resting on the ground, turned 10 to +X and rolled 5. The tusk tips stay 15 px
     * above the ground (no clipping). Zero rows (torso, ears) cancel AM's rut / gore and ear flap at full progress.
     * The saddle and hoof-gear layers re-render this posed model.
     */
    public static final Map<String, float[]> TUSKLIN = table(
            row("body",                   0.0F,      9.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("torso",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("arm_left",               1.0F,     -4.0F,      0.0F,    -90.0F,    -10.0F,      0.0F),
            row("arm_right",             -1.0F,     -4.0F,      0.0F,    -90.0F,     10.0F,      0.0F),
            row("leg_left",               1.0F,     -3.0F,      0.0F,    -90.0F,    -25.0F,      0.0F),
            row("leg_right",             -1.0F,     -3.0F,      0.0F,    -90.0F,     25.0F,      0.0F),
            row("head",                   0.0F,      0.0F,      0.0F,      0.0F,    -10.0F,     -5.0F),
            row("ear_left",               0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("ear_right",              0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Anteater (ModelAnteater). Curled on its left side: the body rolls 90 about Z and drops 9, the big tail swings
     * round (yaw 180) and lies over the body, the head curls back to the flank (+90 pitch in the rolled frame, 30 yaw)
     * with the long snout on the ground, the legs fold towards the belly. The tongue is not listed (AM keeps it pulled
     * into the snout when idle).
     */
    public static final Map<String, float[]> ANTEATER = table(
            row("body",                   0.0F,      9.0F,      0.0F,      0.0F,      0.0F,     90.0F),
            row("tail",                  -6.0F,      0.0F,     -2.0F,      0.0F,    180.0F,      0.0F),
            row("head",                   1.0F,      0.0F,      0.0F,     90.0F,     30.0F,      0.0F),
            row("snout",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_leg",               0.0F,      0.0F,      0.0F,    -45.0F,      0.0F,      0.0F),
            row("right_leg",              2.0F,      0.0F,      0.0F,    -55.0F,      0.0F,      0.0F),
            row("left_arm",               0.0F,      0.0F,      0.0F,     35.0F,      0.0F,      0.0F),
            row("right_arm",              2.0F,      0.0F,      0.0F,     45.0F,      0.0F,      0.0F),
            row("left_ear",               0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("right_ear",              0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Gelada monkey (ModelGeladaMonkey; leader and plain). Prone, deliberately unlike AM's own hunched random sit: the
     * body drops 3 so the chest lies on the ground, the arms lie flat forward, the legs lie straight back, the neck bows
     * down (+55, turned 15, rolled 8) so the muzzle rests on the ground in front of the hands, and the long tail lies
     * along the ground.
     */
    public static final Map<String, float[]> GELADA_MONKEY = table(
            row("body",                   0.0F,      3.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("torso",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("neck",                   0.5F,      1.5F,     -0.5F,     55.0F,    -15.0F,     -8.0F),
            row("head",                   0.0F,      0.0F,      0.0F,     10.0F,      0.0F,      0.0F),
            row("tail",                   1.5F,      1.0F,      0.0F,    -53.0F,     15.0F,      0.0F),
            row("left_leg",               0.3F,      1.0F,      0.0F,     80.0F,      8.0F,      0.0F),
            row("right_leg",             -0.3F,      1.0F,      0.0F,     80.0F,     -8.0F,      0.0F),
            row("left_arm",               0.5F,      4.0F,      0.0F,    -90.0F,    -12.0F,      0.0F),
            row("right_arm",             -0.5F,      4.0F,      0.0F,    -90.0F,     12.0F,      0.0F));

    /**
     * Platypus (ModelPlatypus, plain / Perry / fedora). It already lies flat: the head turns 25 to +X and dips so the
     * bill rests on the ground, the tail curls 25 towards it, and the feet tuck in. Body row (zero) cancels the swim / dig
     * terms at full progress. The fedora layer follows the posed head.
     */
    public static final Map<String, float[]> PLATYPUS = table(
            row("body",                   0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("head",                   0.5F,      0.3F,      0.0F,      8.0F,    -25.0F,      0.0F),
            row("tail",                   1.0F,      0.4F,      0.0F,     -4.0F,     25.0F,      0.0F),
            row("arm_left",               0.0F,      0.0F,      0.5F,      0.0F,    -35.0F,      0.0F),
            row("arm_right",              0.0F,      0.0F,      0.5F,      0.0F,     35.0F,      0.0F),
            row("leg_left",               0.0F,      0.0F,      0.0F,      0.0F,     25.0F,      0.0F),
            row("leg_right",              0.0F,      0.0F,      0.0F,      0.0F,    -25.0F,      0.0F));

    /**
     * Komodo dragon (ModelKomodoDragon; adults only). Flat prone: the body drops 6 so the belly lies on the ground, the four
     * legs sprawl out to the sides (forelegs a little forward, hind legs a little back), the neck bows down and the head
     * levels out so snout and chin rest on the ground, turned 16 to +X; the tail curves round to +X (20 + 35 yaw). Zero rows
     * (tongue, shoulders, hips) cancel AM's tongue flick, sit and jostle terms at full progress.
     */
    public static final Map<String, float[]> KOMODO_DRAGON = table(
            row("body",                      0.0F,      6.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("neck",                      0.0F,      1.0F,      0.0F,     15.0F,     -8.0F,      0.0F),
            row("head",                      0.0F,      0.0F,      0.0F,    -14.0F,     -8.0F,      0.0F),
            row("tongue",                    0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_shoulder",             0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("right_shoulder",            0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_arm",                  0.0F,     -2.0F,      0.0F,    -30.0F,      0.0F,    -70.0F),
            row("right_arm",                 0.0F,     -2.0F,      0.0F,    -30.0F,      0.0F,     70.0F),
            row("left_hip",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("right_hip",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_leg",                  1.0F,     -2.0F,      0.0F,     40.0F,      0.0F,    -70.0F),
            row("right_leg",                -1.0F,     -2.0F,      0.0F,     40.0F,      0.0F,     70.0F),
            row("tail1",                     0.0F,      0.0F,      0.0F,     -2.0F,     20.0F,      0.0F),
            row("tail2",                     0.0F,      0.0F,      0.0F,      0.0F,     35.0F,      0.0F));

    /**
     * Emu (ModelEmu; adults only). Sits down: the body drops 11.5 onto the folded legs (tarsi forward along the ground, feet
     * flat), the long neck folds back over the body (neck1 -60, neck2 -40) and the head lies on the back with the beak
     * resting on the plumage; the tail fluff swings back (45) so it clears the ground. Zero rows cancel AM's idle neck
     * sway, run blend and faceTarget.
     */
    public static final Map<String, float[]> EMU = table(
            row("body",                      0.0F,     11.5F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leg_left",                  0.0F,      0.0F,      0.0F,    -90.0F,      0.0F,      0.0F),
            row("leg_right",                 0.0F,      0.0F,      0.0F,    -90.0F,      0.0F,      0.0F),
            row("legfur_left",               0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("legfur_right",              0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("foot_left",                 0.0F,      0.0F,      0.0F,     90.0F,      0.0F,      0.0F),
            row("foot_right",                0.0F,      0.0F,      0.0F,     90.0F,      0.0F,      0.0F),
            row("neck1",                     0.0F,      0.0F,      0.0F,    -60.0F,      0.0F,      0.0F),
            row("neck2",                     0.0F,      0.0F,      0.0F,    -40.0F,      0.0F,      0.0F),
            row("headPivot",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("head",                      0.0F,      0.0F,      0.0F,     90.0F,      0.0F,      0.0F),
            row("beak",                      0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("tail",                      0.0F,     -1.5F,      0.0F,     45.0F,      0.0F,      0.0F));

    /**
     * Shoebill (ModelShoebill). Stands asleep (the brief allows standing or sitting; standing keeps its stilt legs clear of
     * the ground): the neck (AM's {@code head} bone is the neck column) is pulled back 30 into the shoulders and the huge bill
     * tips down 30 so its tip rests on the chest. Zero rows cancel the idle head bob, tail flap, walk, fly blend and the
     * netHeadYaw roll.
     */
    public static final Map<String, float[]> SHOEBILL = table(
            row("body",                      0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("tail",                      0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leftWing",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("rightWing",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leftLeg",                   0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("rightLeg",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leftFoot",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("rightFoot",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("headPivot",                 0.0F,      0.0F,      2.0F,    -30.0F,      0.0F,      0.0F),
            row("head",                      0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("beak",                      0.0F,      0.0F,      0.0F,     30.0F,      0.0F,      0.0F),
            row("jaw",                       0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Anaconda HEAD model (ModelAnaconda with jaw; the body segments are separate EntityAnacondaPart entities, coiled
     * server-side by AMAnacondaSleepStateMixin). The head already lies flat: zero rows cancel the netHeadYaw / headPitch
     * look, the sideways slither offset, the jaw walk and the strangle gape, so it rests still with the jaw closed on the
     * ground.
     */
    public static final Map<String, float[]> ANACONDA = table(
            row("part",                      0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("jaw",                       0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Crocodile (ModelCrocodile). Flat prone: the body drops 4 onto its belly, the four legs sprawl out to the sides, the
     * head and neck lie low with the jaw closed on the ground (turned 12 to +X), the tail curves to +X along the ground
     * (12 / 18 / 18 yaw). Zero rows cancel AM's bask gape, swim and walk terms at full progress.
     */
    public static final Map<String, float[]> CROCODILE = table(
            row("body",                      0.0F,      4.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_leg",                  0.0F,     -1.0F,      0.0F,     30.0F,      0.0F,    -80.0F),
            row("right_leg",                 0.0F,     -1.0F,      0.0F,     30.0F,      0.0F,     80.0F),
            row("left_foot",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("right_foot",                0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("left_arm",                  0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,    -75.0F),
            row("right_arm",                 0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,     75.0F),
            row("left_hand",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("right_hand",                0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("tail1",                     0.0F,      0.0F,      0.0F,      0.0F,     12.0F,      0.0F),
            row("tail2",                     0.0F,      0.0F,      0.0F,      0.0F,     18.0F,      0.0F),
            row("tail3",                     0.0F,      0.0F,      0.0F,      0.0F,     18.0F,      0.0F),
            row("neck",                      0.0F,      0.0F,      0.0F,      0.0F,     -6.0F,      0.0F),
            row("head",                      0.0F,      0.5F,      0.0F,      0.0F,     -6.0F,      0.0F),
            row("jaw",                       0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    /**
     * Caiman (ModelCaiman). Flat prone: the body drops 1, the legs sprawl out to the sides, the head pitches 15 down so
     * the closed jaws rest on the ground (turned 8 to +X), the tail curves to +X (15 / 20 / 20 yaw). Zero rows cancel the
     * swim, sit, bellow vibrate and hold terms.
     */
    public static final Map<String, float[]> CAIMAN = table(
            row("body",                      0.0F,      1.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leftLeg",                   0.0F,      0.0F,      0.0F,     30.0F,      0.0F,    -70.0F),
            row("rightLeg",                  0.0F,      0.0F,      0.0F,     30.0F,      0.0F,     70.0F),
            row("leftFoot",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("rightFoot",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("leftArm",                   0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,    -70.0F),
            row("rightArm",                  0.0F,      0.0F,      0.0F,    -30.0F,      0.0F,     70.0F),
            row("leftHand",                  0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("rightHand",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("tail1",                     0.0F,      0.0F,      0.0F,      0.0F,     15.0F,      0.0F),
            row("tail2",                     0.0F,      0.0F,      0.0F,      0.0F,     20.0F,      0.0F),
            row("tail3",                     0.0F,      0.0F,      0.0F,      0.0F,     20.0F,      0.0F),
            row("head",                      0.0F,      0.0F,      0.0F,     15.0F,     -8.0F,      0.0F),
            row("bottomJaw",                 0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F),
            row("topJaw",                    0.0F,      0.0F,      0.0F,      0.0F,      0.0F,      0.0F));

    // ------------------------------------------------------------------ progress

    /** entity -> {linear progress 0..1, last ageInTicks}. Render thread only. */
    private static final Map<Entity, float[]> STATE = new WeakHashMap<>();

    /**
     * Smoothstepped sleep-pose progress for this entity this frame (0 = awake look untouched, 1 = full pose), or 0 when
     * the AM pose is switched off for this mob in the client config (a running pose then eases out).
     */
    public static float progress(Entity e, float ageInTicks, Sleeper which) {
        if (e == null) return 0.0F;
        boolean target = CacSleepClientCache.isAsleep(e) && enabled(which);
        float[] st = STATE.get(e);
        if (st == null) {
            if (!target) return 0.0F;
            st = new float[] {0.0F, ageInTicks};
            STATE.put(e, st);
        }
        float elapsed = Math.max(0.0F, ageInTicks - st[1]);
        st[1] = ageInTicks;
        float step = elapsed / AmNatSleepClientConfig.amPoseTicks();
        st[0] = target ? Math.min(1.0F, st[0] + step) : Math.max(0.0F, st[0] - step);
        if (!target && st[0] <= 0.0F) {
            STATE.remove(e);
            return 0.0F;
        }
        float x = st[0];
        return x * x * (3.0F - 2.0F * x);
    }

    /**
     * Wave 2: true while this mob is BB-asleep and its sleep pose is switched on (the B2-1 item-layer rule, shared by
     * the wave-2 held-item / easter-egg layer mixins: they hide only when the posed head would carry the item oddly).
     */
    public static boolean poseShown(@Nullable Entity e, Sleeper which) {
        return e != null && CacSleepClientCache.isAsleep(e) && enabled(which);
    }

    private static boolean enabled(Sleeper which) {
        if (!AmNatSleepClientConfig.animEnabled() || !AmNatSleepClientConfig.amPoseEnabled()) return false;
        return switch (which) {
            case RACCOON -> AmNatSleepClientConfig.raccoonPose();
            case TASMANIAN_DEVIL -> AmNatSleepClientConfig.tasmanianDevilPose();
            case GORILLA -> AmNatSleepClientConfig.gorillaPose();
            case CAPUCHIN_MONKEY -> AmNatSleepClientConfig.capuchinMonkeyPose();
            case KANGAROO -> AmNatSleepClientConfig.kangarooPose();
            case SUGAR_GLIDER -> AmNatSleepClientConfig.sugarGliderPose();
            case SKUNK -> AmNatSleepClientConfig.skunkPose();
            case MANED_WOLF -> AmNatSleepClientConfig.manedWolfPose();
            case SEAL -> AmNatSleepClientConfig.sealPose();
            case WARPED_TOAD -> AmNatSleepClientConfig.warpedToadPose();
            case BISON -> AmNatSleepClientConfig.bisonPose();
            case GAZELLE -> AmNatSleepClientConfig.gazellePose();
            case TUSKLIN -> AmNatSleepClientConfig.tusklinPose();
            case ANTEATER -> AmNatSleepClientConfig.anteaterPose();
            case GELADA_MONKEY -> AmNatSleepClientConfig.geladaMonkeyPose();
            case PLATYPUS -> AmNatSleepClientConfig.platypusPose();
            case KOMODO_DRAGON -> AmNatSleepClientConfig.komodoDragonPose();
            case EMU -> AmNatSleepClientConfig.emuPose();
            case SHOEBILL -> AmNatSleepClientConfig.shoebillPose();
            case ANACONDA -> AmNatSleepClientConfig.anacondaPose();
            case CROCODILE -> AmNatSleepClientConfig.crocodilePose();
            case CAIMAN -> AmNatSleepClientConfig.caimanPose();
        };
    }

    // ------------------------------------------------------------------ apply

    /** Blends one bone towards its table row (see the class comment). No-op for a null bone, a missing row or p <= 0. */
    public static void apply(@Nullable AdvancedModelBox box, Map<String, float[]> pose, String bone, float p) {
        if (box == null || p <= 0.0F) return;
        float[] d = pose.get(bone);
        if (d == null) return;
        box.rotationPointX = lerp(box.rotationPointX, box.defaultPositionX + d[0], p);
        box.rotationPointY = lerp(box.rotationPointY, box.defaultPositionY + d[1], p);
        box.rotationPointZ = lerp(box.rotationPointZ, box.defaultPositionZ + d[2], p);
        box.rotateAngleX = lerp(box.rotateAngleX, box.defaultRotationX + d[3], p);
        box.rotateAngleY = lerp(box.rotateAngleY, box.defaultRotationY + d[4], p);
        box.rotateAngleZ = lerp(box.rotateAngleZ, box.defaultRotationZ + d[5], p);
    }

    private static float lerp(float from, float to, float p) {
        return from + (to - from) * p;
    }

    // ------------------------------------------------------------------ table helpers

    private static final float DEG = (float) (Math.PI / 180.0);

    private static Object[] row(String bone, float dx, float dy, float dz, float rx, float ry, float rz) {
        return new Object[] {bone, new float[] {dx, dy, dz, rx * DEG, ry * DEG, rz * DEG}};
    }

    private static Map<String, float[]> table(Object[]... rows) {
        Map<String, float[]> out = new LinkedHashMap<>();
        for (Object[] r : rows) {
            out.put((String) r[0], (float[]) r[1]);
        }
        return Collections.unmodifiableMap(out);
    }
}
