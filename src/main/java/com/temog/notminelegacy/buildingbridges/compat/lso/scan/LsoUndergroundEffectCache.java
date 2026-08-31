package com.temog.notminelegacy.buildingbridges.compat.lso.scan;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

import sfiomn.legendarysurvivaloverhaul.config.Config;

/**
 * Replacement implementation of LSO's {@code WorldUtil#getUndergroundEffectAtPos} — the
 * "how far below the surface is this position" factor that
 * {@code ModifierBase#applyUndergroundEffect} feeds straight into
 * {@code Mth.lerp(factor, temperature, undergroundTemperature)}. Every LSO temperature modifier
 * that has an underground variant funnels through that one call site
 * ({@code ModifierBase.java:100}), so a wrong answer here is wrong temperature everywhere.
 *
 * <p>Called from {@code LsoWorldUtilMixin}'s cancellable HEAD inject, which is gated on LSO being
 * present at the exact supported version.
 *
 * <h2>What is verbatim and what is not</h2>
 *
 * <p><b>The arithmetic below is upstream's, verbatim, and must stay a clean diff against both
 * vehicles</b> — the nine {@link #POS_OFFSETS} samples in that order, the
 * {@code WORLD_SURFACE_WG} heightmap probe, {@code < start} → {@code continue},
 * {@code >= end} → {@code += 1}, the same {@code (surfaceDistance - start) / (float)(end - start)}
 * fraction, and the divide by nine. Checked line by line against
 * {@code reference/LegendarySurvivalOverhaul-1.20.1/.../util/WorldUtil.java:110-143}. A divergence
 * here is silently wrong temperature everywhere: no crash, no log line.
 *
 * <p><b>The memo around it is deliberately NOT a fork diff any more.</b> An earlier revision of
 * this file kept the fork's {@code ThreadLocal<Pair<Pair<ResourceKey<Level>, BlockPos>, Float>>}
 * verbatim so the two vehicles could be diffed whole. That tradeoff has been overridden on
 * purpose: this is a per-player, per-temperature-tick path, and the {@code Pair} memo allocates on
 * <i>every</i> call whether it hits or misses — a key {@code ImmutablePair}, a nested
 * {@code ImmutablePair} on a miss, and a boxed {@link Float}. The memo here is allocation-free in
 * both directions: one mutable per-thread {@link Memo} holding unpacked fields, compared with
 * primitives and rewritten in place. The fork's version still allocates; that is a known,
 * accepted asymmetry, not drift. <b>Do not "restore parity" by putting the {@code Pair}s back</b> —
 * parity is owed by the arithmetic, not by the cache plumbing.
 *
 * <p>The two <i>behavioural</i> corrections the fork makes to upstream's memo are both preserved,
 * just expressed with fields instead of pairs:
 *
 * <ol>
 *   <li><b>Thread-confined.</b> Upstream keeps one {@code static} field. In single player the
 *       client render thread and the server thread are both inside this method, so they overwrite
 *       each other's memo — and the reader can pick up a value computed for a completely different
 *       position, because there is no read/write pairing at all (the key is checked, then the value
 *       is read from the field in a separate statement). A {@link ThreadLocal} slot removes the
 *       race without putting a lock on a per-tick path. It also means the holder is only ever
 *       touched by its owning thread, so the mutable fields need no synchronisation or
 *       {@code volatile}.</li>
 *   <li><b>Dimension-keyed.</b> Upstream keys on the {@link BlockPos} alone, so the same
 *       coordinates in two dimensions collide and hand each other's depth back. The dimension is
 *       part of the comparison here.</li>
 * </ol>
 *
 * <h2>Three details worth knowing</h2>
 *
 * <ul>
 *   <li><b>The {@code present} flag replaces upstream's seed value.</b> Upstream seeds its memo
 *       with {@code (BlockPos(0,0,0), 0f)}, so a genuine first query at exactly {@code (0,0,0)} is
 *       answered {@code 0f} without ever sampling; the fork replaces that with a {@code null}
 *       dimension no real {@code level.dimension()} can equal. A {@code boolean present} says the
 *       same thing without relying on {@code Pair}'s null-tolerant {@code equals}. Either way that
 *       one position is computed like any other — a fix, not a divergence to undo. The cache is a
 *       memo; returning an uncomputed value for a real position was never intended behaviour.</li>
 *   <li><b>Storing unpacked {@code int}s closes a latent aliasing hazard.</b> Upstream and the fork
 *       both store the caller's {@link BlockPos} <i>by reference</i>. Every reachable caller today
 *       passes an immutable one ({@code WorldUtil.getSidedBlockPos} returns
 *       {@code entity.blockPosition()} or a {@code BlockPos.containing(...)}), so that was
 *       accepted-for-diffability rather than an active bug — but a future caller handing in a
 *       reused {@code BlockPos.MutableBlockPos} would alias the key: the stored "key" would mutate
 *       underneath the memo, every subsequent lookup would compare equal, and the stale value would
 *       be returned forever. Copying {@code x}/{@code y}/{@code z} out at entry makes that
 *       structurally impossible — three {@code int}s cannot alias anything — and it drops the
 *       cache's strong reference to a caller-owned object as a bonus.</li>
 *   <li><b>The dimension is compared by identity ({@code ==}).</b> Verified against
 *       {@code reference/forge-1.20.1-mapped-src/net/minecraft/resources/ResourceKey.java}:
 *       every instance comes from the private {@code create(ResourceLocation, ResourceLocation)}
 *       factory, which is a {@code computeIfAbsent} on a static interning map
 *       ({@code MapMaker().weakValues()}), so two keys for the same dimension are the same object;
 *       the holder's own strong reference is what keeps that weak-valued intern entry alive for as
 *       long as we could compare against it. Note the doc premise "vanilla does not override
 *       {@code equals}" is <b>not</b> true in this environment — <i>Forge patches an
 *       {@code equals}/{@code compareTo} pair onto {@code ResourceKey}</i> (mapped source lines
 *       60-64), so {@code .equals()} is a real value comparison here, not identity. {@code ==} is
 *       chosen anyway because it is one pointer compare instead of a virtual call plus two
 *       {@code ResourceLocation} string comparisons, and <b>the failure direction is safe</b>: if
 *       interning somehow did not hold, the memo would simply always miss — slower, never wrong.
 *       That is also why {@code ==} here is not the usual reference-comparison bug.</li>
 * </ul>
 *
 * <p>Ungated by config — a thread race and a cross-dimension collision have no "preserve LSO's
 * behaviour" reading worth keeping, so this sits with {@code LsoSereneSeasonsMixin} and
 * {@code LsoTemperatureBlockListenerMixin} as an always-on correctness fix.
 */
public final class LsoUndergroundEffectCache {

    /**
     * Upstream allocates this array inside the method on every miss; it is never mutated
     * ({@code BlockPos#offset(Vec3i)} returns a new position), so hoisting it to a constant is a
     * cost-only change of exactly the kind the fork baseline in {@link LsoBlockScanEngine} makes.
     * The order and the count (9, the divisor of the average) are upstream's.
     */
    private static final Vec3i[] POS_OFFSETS =
            {
                    new Vec3i(0, 0, 0),
                    new Vec3i(10, 0, 0),
                    new Vec3i(-10, 0, 0),
                    new Vec3i(0, 0, 10),
                    new Vec3i(0, 0, -10),
                    new Vec3i(7, 0, 7),
                    new Vec3i(7, 0, -7),
                    new Vec3i(-7, 0, 7),
                    new Vec3i(-7, 0, -7)
            };

    /**
     * One-entry memo, thread-confined and mutated in place. Deliberately mutable and deliberately
     * not a record/pair: the whole point of this holder is that a hit costs nothing and a miss
     * overwrites fields rather than allocating a replacement. Only ever reached through
     * {@link #UNDERGROUND_EFFECT}, so exactly one thread can see any given instance and no
     * synchronisation is required.
     */
    private static final class Memo {
        /** {@code false} until the first computed result lands; the "nothing cached yet" marker. */
        private boolean present;
        /** Compared by identity — see the class javadoc on {@code ResourceKey} interning. */
        private ResourceKey<Level> dimension;
        private int x;
        private int y;
        private int z;
        private float value;
    }

    private static final ThreadLocal<Memo> UNDERGROUND_EFFECT = ThreadLocal.withInitial(Memo::new);

    private LsoUndergroundEffectCache() {}

    /**
     * Full replacement for {@code WorldUtil#getUndergroundEffectAtPos}. Returns the 0..1 lerp
     * factor {@code ModifierBase#applyUndergroundEffect} blends the surface and underground
     * temperatures with.
     */
    public static float getUndergroundEffectAtPos(Level level, BlockPos pos) {
        ResourceKey<Level> dimension = level.dimension();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        Memo memo = UNDERGROUND_EFFECT.get();
        if (memo.present && memo.x == x && memo.y == y && memo.z == z && memo.dimension == dimension) {
            return memo.value;
        }

        // ---- upstream's body, verbatim (WorldUtil.java:112-140) ----
        float averageDepthUnderground = 0;

        for (Vec3i offset : POS_OFFSETS) {
            BlockPos posOffset = pos.offset(offset);
            int surfaceDistance = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, posOffset).getY() - posOffset.getY();

            if (surfaceDistance < Config.Baked.undergroundEffectStartDistanceToWS) {
                continue;
            }

            if (surfaceDistance >= Config.Baked.undergroundEffectEndDistanceToWS) {
                averageDepthUnderground += 1;
            } else {
                averageDepthUnderground += (surfaceDistance - Config.Baked.undergroundEffectStartDistanceToWS) / (float) (Config.Baked.undergroundEffectEndDistanceToWS - Config.Baked.undergroundEffectStartDistanceToWS);
            }
        }

        float value = averageDepthUnderground / POS_OFFSETS.length;
        // ---- end upstream body ----

        // Write through in place: no replacement holder, no boxing. Fields are only published to
        // the thread that owns the holder. `present` is set last so an exception thrown out of the
        // sampling above leaves the previous entry intact rather than half-written.
        memo.dimension = dimension;
        memo.x = x;
        memo.y = y;
        memo.z = z;
        memo.value = value;
        memo.present = true;

        return value;
    }
}
