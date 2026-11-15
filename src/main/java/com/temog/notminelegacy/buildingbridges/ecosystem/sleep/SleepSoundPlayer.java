package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Server-side sleep sounds: {@code settle} once on lying down, {@code breath} on a random interval
 * (a {@code rare} sound replaces that breath with a small chance), {@code wake} when woken, and an
 * otter-only {@code water_lap} while it floats.
 *
 * <p>Two kinds of caller share the same timing/volume/pitch code:
 * <ul>
 *   <li><b>CAC</b> ({@link #start}/{@link #tick}/{@link #stop}, called by {@code EcosystemSleepGoal}): the five
 *       full-treatment Critters and Companions mobs (ferret, red_panda, otter, shima_enaga, snail), events
 *       {@code buildingbridges:cac.<mob>.sleep.<kind>}, knobs from {@link CrittersBridgeConfig}. Unchanged
 *       behaviour.</li>
 *   <li><b>Native sleepers</b> ({@link #startNative}/{@link #tickNative}/{@link #stopNative}, called by
 *       {@link NativeSleepObserver}): the Alex's Mobs / Naturalist mobs listed in {@link NativeSleepCatalog},
 *       events {@code buildingbridges:<am|nat>.<mob>.sleep.<kind>}, knobs from {@code AmNatSleepConfig}. They
 *       have no {@code SleepCycle}; their timing comes from the catalog row.</li>
 *   <li><b>BB-goal Naturalist sleepers</b> (wave B1: deer, lizard; the catalog's GOAL rows): called through the
 *       CAC entry points by {@code EcosystemSleepGoal}, events {@code buildingbridges:nat.<mob>.sleep.<kind>},
 *       knobs from {@code AmNatSleepConfig}, timing = the profile {@code sounds} block if present, else the
 *       catalog row.</li>
 * </ul>
 *
 * <p>Every entry point is a silent no-op for any other mob, a null cycle (CAC), a disabled config, a
 * mob listed in {@code sleepDisabledMobs} (CAC), a client level or a missing sound event; nothing here
 * throws. No client or GeckoLib classes are referenced, so it is safe on a dedicated server.
 *
 * <p>Final value rule (JAVA-CONTRACT): volume = kind.volume * master * mob.volume; pitch =
 * kind.pitch * mob.pitch * (1 + uniform(-jitter, jitter)), clamped 0.5..2.0; breath interval =
 * mob override if &gt; 0 else data interval * breathIntervalScale (min 10 ticks); rare chance =
 * (mob.rareChance &gt;= 0 ? mob.rareChance : data chance) * rareChanceScale, clamped 0..1.
 * Range is vanilla's (it follows volume); no range feature is invented.
 *
 * <p><b>Babies.</b> For a mob with {@code isBaby()} the pitch is also multiplied by the settings' baby pitch
 * multiplier (default 1.3) and the volume by the fixed baby volume multiplier (0.85), before the 0.5..2.0
 * pitch clamp. This applies to every sleep sound kind since they all go through {@code play}.
 */
public final class SleepSoundPlayer {
    private SleepSoundPlayer() {}

    private static final String NAMESPACE = "crittersandcompanions";
    private static final int MIN_INTERVAL = 10;

    /**
     * Who is making the sound: the event prefix ({@code cac.ferret}, {@code am.tiger}), the per-mob
     * config key ({@code ferret}, {@code tiger}), the fallback timing row and the settings source.
     */
    private record Target(String soundSet, String configKey, float[] fallback,
                          SleepSoundSettings settings, boolean waterLap) {}

    /** Transient per-rest data. Created by {@link #start}/{@link #startNative}; never shared between rests. */
    public static final class State {
        @Nullable Target target;
        boolean nativeSleeper;
        long nextBreathTick = Long.MAX_VALUE;
        long nextLapTick = Long.MAX_VALUE;

        public State() {}
    }

    // Built-in fallback values, used per mob and kind when the profile has no `sounds` block (or
    // lacks that kind). Source: _reference/building-bridges/docs/cac/sleep-assets-2026-11-04/
    // sounds/sleep-sound-defaults.json. Rows: {breathMin, breathMax, breathChance, rareChance}.
    // settle/wake are one-shots {0,0, vol 1, pitch 1, chance 1}; otter water_lap is {50,120, vol 0.9, chance 1}.
    private static final Map<String, float[]> FALLBACK = new HashMap<>();
    static {
        FALLBACK.put("ferret",      new float[] { 70.0F, 170.0F, 1.00F, 0.14F });
        FALLBACK.put("red_panda",   new float[] { 80.0F, 200.0F, 1.00F, 0.12F });
        FALLBACK.put("otter",       new float[] { 70.0F, 170.0F, 1.00F, 0.18F });
        FALLBACK.put("shima_enaga", new float[] { 100.0F, 240.0F, 1.00F, 0.10F });
        FALLBACK.put("snail",       new float[] { 160.0F, 400.0F, 0.85F, 0.06F });
    }

    // ------------------------------------------------------------------ CAC (EcosystemSleepGoal)

    /** Plays {@code settle} if allowed and schedules the first breath. Never returns null. */
    public static State start(Mob mob, EcosystemSpec.SleepCycle cycle) {
        if (cycle == null) {
            return new State(); // CAC callers always pass a cycle; null = silent, as before
        }
        return startInternal(mob, cycle, false, true);
    }

    /** Called every goal tick while RESTING; cheap until a timer is due. */
    public static void tick(Mob mob, EcosystemSpec.SleepCycle cycle, State st) {
        if (cycle == null || st == null || st.nativeSleeper) {
            return;
        }
        tickInternal(mob, cycle, st);
    }

    /** Plays {@code wake} when {@code woke} and allowed. {@code woke} false = silent cancel. */
    public static void stop(Mob mob, EcosystemSpec.SleepCycle cycle, State st, boolean woke) {
        stopInternal(mob, cycle, st, woke && cycle != null, false);
    }

    // ------------------------------------------------------------------ native sleepers (NativeSleepObserver)

    /**
     * Starts the sounds of a native sleeper that just fell asleep. {@code playSettle} false = start
     * silently (e.g. a mob first seen already asleep after a chunk load). Never returns null.
     */
    public static State startNative(Mob mob, boolean playSettle) {
        return startInternal(mob, null, true, playSettle);
    }

    /** Called every server tick while a native sleeper sleeps; cheap until a timer is due. */
    public static void tickNative(Mob mob, State st) {
        if (st == null || !st.nativeSleeper) {
            return;
        }
        tickInternal(mob, null, st);
    }

    /** Plays {@code wake} when {@code woke} and allowed. {@code woke} false = silent stop. */
    public static void stopNative(Mob mob, State st, boolean woke) {
        stopInternal(mob, null, st, woke, true);
    }

    // ------------------------------------------------------------------ shared internals

    private static State startInternal(Mob mob, @Nullable EcosystemSpec.SleepCycle cycle, boolean nativeSleeper,
                                       boolean allowSettle) {
        State st = new State();
        st.nativeSleeper = nativeSleeper;
        try {
            Target t = resolve(mob, cycle, nativeSleeper);
            if (t == null) {
                return st;
            }
            st.target = t;
            RandomSource rnd = mob.getRandom();
            long now = mob.level().getGameTime();
            st.nextBreathTick = now + breathInterval(t, cycle, rnd);
            if (t.waterLap()) {
                st.nextLapTick = now + lapInterval(t, cycle, rnd);
            }
            if (allowSettle && t.settings().playSettle()) {
                EcosystemSpec.SoundKind k = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_SETTLE);
                if (rnd.nextFloat() < k.chance) {
                    play(mob, t, EcosystemSpec.SleepCycle.SOUND_SETTLE, k, rnd);
                }
            }
        } catch (Throwable ignored) {
            // never break the sleep goal / observer over a sound
        }
        return st;
    }

    private static void tickInternal(Mob mob, @Nullable EcosystemSpec.SleepCycle cycle, State st) {
        if (mob == null || st.target == null) {
            return;
        }
        try {
            long now = mob.level().getGameTime();
            boolean breathDue = now >= st.nextBreathTick;
            boolean lapDue = now >= st.nextLapTick;
            if (!breathDue && !lapDue) {
                return;
            }
            Target t = resolve(mob, cycle, st.nativeSleeper);
            if (t == null) {
                return;
            }
            RandomSource rnd = mob.getRandom();
            if (breathDue) {
                st.nextBreathTick = now + breathInterval(t, cycle, rnd);
                EcosystemSpec.SoundKind rare = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_RARE);
                float override = t.settings().mob(t.configKey()).rareChance();
                float rareChance = (override >= 0.0F ? override : rare.chance)
                        * t.settings().rareChanceScale();
                rareChance = Math.max(0.0F, Math.min(1.0F, rareChance));
                if (rareChance > 0.0F && rnd.nextFloat() < rareChance) {
                    // the rare sound replaces this breath, never both at once
                    play(mob, t, EcosystemSpec.SleepCycle.SOUND_RARE, rare, rnd);
                } else {
                    EcosystemSpec.SoundKind breath = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_BREATH);
                    if (rnd.nextFloat() < breath.chance) {
                        play(mob, t, EcosystemSpec.SleepCycle.SOUND_BREATH, breath, rnd);
                    }
                }
            }
            if (lapDue && t.waterLap()) {
                if (mob.isInWater()) {
                    st.nextLapTick = now + lapInterval(t, cycle, rnd);
                    EcosystemSpec.SoundKind lap = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_WATER_LAP);
                    if (rnd.nextFloat() < lap.chance) {
                        play(mob, t, EcosystemSpec.SleepCycle.SOUND_WATER_LAP, lap, rnd);
                    }
                } else {
                    st.nextLapTick = now + 20L; // due but on land: re-check in a second, not every tick
                }
            }
        } catch (Throwable ignored) {
            // never break the sleep goal / observer over a sound
        }
    }

    private static void stopInternal(Mob mob, @Nullable EcosystemSpec.SleepCycle cycle, State st, boolean woke,
                                     boolean nativeSleeper) {
        if (st != null) {
            st.nextBreathTick = Long.MAX_VALUE;
            st.nextLapTick = Long.MAX_VALUE;
        }
        if (!woke || mob == null) {
            return;
        }
        try {
            Target t = resolve(mob, cycle, nativeSleeper);
            if (t == null || !t.settings().playWake()) {
                return;
            }
            EcosystemSpec.SoundKind k = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_WAKE);
            RandomSource rnd = mob.getRandom();
            if (rnd.nextFloat() < k.chance) {
                play(mob, t, EcosystemSpec.SleepCycle.SOUND_WAKE, k, rnd);
            }
        } catch (Throwable ignored) {
            // never break the sleep goal / observer over a sound
        }
    }

    /**
     * The sound target if sounds are allowed for this mob right now, else null.
     * CAC: cycle, server level, master switch, CAC namespace + known key, per-mob switch, sleepDisabledMobs.
     * Native: server level, catalog row, AM/Nat master switch, per-mob switch.
     */
    @Nullable
    private static Target resolve(@Nullable Mob mob, @Nullable EcosystemSpec.SleepCycle cycle, boolean nativeSleeper) {
        if (mob == null || !(mob.level() instanceof ServerLevel)) {
            return null;
        }
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        if (id == null) {
            return null;
        }
        if (nativeSleeper) {
            NativeSleepCatalog.Entry e = NativeSleepCatalog.get(id.toString());
            if (e == null) {
                return null;
            }
            SleepSoundSettings s = SleepSoundSettings.AM_NAT;
            if (!s.enabled() || !s.mob(e.configKey()).enabled()) {
                return null;
            }
            return new Target(e.soundSet(), e.configKey(), e.timing(), s, false);
        }
        if (cycle == null) {
            return null;
        }
        // Wave B1: catalog GOAL rows (Naturalist deer, lizard) are driven by EcosystemSleepGoal like CAC, but use
        // the AM/Nat settings, their catalog timing row and the AM/Nat disabledMobs list. CAC ids are never
        // catalog rows, so the CAC branch below is reached exactly as before.
        NativeSleepCatalog.Entry goalRow = NativeSleepCatalog.get(id.toString());
        if (goalRow != null && goalRow.goalDriven()) {
            SleepSoundSettings s = SleepSoundSettings.AM_NAT;
            if (!s.enabled() || !s.mob(goalRow.configKey()).enabled()
                    || AmNatSleepConfig.sleepDisabledMobs().contains(id.toString())) {
                return null;
            }
            return new Target(goalRow.soundSet(), goalRow.configKey(), goalRow.timing(), s, false);
        }
        SleepSoundSettings s = SleepSoundSettings.CAC;
        if (!s.enabled()) {
            return null;
        }
        if (!NAMESPACE.equals(id.getNamespace())) {
            return null;
        }
        String key = id.getPath();
        float[] fallback = FALLBACK.get(key);
        if (fallback == null) {
            return null;
        }
        if (!s.mob(key).enabled()) {
            return null;
        }
        if (CrittersBridgeConfig.sleepDisabledMobs().contains(id.toString())) {
            return null;
        }
        return new Target("cac." + key, key, fallback, s, "otter".equals(key));
    }

    /** Profile value for the kind (CAC only), or the built-in fallback row of the target. Never null. */
    private static EcosystemSpec.SoundKind kind(Target t, @Nullable EcosystemSpec.SleepCycle cycle, String kindName) {
        EcosystemSpec.SoundKind k = cycle == null ? null : cycle.sound(kindName);
        if (k != null) {
            return k;
        }
        float[] f = t.fallback();
        if (f == null) {
            f = FALLBACK.get("red_panda");
        }
        if (EcosystemSpec.SleepCycle.SOUND_BREATH.equals(kindName)) {
            return new EcosystemSpec.SoundKind(Math.round(f[0]), Math.round(f[1]), 1.0F, 1.0F, f[2]);
        }
        if (EcosystemSpec.SleepCycle.SOUND_RARE.equals(kindName)) {
            return new EcosystemSpec.SoundKind(0, 0, 1.0F, 1.0F, f[3]);
        }
        if (EcosystemSpec.SleepCycle.SOUND_WATER_LAP.equals(kindName)) {
            return new EcosystemSpec.SoundKind(50, 120, 0.9F, 1.0F, 1.0F);
        }
        // settle, wake: one-shots
        return new EcosystemSpec.SoundKind(0, 0, 1.0F, 1.0F, 1.0F);
    }

    private static int breathInterval(Target t, @Nullable EcosystemSpec.SleepCycle cycle, RandomSource rnd) {
        CrittersBridgeConfig.MobSoundCfg cfg = t.settings().mob(t.configKey());
        EcosystemSpec.SoundKind k = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_BREATH);
        float scale = t.settings().breathIntervalScale();
        int dataMin = k.minIntervalTicks > 0 ? k.minIntervalTicks : 80;
        int dataMax = k.maxIntervalTicks > 0 ? k.maxIntervalTicks : Math.max(dataMin, 200);
        int min = cfg.breathMinTicks() > 0 ? cfg.breathMinTicks() : Math.round(dataMin * scale);
        int max = cfg.breathMaxTicks() > 0 ? cfg.breathMaxTicks() : Math.round(dataMax * scale);
        return randomIn(rnd, min, max);
    }

    private static int lapInterval(Target t, @Nullable EcosystemSpec.SleepCycle cycle, RandomSource rnd) {
        EcosystemSpec.SoundKind k = kind(t, cycle, EcosystemSpec.SleepCycle.SOUND_WATER_LAP);
        int min = k.minIntervalTicks > 0 ? k.minIntervalTicks : 50;
        int max = k.maxIntervalTicks > 0 ? k.maxIntervalTicks : Math.max(min, 120);
        return randomIn(rnd, min, max);
    }

    private static int randomIn(RandomSource rnd, int min, int max) {
        int lo = Math.max(MIN_INTERVAL, min);
        int hi = Math.max(lo, max);
        return lo + (hi > lo ? rnd.nextInt(hi - lo + 1) : 0);
    }

    private static void play(Mob mob, Target t, String kindName, EcosystemSpec.SoundKind k, RandomSource rnd) {
        SoundEvent event = CacSleepSounds.getForSet(t.soundSet(), kindName);
        if (event == null) {
            return;
        }
        SleepSoundSettings s = t.settings();
        CrittersBridgeConfig.MobSoundCfg cfg = s.mob(t.configKey());
        boolean baby = mob.isBaby();
        float volume = Math.max(0.0F, k.volume * s.masterVolume() * cfg.volume());
        if (baby) {
            volume *= s.babyVolumeMultiplier();
        }
        if (volume <= 0.0F) {
            return;
        }
        float jitter = s.pitchJitter();
        float pitch = k.pitch * cfg.pitch() * (1.0F + (rnd.nextFloat() * 2.0F - 1.0F) * jitter);
        if (baby) {
            pitch *= s.babyPitchMultiplier();
        }
        pitch = Math.max(0.5F, Math.min(2.0F, pitch));
        mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), event, SoundSource.NEUTRAL, volume, pitch);
    }
}
