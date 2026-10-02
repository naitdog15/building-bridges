package com.temog.notminelegacy.buildingbridges.client.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Plays Naturalist's snail crawl sounds ({@code naturalist:entity.snail.back} / {@code .forward}) for nearby
 * Critters and Companions snails. CLIENT-ONLY, driven by {@link CritterAudioBridge}.
 *
 * <p><b>Why a client controller:</b> CAC's {@code playStepSound} is empty and its own {@code SnailWalkSoundInstance}
 * is a continuous loop, so there is no rhythmic crawl. Naturalist's snail plays the one-shots from GeckoLib
 * sound keyframes ({@code Snail.soundListener}: {@code Level.playLocalSound(x,y,z,sound,getSoundSource(),0.5,1.0,false)}),
 * which CAC's snail does not have. Server step sounds are not used (they would lose the alternation and
 * double up in multiplayer).
 *
 * <p><b>Cadence derivation (read from the jars):</b> CAC {@code snail.animation.json} {@code walk} is a looping
 * 1.0 s animation (20 ticks) and is NOT scaled by movement speed (BugAnimations picks the plain {@code walk}
 * RawAnimation whenever GeckoLib reports moving). Naturalist's matching {@code crawl}/{@code climb} animations
 * are also 1.0 s with {@code back} at 0.0 s and {@code forward} at 0.5 s. So the visible limb cycle is a
 * fixed 20 ticks with one sound per half cycle: this class emits {@code back} when a crawl starts and then
 * alternates {@code forward}/{@code back} every {@value #HALF_CYCLE_TICKS} MOVING ticks. Because the animation rate is
 * speed-independent, the "distance" gate is only a motion threshold ({@value #MOVE_EPS} blocks/tick, the same
 * order as CAC's own loop gate of 0.005) rather than a step length; climbing counts vertical travel while
 * {@code onClimbable()}. A debounce of {@value #START_TICKS} moving ticks avoids a click on a single nudge, and
 * {@value #STOP_TICKS} idle ticks (CAC's 4-tick animation transition plus margin) reset the cycle.
 *
 * <p><b>Parameters:</b> adults volume 0.5 pitch 1.0 (Naturalist's values); babies 0.4 / 1.2 (proposal, subject to audition).
 *
 * <p><b>Suppressed:</b> sitting/hidden in the shell ({@code TamableAnimal.isOrderedToSit}, which CAC uses to hide
 * the snail), dancing or other in-place states (no displacement), dead/removed, silent, spectators far away, and
 * snails that are barely moving.
 *
 * <p><b>Bounds:</b> candidates (within 16 blocks) are rescanned every {@value #SCAN_INTERVAL} ticks and only the
 * nearest {@code snailCrawlMaxTracked} (default 8, max 32) are processed per tick; per-snail state is dropped as
 * soon as a snail leaves the tracked set.
 *
 * <p><b>Non-goals:</b> Gary ambient/hurt/purr (CritterSnailGaryMixin precedence untouched), the bottle sound, bucket sounds.
 */
final class SnailCrawlSounds {

    private static final double RANGE_SQ = 16.0 * 16.0;
    private static final int SCAN_INTERVAL = 10;
    /** Half of CAC's 1.0 s (20 tick) walk loop = Naturalist's back(0.0)/forward(0.5) spacing. */
    static final int HALF_CYCLE_TICKS = 10;
    static final double MOVE_EPS = 0.01;
    static final int START_TICKS = 3;
    static final int STOP_TICKS = 6;

    private static final class State {
        double x, y, z;
        boolean init;
        int moving;
        int idle;
        int phase;
        boolean nextForward;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static List<LivingEntity> tracked = new ArrayList<>();
    private static int scanCountdown;

    private SnailCrawlSounds() {}

    static void clear() {
        STATES.clear();
        tracked = new ArrayList<>();
        scanCountdown = 0;
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        SoundEvent fwd = CritterAudioBridge.forward();
        SoundEvent bck = CritterAudioBridge.back();
        if (CritterAudioBridge.snailType() == null || fwd == null || bck == null) return;

        if (scanCountdown-- <= 0) {
            scanCountdown = SCAN_INTERVAL;
            rescan(level, mc.player);
        }

        Iterator<LivingEntity> it = tracked.iterator();
        while (it.hasNext()) {
            LivingEntity snail = it.next();
            if (snail.isRemoved() || snail.level() != level) {
                it.remove();
                STATES.remove(snail.getId());
                continue;
            }
            step(level, snail, STATES.computeIfAbsent(snail.getId(), k -> new State()), fwd, bck);
        }
    }

    private static void rescan(ClientLevel level, Entity player) {
        int max = CritterAudioBridge.snailMax();
        List<LivingEntity> found = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e.getType() == CritterAudioBridge.snailType() && e instanceof LivingEntity le
                    && le.isAlive() && le.distanceToSqr(player) <= RANGE_SQ) {
                found.add(le);
            }
        }
        found.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
        if (found.size() > max) found = new ArrayList<>(found.subList(0, max));
        tracked = found;
        List<LivingEntity> keep = found;
        STATES.keySet().removeIf(id -> keep.stream().noneMatch(s -> s.getId() == id));
    }

    private static void step(ClientLevel level, LivingEntity snail, State st, SoundEvent fwd, SoundEvent bck) {
        double x = snail.getX(), y = snail.getY(), z = snail.getZ();
        if (!st.init) {
            st.init = true;
            st.x = x; st.y = y; st.z = z;
            return;
        }
        double dx = x - st.x, dz = z - st.z, dy = y - st.y;
        st.x = x; st.y = y; st.z = z;

        boolean sitting = snail instanceof TamableAnimal t && (t.isOrderedToSit() || t.isInSittingPose());
        double moved = Math.sqrt(dx * dx + dz * dz) + (snail.onClimbable() ? Math.abs(dy) : 0.0);
        boolean crawling = !sitting && snail.isAlive() && !snail.isSilent() && moved >= MOVE_EPS;

        if (!crawling) {
            if (++st.idle >= STOP_TICKS) {
                st.moving = 0;
                st.phase = 0;
                st.nextForward = false;
            }
            return;
        }
        st.idle = 0;
        if (st.moving < START_TICKS) {
            st.moving++;
            return;
        }
        if (st.phase-- <= 0) {
            st.phase = HALF_CYCLE_TICKS - 1;
            boolean forward = st.nextForward;
            st.nextForward = !forward;
            boolean baby = snail.isBaby();
            level.playLocalSound(x, y, z, forward ? fwd : bck, snail.getSoundSource(),
                    baby ? 0.4F : 0.5F, baby ? 1.2F : 1.0F, false);
        }
    }
}
