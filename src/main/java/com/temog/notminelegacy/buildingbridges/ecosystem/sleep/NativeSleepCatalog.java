package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one table of Alex's Mobs / Naturalist sleepers that get BB sleep sounds. NATIVE rows already sleep
 * on their own (their own schedule, pose and closed-eyes art) and only get BB sleep SOUNDS plus an ambient
 * mute from {@link NativeSleepObserver}; they never get {@code EcosystemSleepGoal}: their own scheduler owns
 * the sleeping state, and two schedulers would fight. GOAL rows are the opposite (see below).
 *
 * <p>Plain strings only (registry ids, sound-set keys, numbers): no Alex's Mobs or Naturalist class is
 * referenced, so this class loads safely with either mod (or both) missing.
 *
 * <p>Rows: entity id -&gt; {@code soundSet} (event prefix, {@code buildingbridges:<soundSet>.sleep.<kind>}),
 * {@code configKey} (the {@code [sleep.sound.<configKey>]} table in {@code AmNatSleepConfig}) and the
 * per-species timing defaults {breathMinTicks, breathMaxTicks, breathChance, rareChance}. The three
 * Naturalist snake ids share ONE class ({@code Snake}) and ONE sound set ({@code nat.snake}).
 * Canonical-variant rule: only these ids; the suppressed twins (AM rattlesnake / grizzly_bear, Nat rhino /
 * elephant / bluejay / catfish / snail / dragonfly) are deliberately absent.
 *
 * <p><b>Two drivers.</b> {@link Driver#NATIVE} rows (wave A) sleep on their own and are watched by
 * {@link NativeSleepObserver}. {@link Driver#GOAL} rows (wave B1: Naturalist deer and lizard, which ship an
 * unused sleep clip but never sleep; wave B2: Alex's Mobs raccoon and tasmanian devil) are put to sleep by BB's
 * {@code EcosystemSleepGoal} (attached by {@code NaturalistSleepBehaviorEvents} / {@code AlexsMobsSleepBehaviorEvents},
 * profile {@code sleep_cycle} in their ecosystem JSON); the goal drives
 * {@link SleepSoundPlayer}, the client sync ({@link CacSleepSync}) and the ambient mute. The observer never
 * watches GOAL rows. Both kinds share the sound-event registration ({@link #soundSets()}) and the per-mob
 * config tables ({@link #configKeys()}) of {@code AmNatSleepConfig}.
 */
public final class NativeSleepCatalog {
    private NativeSleepCatalog() {}

    /** Who owns the sleeping state of a row. */
    public enum Driver {
        /** The mob's own mod (native isSleeping()); BB only observes it. */
        NATIVE,
        /** BB's EcosystemSleepGoal puts the mob to sleep (the mob has no native sleep). */
        GOAL
    }

    /** One sleeper row. {@code timing} = {breathMin, breathMax, breathChance, rareChance}. */
    public record Entry(String entityId, String soundSet, String configKey, float[] timing, Driver driver) {
        public boolean goalDriven() {
            return driver == Driver.GOAL;
        }
    }

    private static final Map<String, Entry> BY_ID = new LinkedHashMap<>();

    static {
        // Naturalist (sleep schedule = Nat SleepGoal + canSleep; see NaturalistCanSleepDayFixMixin)
        add("naturalist:lion",          "nat.lion",          "lion",           100, 240, 1.00F, 0.10F);
        add("naturalist:snake",         "nat.snake",         "snake",          160, 400, 1.00F, 0.05F);
        add("naturalist:coral_snake",   "nat.snake",         "snake",          160, 400, 1.00F, 0.05F);
        add("naturalist:rattlesnake",   "nat.snake",         "snake",          160, 400, 1.00F, 0.05F);
        // Alex's Mobs (sleep schedule = AM's own timers / EDAs)
        add("alexsmobs:tiger",          "am.tiger",          "tiger",           90, 220, 1.00F, 0.10F);
        add("alexsmobs:snow_leopard",   "am.snow_leopard",   "snow_leopard",    90, 220, 1.00F, 0.10F);
        add("alexsmobs:jerboa",         "am.jerboa",         "jerboa",          60, 150, 1.00F, 0.12F);
        add("alexsmobs:bunfungus",      "am.bunfungus",      "bunfungus",      100, 260, 1.00F, 0.10F);
        add("alexsmobs:potoo",          "am.potoo",          "potoo",          160, 360, 1.00F, 0.06F);
        // sleeps underwater at night: same player, the sound simply plays at the whale's position
        add("alexsmobs:cachalot_whale", "am.cachalot_whale", "cachalot_whale", 200, 500, 1.00F, 0.08F);
        // Wave B1: Naturalist mobs BB puts to sleep (EcosystemSleepGoal + sleep_cycle profile). Appended last so
        // the sound-event registration order of the rows above is unchanged.
        // Same numbers as their profiles' sleep_cycle.sounds (wave-b1/sounds/sleep-sound-defaults.json); this row is
        // the fallback when a profile lacks the block or a kind.
        addGoal("naturalist:deer",      "nat.deer",          "deer",           100, 220, 1.00F, 0.08F);
        addGoal("naturalist:lizard",    "nat.lizard",        "lizard",         200, 480, 0.75F, 0.04F);
        // Wave B2: Alex's Mobs mobs BB puts to sleep (EcosystemSleepGoal attached by AlexsMobsSleepBehaviorEvents).
        // Appended after B1 so every earlier sound-event id keeps its registration position. Same numbers as their
        // profiles' sleep_cycle.sounds (wave-b1/sounds/sleep-sound-defaults.json, am.raccoon / am.tasmanian_devil).
        addGoal("alexsmobs:raccoon",         "am.raccoon",         "raccoon",          70, 160, 1.00F, 0.12F);
        addGoal("alexsmobs:tasmanian_devil", "am.tasmanian_devil", "tasmanian_devil",  80, 180, 1.00F, 0.10F);
        // Wave 2, Naturalist half (boar, hippo, duck; EcosystemSleepGoal attached by NaturalistSleepBehaviorEvents).
        // Appended after B2 so every earlier sound-event id keeps its registration position. Same numbers as their
        // profiles' sleep_cycle.sounds (wave-2/sounds/sleep-sound-defaults.json, nat.boar / nat.hippo / nat.duck).
        addGoal("naturalist:boar",      "nat.boar",          "boar",            90, 200, 1.00F, 0.12F);
        addGoal("naturalist:hippo",     "nat.hippo",         "hippo",          160, 340, 1.00F, 0.08F);
        addGoal("naturalist:duck",      "nat.duck",          "duck",           120, 300, 0.75F, 0.05F);
        // Wave 2, Alex's Mobs half (gorilla, capuchin monkey, kangaroo, sugar glider, skunk, maned wolf, seal, warped
        // toad; EcosystemSleepGoal attached by AlexsMobsSleepBehaviorEvents). Appended last so every earlier sound-event
        // id keeps its registration position. Same numbers as their profiles' sleep_cycle.sounds
        // (wave-2/sounds/sleep-sound-defaults.json, mobs.am.*; placeholder, unheard).
        addGoal("alexsmobs:gorilla",         "am.gorilla",         "gorilla",         120, 260, 1.00F, 0.08F);
        addGoal("alexsmobs:capuchin_monkey", "am.capuchin_monkey", "capuchin_monkey",  60, 140, 1.00F, 0.12F);
        addGoal("alexsmobs:kangaroo",        "am.kangaroo",        "kangaroo",         90, 200, 1.00F, 0.10F);
        addGoal("alexsmobs:sugar_glider",    "am.sugar_glider",    "sugar_glider",     50, 120, 0.80F, 0.06F);
        addGoal("alexsmobs:skunk",           "am.skunk",           "skunk",            70, 160, 1.00F, 0.10F);
        addGoal("alexsmobs:maned_wolf",      "am.maned_wolf",      "maned_wolf",       90, 200, 1.00F, 0.10F);
        addGoal("alexsmobs:seal",            "am.seal",            "seal",            140, 300, 1.00F, 0.08F);
        addGoal("alexsmobs:warped_toad",     "am.warped_toad",     "warped_toad",     100, 220, 1.00F, 0.08F);
        // Wave 3a, Alex's Mobs (bison, gazelle, tusklin, anteater, gelada monkey, platypus; EcosystemSleepGoal attached
        // by AlexsMobsSleepBehaviorEvents). Appended last so every earlier sound-event id keeps its registration
        // position. Numbers = wave-3/sounds-3a/sleep-sound-defaults.json mobs.am.* verbatim (placeholder, unheard).
        addGoal("alexsmobs:bison",           "am.bison",           "bison",           150, 320, 1.00F, 0.08F);
        addGoal("alexsmobs:gazelle",         "am.gazelle",         "gazelle",          60, 140, 1.00F, 0.08F);
        addGoal("alexsmobs:tusklin",         "am.tusklin",         "tusklin",         130, 280, 1.00F, 0.10F);
        addGoal("alexsmobs:anteater",        "am.anteater",        "anteater",         90, 200, 1.00F, 0.10F);
        addGoal("alexsmobs:gelada_monkey",   "am.gelada_monkey",   "gelada_monkey",    80, 180, 1.00F, 0.10F);
        addGoal("alexsmobs:platypus",        "am.platypus",        "platypus",         70, 160, 1.00F, 0.10F);
        // Wave 3b/3c, Naturalist alligator (EcosystemSleepGoal attached by NaturalistSleepBehaviorEvents). Appended after
        // the rows present when it was added, so every earlier sound-event id keeps its position. Numbers =
        // wave-3bc/sounds/sleep-sound-defaults.json mobs["nat.alligator"] (placeholder takes, unheard).
        addGoal("naturalist:alligator", "nat.alligator",     "alligator",      170, 360, 1.00F, 0.08F);
        // Wave 3b/3c, Alex's Mobs (komodo dragon, emu, shoebill, anaconda, crocodile, caiman, orca; EcosystemSleepGoal
        // attached by AlexsMobsSleepBehaviorEvents). Appended after wave 3a and the Naturalist alligator row so every earlier
        // sound-event id keeps its registration position. Numbers = wave-3bc/sounds/sleep-sound-defaults.json mobs["am.*"] verbatim (placeholder).
        addGoal("alexsmobs:komodo_dragon",   "am.komodo_dragon",   "komodo_dragon",   130, 280, 1.00F, 0.08F);
        addGoal("alexsmobs:emu",             "am.emu",             "emu",             100, 220, 1.00F, 0.10F);
        addGoal("alexsmobs:shoebill",        "am.shoebill",        "shoebill",        110, 240, 1.00F, 0.10F);
        addGoal("alexsmobs:anaconda",        "am.anaconda",        "anaconda",        170, 360, 1.00F, 0.08F);
        addGoal("alexsmobs:crocodile",       "am.crocodile",       "crocodile",       170, 360, 1.00F, 0.08F);
        addGoal("alexsmobs:caiman",          "am.caiman",          "caiman",          140, 300, 1.00F, 0.08F);
        addGoal("alexsmobs:orca",            "am.orca",            "orca",            140, 300, 1.00F, 0.10F);
        // Wave 3d, Naturalist giraffe (EcosystemSleepGoal attached by NaturalistSleepBehaviorEvents). Appended last so
        // every earlier sound-event id keeps its registration position. Numbers = wave-3d/sounds/sleep-sound-defaults.json
        // mobs["nat.giraffe"] (placeholder takes, unheard).
        addGoal("naturalist:giraffe",   "nat.giraffe",       "giraffe",        120, 260, 1.00F, 0.08F);
    }

    private static void add(String id, String set, String cfg, int min, int max, float breathChance, float rare) {
        BY_ID.put(id, new Entry(id, set, cfg, new float[] { min, max, breathChance, rare }, Driver.NATIVE));
    }

    private static void addGoal(String id, String set, String cfg, int min, int max, float breathChance, float rare) {
        BY_ID.put(id, new Entry(id, set, cfg, new float[] { min, max, breathChance, rare }, Driver.GOAL));
    }

    /** True when {@code entityId} is a {@link Driver#GOAL} row (BB's sleep goal owns its sleep). */
    public static boolean isGoalDriven(@Nullable String entityId) {
        Entry e = entityId == null ? null : BY_ID.get(entityId);
        return e != null && e.goalDriven();
    }

    /** The row for {@code entityId} ("namespace:path"), or null. */
    @Nullable
    public static Entry get(String entityId) {
        return BY_ID.get(entityId);
    }

    /** All rows, in table order. */
    public static List<Entry> entries() {
        return List.copyOf(BY_ID.values());
    }

    /** Distinct sound sets ("nat.lion", "am.tiger", ...) in table order: one event per set and kind. */
    public static List<String> soundSets() {
        Set<String> out = new LinkedHashSet<>();
        for (Entry e : BY_ID.values()) {
            out.add(e.soundSet());
        }
        return List.copyOf(out);
    }

    /** Distinct per-mob config table keys ("lion", "snake", "tiger", ...) in table order. */
    public static List<String> configKeys() {
        Set<String> out = new LinkedHashSet<>();
        for (Entry e : BY_ID.values()) {
            out.add(e.configKey());
        }
        return Collections.unmodifiableList(List.copyOf(out));
    }
}
