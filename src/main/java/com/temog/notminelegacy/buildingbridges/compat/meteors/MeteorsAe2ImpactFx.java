package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * One short mineral burst and one delayed crystal crack where an AE2 variant meteor lands.
 *
 * Vanilla particles only, sent to players within range and never forced. The sound is queued for three ticks
 * after the impact (so it follows the thud) and drained by {@link #tick(ServerLevel)}, which the trail class
 * calls once per level tick. OMM's own explosion sound is kept as it is; this adds no explosion sound.
 * Everything fails open: a missing block or sound id just skips that part.
 */
public final class MeteorsAe2ImpactFx {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2ImpactFx.class);

    private static final double RANGE_SQ = 128.0 * 128.0;
    private static final int SOUND_DELAY_TICKS = 3;

    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.48f, 0.30f, 0.85f), 1.25f);
    private static final DustParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.55f, 0.83f, 0.95f), 1.0f);

    private static final ResourceLocation SKY_STONE = new ResourceLocation("ae2", "sky_stone_block");
    private static final ResourceLocation CRACK_SOUND = new ResourceLocation("minecraft", "block.amethyst_block.break");

    /** Burst numbers per size class: small, medium, big. */
    private static final int[] STONE = {12, 20, 28};
    private static final int[] DUST_VIOLET = {6, 10, 14};
    private static final int[] DUST_BLUE = {6, 10, 14};
    private static final int[] END_ROD = {3, 4, 6};
    private static final double[] SPREAD_XZ = {0.8, 1.2, 1.6};
    private static final double[] SPREAD_Y = {0.3, 0.4, 0.5};

    private record PendingSound(ServerLevel level, BlockPos pos, long dueTick) {}

    private static final List<PendingSound> PENDING = new ArrayList<>();

    private static boolean skyStoneResolved;
    private static ParticleOptions skyStoneParticle;
    private static boolean soundResolved;
    private static SoundEvent crackSound;
    private static boolean loggedFailure;

    private MeteorsAe2ImpactFx() {}

    /** Size class used by the look design: small up to 4, medium up to 7, big above. */
    private static int sizeClass(int ommSize) {
        return ommSize <= 4 ? 0 : (ommSize <= 7 ? 1 : 2);
    }

    /**
     * Plays the impact burst at the site. Safe to call from the impact hook; never throws.
     *
     * @param centre   the site centre (the buried middle of the sky stone body)
     * @param ommSize  the OMM meteor size, used only to pick the small, medium or big burst
     * @param radius   the planned sky stone body radius; the burst is placed just above the top of the dome
     * @param silenced true for shower members: particles still play, the crack sound is skipped
     */
    public static void play(ServerLevel level, BlockPos centre, int ommSize, float radius, boolean silenced) {
        try {
            if (level == null || centre == null || !MeteorsCompatConfig.ae2VariantImpactFxEnabled()) {
                return;
            }
            int c = sizeClass(ommSize);
            double x = centre.getX() + 0.5;
            // The dome top is where 1.4 * dy^2 reaches r^2 (the site placer's egg inequality), so start just above it.
            int domeTop = (int) Math.floor(radius / Math.sqrt(1.4));
            double y = centre.getY() + domeTop + 1.5;
            double z = centre.getZ() + 0.5;

            List<ServerPlayer> near = new ArrayList<>();
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(x, y, z) <= RANGE_SQ) {
                    near.add(p);
                }
            }
            if (!near.isEmpty()) {
                ParticleOptions stone = skyStoneParticle();
                for (ServerPlayer p : near) {
                    if (stone != null) {
                        level.sendParticles(p, stone, false, x, y, z, STONE[c], SPREAD_XZ[c], SPREAD_Y[c], SPREAD_XZ[c], 0.08);
                    }
                    level.sendParticles(p, VIOLET, false, x, y, z, DUST_VIOLET[c], SPREAD_XZ[c], SPREAD_Y[c], SPREAD_XZ[c], 0.0);
                    level.sendParticles(p, BLUE, false, x, y, z, DUST_BLUE[c], SPREAD_XZ[c], SPREAD_Y[c], SPREAD_XZ[c], 0.0);
                    level.sendParticles(p, ParticleTypes.END_ROD, false, x, y, z, END_ROD[c], 0.5, 0.25, 0.5, 0.03);
                }
            }
            if (!silenced) {
                BlockPos soundPos = BlockPos.containing(x, y, z);
                PENDING.add(new PendingSound(level, soundPos, level.getGameTime() + SOUND_DELAY_TICKS));
            }
        } catch (RuntimeException | LinkageError ex) {
            warnOnce(ex);
        }
    }

    /** Plays the sounds that are due in this level. Called once per level tick by the trail class. */
    static void tick(ServerLevel level) {
        if (PENDING.isEmpty()) {
            return;
        }
        try {
            long now = level.getGameTime();
            Iterator<PendingSound> it = PENDING.iterator();
            while (it.hasNext()) {
                PendingSound s = it.next();
                if (s.level() != level || now < s.dueTick()) {
                    continue;
                }
                it.remove();
                level.playSound(null, s.pos(), crackSound(), SoundSource.BLOCKS, 0.7f, 0.7f);
            }
        } catch (RuntimeException | LinkageError ex) {
            PENDING.clear();
            warnOnce(ex);
        }
    }

    /** Drops queued sounds and cached lookups; called when the server stops so no level is kept alive. */
    static void clear() {
        PENDING.clear();
        skyStoneResolved = false;
        skyStoneParticle = null;
        soundResolved = false;
        crackSound = null;
    }

    private static ParticleOptions skyStoneParticle() {
        if (!skyStoneResolved) {
            skyStoneResolved = true;
            try {
                if (ForgeRegistries.BLOCKS.containsKey(SKY_STONE)) {
                    Block block = ForgeRegistries.BLOCKS.getValue(SKY_STONE);
                    if (block != null) {
                        skyStoneParticle = new BlockParticleOption(ParticleTypes.BLOCK, block.defaultBlockState());
                    }
                }
            } catch (RuntimeException ex) {
                skyStoneParticle = null;
            }
        }
        return skyStoneParticle;
    }

    /** Looks the sound up by registry name; falls back to the vanilla constant if the lookup finds nothing. */
    private static SoundEvent crackSound() {
        if (!soundResolved) {
            soundResolved = true;
            try {
                if (ForgeRegistries.SOUND_EVENTS.containsKey(CRACK_SOUND)) {
                    crackSound = ForgeRegistries.SOUND_EVENTS.getValue(CRACK_SOUND);
                }
            } catch (RuntimeException ex) {
                crackSound = null;
            }
            if (crackSound == null) {
                crackSound = SoundEvents.AMETHYST_BLOCK_BREAK;
            }
        }
        return crackSound;
    }

    private static void warnOnce(Throwable ex) {
        if (!loggedFailure) {
            loggedFailure = true;
            LOGGER.warn("[BuildingBridges] AE2 meteor impact effect failed once and will stay quiet about it: {}", ex.toString());
        }
    }
}
