package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;

/**
 * The sleep-sound knobs {@link SleepSoundPlayer} reads, so one player can serve mobs whose settings live
 * in different config files: {@link #CAC} reads the Critters and Companions file exactly as before
 * ({@code CrittersBridgeConfig [sleep.sound]}), {@link #AM_NAT} reads the Alex's Mobs + Naturalist file
 * ({@code AmNatSleepConfig [sleep.sound]}). Every value is runtime-safe (defaults before load).
 */
public interface SleepSoundSettings {

    boolean enabled();
    float masterVolume();
    float pitchJitter();
    float breathIntervalScale();
    float rareChanceScale();
    boolean playSettle();
    boolean playWake();
    float babyPitchMultiplier();
    float babyVolumeMultiplier();
    /** Per-mob table for {@code configKey}; {@link CrittersBridgeConfig.MobSoundCfg#DEFAULTS} when unknown. */
    CrittersBridgeConfig.MobSoundCfg mob(String configKey);

    /** Critters and Companions: delegates 1:1 to the existing {@link CrittersBridgeConfig} accessors. */
    SleepSoundSettings CAC = new SleepSoundSettings() {
        @Override public boolean enabled() { return CrittersBridgeConfig.soundEnabled(); }
        @Override public float masterVolume() { return CrittersBridgeConfig.soundMasterVolume(); }
        @Override public float pitchJitter() { return CrittersBridgeConfig.soundPitchJitter(); }
        @Override public float breathIntervalScale() { return CrittersBridgeConfig.soundBreathIntervalScale(); }
        @Override public float rareChanceScale() { return CrittersBridgeConfig.soundRareChanceScale(); }
        @Override public boolean playSettle() { return CrittersBridgeConfig.soundPlaySettle(); }
        @Override public boolean playWake() { return CrittersBridgeConfig.soundPlayWake(); }
        @Override public float babyPitchMultiplier() { return CrittersBridgeConfig.soundBabyPitchMultiplier(); }
        @Override public float babyVolumeMultiplier() { return CrittersBridgeConfig.soundBabyVolumeMultiplier(); }
        @Override public CrittersBridgeConfig.MobSoundCfg mob(String key) { return CrittersBridgeConfig.soundMob(key); }
    };

    /** Alex's Mobs + Naturalist native sleepers: {@link AmNatSleepConfig}. */
    SleepSoundSettings AM_NAT = new SleepSoundSettings() {
        @Override public boolean enabled() { return AmNatSleepConfig.soundEnabled(); }
        @Override public float masterVolume() { return AmNatSleepConfig.soundMasterVolume(); }
        @Override public float pitchJitter() { return AmNatSleepConfig.soundPitchJitter(); }
        @Override public float breathIntervalScale() { return AmNatSleepConfig.soundBreathIntervalScale(); }
        @Override public float rareChanceScale() { return AmNatSleepConfig.soundRareChanceScale(); }
        @Override public boolean playSettle() { return AmNatSleepConfig.soundPlaySettle(); }
        @Override public boolean playWake() { return AmNatSleepConfig.soundPlayWake(); }
        @Override public float babyPitchMultiplier() { return AmNatSleepConfig.soundBabyPitchMultiplier(); }
        @Override public float babyVolumeMultiplier() { return AmNatSleepConfig.soundBabyVolumeMultiplier(); }
        @Override public CrittersBridgeConfig.MobSoundCfg mob(String key) { return AmNatSleepConfig.soundMob(key); }
    };
}
