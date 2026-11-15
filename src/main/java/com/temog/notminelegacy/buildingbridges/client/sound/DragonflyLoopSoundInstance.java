package com.temog.notminelegacy.buildingbridges.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

/**
 * One looping, entity-following, fading Naturalist dragonfly wing loop ({@code naturalist:entity.dragonfly.loop}).
 * Two modes (see {@code dragonflyHumMode}): LAYER (described below: very soft, pitch-matched, under Critters and
 * Companions' own hum) and REPLACE (this instance IS the dragonfly's hum, CAC's is suppressed by
 * {@code CritterDragonflyHumMixin}): volume 0.8 * fade exactly like CAC's {@code DragonflySoundInstance} (0 while the
 * dragonfly is ordered to sit, otherwise constant, whether flying or landed), fade +0.05/tick in and -0.1/tick out,
 * pitch 1.0 (no pitch matching, no modulation), NEUTRAL, looping, following the entity; a dead/removed entity fades out
 * instead of cutting off. CLIENT-ONLY; created and owned by {@link DragonflyLoopManager}.
 *
 * <p>The rest of this comment describes LAYER.
 *
 * <p><b>What CAC plays</b> (read from crittersandcompanions 2.7.1): {@code DragonflySoundInstance} = event
 * {@code crittersandcompanions:entity.dragonfly.ambient} (one file, {@code ambient.ogg}, 2.3322 s, no volume/pitch/weight
 * fields in sounds.json), NEUTRAL, looping, delay 0, constant volume 0.8 (0 while the dragonfly is ordered to sit),
 * pitch 1.0, started once from {@code ClientPacketListenerMixin} when the dragonfly entity is added on the client
 * and kept until the entity dies/is removed.
 *
 * <p><b>What this layer plays:</b> Naturalist's {@code entity.dragonfly.loop} resolves (sounds.json, all weight 1,
 * volume 1, pitch 1) to one of the vanilla {@code minecraft:mob/bee/loop1..5} files, picked ONCE per instance by
 * {@link #resolve} (the engine resolves the {@code Sound} when the instance starts; a looping instance never re-picks).
 * Measured lengths (Ogg last granule / sample rate, script {@code docs/cac/prototype/ogg_len.py}, assets index 5.json
 * = 1.20.1): loop1 5.9398 s, loop2 4.2088 s, loop3 5.1102 s, loop4 5.3395 s, loop5 4.2118 s, versus CAC 2.3322 s.
 * The lengths are NOT the same (the Naturalist files are 1.8x to 2.5x longer), so the pitch is set once, right after
 * resolution, by {@link #pitchFor}: {@code p = L_nat / (k * L_cac)} with the smallest k in 1..8 that
 * gives {@code p <= 2.0} (the engine clamps pitch to 0.5..2.0). loop2/loop5 get k=1 (p about 1.805, exact length match);
 * loop1/3/4 would need p 2.55/2.19/2.29 at k=1, so they use k=2 (p 1.274/1.096/1.145: the Naturalist file lasts exactly
 * two CAC cycles, so the loop points re-align every second CAC cycle). The pitch is never modulated afterwards
 * (the old speed-dependent 1.1..1.5 pitch is gone) so the two loops cannot drift apart. A sound path not known
 * (a resource pack replaced the files) keeps pitch 1.0.
 *
 * <p><b>Phase:</b> the instance should be started the moment CAC's is (see {@link DragonflyLoopManager}); both then loop
 * on the sound thread with the same period. Exact phase alignment cannot be guaranteed: the two instances start on
 * different client ticks (up to the manager's scan interval apart), the two sources are scheduled by OpenAL
 * independently, and a channel that is culled by distance and later restarted restarts from phase zero.
 *
 * <p><b>Volume</b> = fade * {@code dragonflyLoopVolume} (default 0.15 absolute, about 19% of CAC's 0.8). The fade
 * (+0.05/tick in, -0.1/tick out) means loops never pop. The fade target is 0 (the loop keeps running silently, to keep
 * its phase) only while the dragonfly is ordered to sit (CAC's own hum is constant whether the dragonfly flies or
 * has landed, and CAC's dragonfly is a TamableAnimal, not a FlyingAnimal, so flight is not tested); the instance only stops when the entity is
 * gone/dead/silent or after being released and having faded out. It starts at volume 0, so {@link #canStartSilent} is
 * true (otherwise the engine skips a zero-volume instance entirely). It never throws: any error stops the instance.
 */
final class DragonflyLoopSoundInstance extends AbstractTickableSoundInstance {

    private static final float FADE_IN = 0.05F;
    private static final float FADE_OUT = 0.1F;

    /** Measured: CAC ambient.ogg, last granule 102849 at 44100 Hz = 2.3322 s. */
    private static final double CAC_SECONDS = 102849.0 / 44100.0;
    /** Measured: vanilla 1.20.1 mob/bee/loop1..5.ogg last granules, all 48000 Hz (5.9398, 4.2088, 5.1102, 5.3395, 4.2118 s). */
    private static final int[] BEE_GRANULES = {285112, 202024, 245292, 256296, 202164};
    private static final double BEE_RATE = 48000.0;

    private final LivingEntity entity;
    private float fade;
    private boolean released;
    private final float baseVolume;
    private final boolean replace;

    /** CAC's own constant dragonfly hum volume, kept in REPLACE mode. */
    static final float CAC_VOLUME = 0.8F;

    DragonflyLoopSoundInstance(LivingEntity entity, SoundEvent event, float baseVolume, boolean replace) {
        super(event, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.entity = entity;
        this.replace = replace;
        this.baseVolume = replace ? CAC_VOLUME : Mth.clamp(baseVolume, 0.0F, 1.0F);
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0F;
        this.x = entity.getX();
        this.y = entity.getY();
        this.z = entity.getZ();
    }

    /** Pitch that makes the resolved bee file last k whole CAC cycles (see class doc); 1.0 for an unknown path. */
    static float pitchFor(String soundPath) {
        for (int i = 0; i < BEE_GRANULES.length; i++) {
            if (soundPath.equals("mob/bee/loop" + (i + 1))) {
                double len = BEE_GRANULES[i] / BEE_RATE;
                for (int k = 1; k <= 8; k++) {
                    double p = len / (k * CAC_SECONDS);
                    if (p <= 2.0) return (float) Math.max(p, 0.5);
                }
            }
        }
        return 1.0F;
    }

    /** The engine resolves the Sound here once per start and reads the pitch right afterwards. */
    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        WeighedSoundEvents events = super.resolve(manager);
        if (replace) {
            this.pitch = 1.0F;
            return events;
        }
        try {
            Sound sound = this.getSound();
            this.pitch = sound == null ? 1.0F : pitchFor(sound.getLocation().getPath());
        } catch (Throwable t) {
            this.pitch = 1.0F;
        }
        return events;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    void release() {
        released = true;
    }

    boolean isReleased() {
        return released;
    }

    @Override
    public boolean canPlaySound() {
        return !entity.isSilent();
    }

    @Override
    public void tick() {
        try {
            boolean gone = entity.isRemoved() || !entity.isAlive();
            if (entity.isSilent() || (gone && !replace)) {
                stop();
                return;
            }
            if (gone) released = true; // REPLACE: fade out like CAC's instance instead of cutting off
            this.x = entity.getX();
            this.y = entity.getY();
            this.z = entity.getZ();
            boolean sitting = entity instanceof TamableAnimal t && (t.isOrderedToSit() || t.isInSittingPose());
            boolean audible = !released && !sitting; // both modes mirror CAC: constant while flying or landed
            fade = audible ? Math.min(1.0F, fade + FADE_IN) : Math.max(0.0F, fade - FADE_OUT);
            if (released && fade <= 0.0F) {
                stop();
                return;
            }
            this.volume = fade * baseVolume;
        } catch (Throwable t) {
            stop();
        }
    }
}
