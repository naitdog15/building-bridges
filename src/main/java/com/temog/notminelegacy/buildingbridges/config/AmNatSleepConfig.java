package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Forge COMMON config for the sleep sounds of the Alex's Mobs + Naturalist native sleepers (the mobs
 * that already sleep on their own: Naturalist lion and snake family; Alex's Mobs tiger, snow leopard,
 * jerboa, bunfungus, potoo, cachalot whale) and the Naturalist sleep-window day-counter fix, plus the BB sleep cycle
 * of the mobs Building Bridges puts to sleep itself (wave B1: Naturalist deer, lizard; wave B2: Alex's Mobs raccoon,
 * tasmanian devil): {@code enableSleepCycles}, {@code disabledMobs}, and their
 * {@code [sleep.sound.deer|lizard|raccoon|tasmanian_devil]} tables.
 * Stored in {@code config/buildingbridges/alex-mobs-&-naturalist-sleep.toml}.
 *
 * <p>A separate file from {@code CrittersBridgeConfig} on purpose: that file is named after the
 * Critters and Companions mod set, so adding these mobs there would make its name dishonest. The knobs
 * and the final value rule are the same as the CAC {@code [sleep.sound]} section; the per-mob tables are
 * generated from {@link NativeSleepCatalog#configKeys()}. Every value is read at the moment it is used
 * (never cached at registration), so a runtime TOML edit takes effect immediately; every accessor is
 * runtime-safe (returns the default before the config has loaded, never throws).
 */
public final class AmNatSleepConfig {

    private AmNatSleepConfig() {}

    /** Config file name under {@code config/}; the catalog store id is {@code spec:} plus this. */
    public static final String FILE = "buildingbridges/alex-mobs-&-naturalist-sleep.toml";

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /**
     * [master] master switch of the whole sleep bridge; see {@link #bridgeEnabled()}. Every accessor below that gates
     * a behaviour is ANDed with it, so false restores the other mods' original behaviour.
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    /** [sleep] make Naturalist bear/lion/snake sleep windows repeat every day (dayTime % 24000). */
    public static final ForgeConfigSpec.BooleanValue FIX_NATURALIST_SLEEP_WINDOWS;
    public static final ForgeConfigSpec.BooleanValue CACHALOT_CAN_SLEEP;
    public static final ForgeConfigSpec.BooleanValue CACHALOT_SLEEP_FLOATS_IN_PLACE;
    /** [sleep] wave 3c: a BB-sleeping orca holds its depth and stays level (AMOrcaSleepFloatMixin). */
    public static final ForgeConfigSpec.BooleanValue ORCA_SLEEP_FLOATS_IN_PLACE;
    /** [sleep] sleeping mobs keep the facing they fell asleep with (SleepFacingLock); covers EVERY BB sleeper. */
    public static final ForgeConfigSpec.BooleanValue HOLD_FACING_WHILE_ASLEEP;
    /** [sleep] master switch of the BB sleep cycles (Naturalist deer and lizard, AM raccoon and tasmanian devil). */
    public static final ForgeConfigSpec.BooleanValue SLEEP_CYCLES_ENABLED;
    /** [sleep] entity ids that never get the BB sleep cycle. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SLEEP_DISABLED_MOBS;
    private static final List<String> SLEEP_DISABLED_MOBS_DEFAULT = List.of();

    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_MASTER_VOLUME;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_PITCH_JITTER;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_BREATH_INTERVAL_SCALE;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_RARE_CHANCE_SCALE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_PLAY_SETTLE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_PLAY_WAKE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_MUTE_NATIVE_AMBIENT;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_BABY_PITCH_MULTIPLIER;

    /** Same fixed baby volume as the CAC path (a baby is a little quieter than an adult). */
    public static final float SLEEP_SOUND_BABY_VOLUME_MULTIPLIER = CrittersBridgeConfig.SLEEP_SOUND_BABY_VOLUME_MULTIPLIER;

    private record MobSoundValues(
            ForgeConfigSpec.BooleanValue enabled,
            ForgeConfigSpec.DoubleValue volume,
            ForgeConfigSpec.DoubleValue pitch,
            ForgeConfigSpec.IntValue breathMinTicks,
            ForgeConfigSpec.IntValue breathMaxTicks,
            ForgeConfigSpec.DoubleValue rareChance) {}

    private static final Map<String, MobSoundValues> SLEEP_SOUND_MOBS;

    /** Cache for {@link #sleepDisabledMobs()}: rebuilt only when Forge hands out a different list instance. */
    private static volatile DisabledCache disabledCache = new DisabledCache(null, Set.of());

    private record DisabledCache(List<?> source, Set<String> ids) {}

    /**
     * Master switch of the whole bridge, read at the moment of use (never at construction); true when not loaded yet.
     * Server-side callers use this local read.
     */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }

    /**
     * Same switch for code that also runs on a client (mixins on {@code aiStep}, {@code canSleep}, the body helper):
     * the local value in single player and on the server, the server's mirrored value on a remote client.
     */
    public static boolean bridgeEnabledMirrored() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, MASTER_ENABLED);
    }

    /** BB sleep cycles of the Naturalist deer / lizard and AM raccoon / tasmanian devil are on; true when not loaded yet. */
    public static boolean sleepCyclesEnabled() {
        try {
            return bridgeEnabled() && SLEEP_CYCLES_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Entity ids (normalised {@code namespace:path}) that never get the BB sleep cycle. Entries that are not
     * valid resource locations are skipped. Never null, never throws, immutable. Empty before the config loads.
     * Same rules as {@code CrittersBridgeConfig.sleepDisabledMobs()}.
     */
    public static Set<String> sleepDisabledMobs() {
        List<? extends String> raw;
        try {
            raw = SLEEP_DISABLED_MOBS.get();
        } catch (Throwable t) {
            raw = SLEEP_DISABLED_MOBS_DEFAULT;
        }
        DisabledCache cache = disabledCache;
        if (cache.source() == raw) {
            return cache.ids();
        }
        Set<String> out = new LinkedHashSet<>();
        if (raw != null) {
            for (Object o : raw) {
                if (!(o instanceof String s)) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.tryParse(s.trim());
                if (id != null) {
                    out.add(id.toString());
                }
            }
        }
        Set<String> ids = Collections.unmodifiableSet(out);
        disabledCache = new DisabledCache(raw, ids);
        return ids;
    }

    /** Fix on by default; true when not loaded yet. */
    public static boolean fixNaturalistSleepWindows() {
        try {
            return bridgeEnabledMirrored() && FIX_NATURALIST_SLEEP_WINDOWS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Cachalot whales may enter their sleeping state at all; true when not loaded yet or the bridge is off (AM's own rule). */
    public static boolean cachalotCanSleep() {
        try {
            return !bridgeEnabledMirrored() || CACHALOT_CAN_SLEEP.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** A sleeping cachalot holds its depth and stays level instead of sinking; true when not loaded yet. */
    public static boolean cachalotSleepFloatsInPlace() {
        try {
            return bridgeEnabledMirrored() && CACHALOT_SLEEP_FLOATS_IN_PLACE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** A BB-sleeping orca holds its depth, still and level (cachalot ruling); true when not loaded yet. */
    public static boolean orcaSleepFloatsInPlace() {
        try {
            return bridgeEnabledMirrored() && ORCA_SLEEP_FLOATS_IN_PLACE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Sleeping mobs hold the facing they fell asleep with (both the Building Bridges sleep-goal sleepers, CAC included,
     * and the observed native sleepers); true when not loaded yet. Deliberately NOT ANDed with the bridge master: this
     * accessor is also the gate of the shared facing lock for the Critters and Companions sleepers. The AM/Nat sites
     * (NativeSleepObserver, the sleep goal, the body-helper prime mixin) check the master themselves.
     */
    public static boolean holdFacingWhileAsleep() {
        try {
            return HOLD_FACING_WHILE_ASLEEP.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean soundEnabled() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Clamped 0..2, default 1.0. */
    public static float soundMasterVolume() {
        try {
            return clampF(SLEEP_SOUND_MASTER_VOLUME.get(), 0.0F, 2.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    /** Clamped 0..0.5, default 0.08. */
    public static float soundPitchJitter() {
        try {
            return clampF(SLEEP_SOUND_PITCH_JITTER.get(), 0.0F, 0.5F);
        } catch (Throwable t) {
            return 0.08F;
        }
    }

    /** Clamped 0.25..4, default 1.0. */
    public static float soundBreathIntervalScale() {
        try {
            return clampF(SLEEP_SOUND_BREATH_INTERVAL_SCALE.get(), 0.25F, 4.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    /** Clamped 0..3, default 1.0. */
    public static float soundRareChanceScale() {
        try {
            return clampF(SLEEP_SOUND_RARE_CHANCE_SCALE.get(), 0.0F, 3.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    public static boolean soundPlaySettle() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_PLAY_SETTLE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean soundPlayWake() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_PLAY_WAKE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Silence the mob's own ambient sound while it is natively asleep. Default true. */
    public static boolean muteNativeAmbientWhileAsleep() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_MUTE_NATIVE_AMBIENT.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Clamped 0.5..2, default 1.3. */
    public static float soundBabyPitchMultiplier() {
        try {
            return clampF(SLEEP_SOUND_BABY_PITCH_MULTIPLIER.get(), 0.5F, 2.0F);
        } catch (Throwable t) {
            return 1.3F;
        }
    }

    public static float soundBabyVolumeMultiplier() {
        return SLEEP_SOUND_BABY_VOLUME_MULTIPLIER;
    }

    /**
     * Per-mob settings for a {@link NativeSleepCatalog} config key. Unknown key or not loaded yet:
     * {@link CrittersBridgeConfig.MobSoundCfg#DEFAULTS}. Same clamps and sentinels as the CAC tables.
     */
    public static CrittersBridgeConfig.MobSoundCfg soundMob(String mob) {
        MobSoundValues v = mob == null ? null : SLEEP_SOUND_MOBS.get(mob);
        if (v == null) {
            return CrittersBridgeConfig.MobSoundCfg.DEFAULTS;
        }
        try {
            int min = Math.max(0, Math.min(24000, v.breathMinTicks().get()));
            int max = Math.max(0, Math.min(24000, v.breathMaxTicks().get()));
            if (min > 0 && max > 0 && max < min) {
                max = min;
            }
            float rare = (float) v.rareChance().get().doubleValue();
            rare = rare < 0.0F ? -1.0F : Math.min(1.0F, rare);
            return new CrittersBridgeConfig.MobSoundCfg(
                    v.enabled().get(),
                    clampF(v.volume().get(), 0.0F, 2.0F),
                    clampF(v.pitch().get(), 0.5F, 1.5F),
                    min, max, rare);
        } catch (Throwable t) {
            return CrittersBridgeConfig.MobSoundCfg.DEFAULTS;
        }
    }

    private static float clampF(Double value, float lo, float hi) {
        if (value == null || value.isNaN()) {
            return lo;
        }
        return (float) Math.max(lo, Math.min(hi, value));
    }

    static {
        BUILDER.comment("Master switch for the Alex's Mobs and Naturalist sleep bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, the Building Bridges sleep cycles (deer, lizard,",
                        "raccoon, tasmanian devil and the other mobs it puts to sleep) stop and those mobs wake up, all sleep",
                        "sounds stop, the native-sleeper ambient mute and facing lock end, and the Naturalist sleep-window fix,",
                        "the cachalot and orca float-in-place and the cachalot sleep rule go back to the other mods' own",
                        "behaviour. Takes effect at once. Mobs that sleep on their own keep doing so. Sub-settings are kept and",
                        "apply again when switched back on.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Sleep of Alex's Mobs and Naturalist mobs. Two kinds:",
                "1) Mobs that already sleep on their own (Naturalist lion, snake, coral snake, rattlesnake; Alex's Mobs",
                "tiger, snow leopard, jerboa, bunfungus, potoo, cachalot whale). Their own mod decides when they sleep,",
                "how they lie and how their closed eyes look; Building Bridges only adds sleep sounds, silences their",
                "ambient sound while asleep and fixes the Naturalist sleep windows.",
                "2) Naturalist deer and lizard and Alex's Mobs raccoon and tasmanian devil, which do not sleep in their own",
                "mod: Building Bridges gives them a sleep cycle (when and where they rest comes from their data profile;",
                "the raccoon and the devil are nocturnal and sleep by day), lays them down (deer and lizard: their own",
                "unused Naturalist rest/sleep pose; raccoon and devil: a Building Bridges pose), closes their eyes and adds",
                "sleep sounds. Tamed mobs and baby deer, raccoons and devils never get this sleep.",
                "SERVER setting (stored in a COMMON file). All values are read at the moment of use, so edits take",
                "effect without a restart.").push("sleep");

        SLEEP_CYCLES_ENABLED = BUILDER
                .comment("Master switch for the Building Bridges sleep cycles of the Naturalist deer and lizard and the Alex's",
                        "Mobs raccoon and tasmanian devil. false = they never sleep (sleeping ones wake up). Does not affect the",
                        "mobs that sleep on their own. true = default.")
                .define("enableSleepCycles", true);

        SLEEP_DISABLED_MOBS = BUILDER
                .comment("Entity ids that never get the Building Bridges sleep cycle, written as 'namespace:path' strings",
                        "(for example naturalist:lizard or alexsmobs:raccoon). Only naturalist:deer, naturalist:lizard,",
                        "alexsmobs:raccoon and alexsmobs:tasmanian_devil have one, plus (wave 2) alexsmobs:gorilla,",
                        "capuchin_monkey, kangaroo, sugar_glider, skunk, maned_wolf, seal and warped_toad, the",
                        "Naturalist wave-2 mobs, and (wave 3a) alexsmobs:bison, gazelle, tusklin, anteater, gelada_monkey",
                        "and platypus, and (wave 3b/3c) alexsmobs:komodo_dragon, emu, shoebill, anaconda, crocodile, caiman",
                        "and orca. Entries that are not valid resource locations are skipped. Default: empty.")
                .defineList("disabledMobs", SLEEP_DISABLED_MOBS_DEFAULT, o -> o instanceof String);

        FIX_NATURALIST_SLEEP_WINDOWS = BUILDER
                .comment("Naturalist bears, lions and snakes compare the WORLD'S TOTAL day counter to their sleep windows",
                        "(bear 6000-12000 and 18000-23000, lion 6000-13000, snake 12000-18000 and 23000-4000 of the next",
                        "morning), so they only ever sleep on the first day of a world. true = the windows are applied to the",
                        "time of the current day, so they sleep every day as Naturalist intended (the snake window that runs",
                        "past midnight wraps into the next morning). false = Naturalist's original behaviour. true = default.")
                .define("fixNaturalistSleepWindows", true);

        CACHALOT_CAN_SLEEP = BUILDER
                .comment("Alex's Mobs cachalot whales sleep at night while in water (their own rule). false = they never",
                        "enter the sleeping state (no sleep, no sleep sounds). true = default.")
                .define("cachalotCanSleep", true);

        CACHALOT_SLEEP_FLOATS_IN_PLACE = BUILDER
                .comment("A sleeping cachalot whale normally stands on its nose and sinks until it is 12 blocks below the",
                        "surface. true = it stops still, level, at the depth it fell asleep at (it still swims up when it needs",
                        "air). false = Alex's Mobs' original sinking sleep. true = default.")
                .define("cachalotSleepFloatsInPlace", true);

        ORCA_SLEEP_FLOATS_IN_PLACE = BUILDER
                .comment("A sleeping orca (Building Bridges sleep cycle) stops still, level, at the depth it fell asleep at,",
                        "like the cachalot above (it still wakes and swims up when it needs air). false = it only stops",
                        "swimming and drifts with Alex's Mobs' own small up/down nudges. true = default.")
                .define("orcaSleepFloatsInPlace", true);

        HOLD_FACING_WHILE_ASLEEP = BUILDER
                .comment("A sleeping mob keeps the direction it faced when it fell asleep for the whole nap, instead of",
                        "turning its body toward a nearby player or wherever its head looks. Covers EVERY mob Building",
                        "Bridges puts to sleep (the Critters and Companions sleepers too, not only the Alex's Mobs and",
                        "Naturalist ones) and the mobs above that sleep on their own. Only the turning is locked: position,",
                        "head tilt and waking up are unchanged, and the lock ends the moment the mob wakes. Riding, ridden",
                        "and leashed mobs are never locked. false = the old behaviour (switch off if it fights a mob's own",
                        "sleep logic). true = default.")
                .define("holdFacingWhileAsleep", true);

        BUILDER.comment("Sounds of sleeping Alex's Mobs / Naturalist mobs (SERVER setting; the server plays them to nearby",
                "players). Each mob gets settle (falling asleep), breath (repeating), rare (occasionally replaces a",
                "breath) and wake (waking up). The snake table covers snake, coral snake and rattlesnake; the deer,",
                "lizard, raccoon and tasmanian_devil tables are the mobs Building Bridges puts to sleep itself.",
                "FINAL VALUE RULE (base = the built-in per-mob timing defaults):",
                "  volume   = masterVolume * <mob>.volume",
                "  pitch    = <mob>.pitch * (1 + random(-pitchJitter, +pitchJitter))",
                "  interval = (<mob>.breathMinTicks/breathMaxTicks if > 0, else the built-in interval * breathIntervalScale)",
                "  rare chance = (<mob>.rareChance if >= 0, else the built-in chance) * rareChanceScale, clamped 0..1.",
                "  BABIES (mob.isBaby()): pitch is also multiplied by babyPitchMultiplier and volume by a fixed 0.85;",
                "  the pitch is clamped to 0.5..2.0 after every multiplier.",
                "These sounds are placeholders and may be replaced later.").push("sound");

        SLEEP_SOUND_ENABLED = BUILDER
                .comment("Master switch for these sleep sounds (settle, breath, rare, wake). true = default.")
                .define("enabled", true);

        SLEEP_SOUND_MASTER_VOLUME = BUILDER
                .comment("Master volume multiplier. Range 0..2, default 1.0. A volume above 1.0 does not make a sound",
                        "louder in Minecraft; it only extends how far away it can be heard.")
                .defineInRange("masterVolume", 1.0D, 0.0D, 2.0D);

        SLEEP_SOUND_PITCH_JITTER = BUILDER
                .comment("Random pitch variation (plus or minus this fraction) so repeats do not sound identical.",
                        "Range 0..0.5, default 0.08.")
                .defineInRange("pitchJitter", 0.08D, 0.0D, 0.5D);

        SLEEP_SOUND_BREATH_INTERVAL_SCALE = BUILDER
                .comment("Multiplier on the built-in breath interval (2.0 = breaths twice as far apart). Ignored for a mob",
                        "whose breathMinTicks/breathMaxTicks override is set. Range 0.25..4, default 1.0.")
                .defineInRange("breathIntervalScale", 1.0D, 0.25D, 4.0D);

        SLEEP_SOUND_RARE_CHANCE_SCALE = BUILDER
                .comment("Multiplier on the chance of the rare sleep sound. 0 = never. Range 0..3, default 1.0.")
                .defineInRange("rareChanceScale", 1.0D, 0.0D, 3.0D);

        SLEEP_SOUND_PLAY_SETTLE = BUILDER
                .comment("Play the settle sound when a mob falls asleep. true = default.")
                .define("playSettle", true);

        SLEEP_SOUND_PLAY_WAKE = BUILDER
                .comment("Play the wake sound when a sleeping mob wakes up. true = default.")
                .define("playWake", true);

        SLEEP_SOUND_MUTE_NATIVE_AMBIENT = BUILDER
                .comment("Silence the mob's own ambient sound (lion roar, tiger growl, deer call, ...) while it is asleep.",
                        "Works even when the sleep sounds above are switched off. true = default.")
                .define("muteNativeAmbientWhileAsleep", true);

        SLEEP_SOUND_BABY_PITCH_MULTIPLIER = BUILDER
                .comment("Pitch multiplier for every sleep sound of a BABY mob; babies are also 15 percent quieter (fixed",
                        "0.85 volume). 1.0 = same pitch as adults. Range 0.5..2.0, default 1.3.")
                .defineInRange("babyPitchMultiplier", 1.3D, 0.5D, 2.0D);

        Map<String, MobSoundValues> mobs = new LinkedHashMap<>();
        for (String mob : NativeSleepCatalog.configKeys()) {
            BUILDER.comment("Per-mob sleep-sound overrides for " + mob + " (see the final value rule above).").push(mob);
            ForgeConfigSpec.BooleanValue enabled = BUILDER
                    .comment("Play sleep sounds for this mob. true = default.")
                    .define("enabled", true);
            ForgeConfigSpec.DoubleValue volume = BUILDER
                    .comment("Volume multiplier for this mob. Range 0..2, default 1.0 (above 1.0 only extends range).")
                    .defineInRange("volume", 1.0D, 0.0D, 2.0D);
            ForgeConfigSpec.DoubleValue pitch = BUILDER
                    .comment("Pitch multiplier for this mob. Range 0.5..1.5, default 1.0.")
                    .defineInRange("pitch", 1.0D, 0.5D, 1.5D);
            ForgeConfigSpec.IntValue breathMin = BUILDER
                    .comment("Shortest ticks between breaths. 0 = use the built-in interval (scaled by breathIntervalScale).",
                            "Range 0..24000, default 0.")
                    .defineInRange("breathMinTicks", 0, 0, 24000);
            ForgeConfigSpec.IntValue breathMax = BUILDER
                    .comment("Longest ticks between breaths. 0 = use the built-in interval (scaled by breathIntervalScale).",
                            "Raised to breathMinTicks if set lower. Range 0..24000, default 0.")
                    .defineInRange("breathMaxTicks", 0, 0, 24000);
            ForgeConfigSpec.DoubleValue rare = BUILDER
                    .comment("Chance of the rare sleep sound per breath. -1 = use the built-in chance (default).",
                            "Otherwise 0..1, then multiplied by rareChanceScale.")
                    .defineInRange("rareChance", -1.0D, -1.0D, 1.0D);
            BUILDER.pop();
            mobs.put(mob, new MobSoundValues(enabled, volume, pitch, breathMin, breathMax, rare));
        }
        SLEEP_SOUND_MOBS = Collections.unmodifiableMap(mobs);

        BUILDER.pop(); // sound
        BUILDER.pop(); // sleep

        SPEC = BUILDER.build();
    }
}
